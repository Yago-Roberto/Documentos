// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Um arquivo da lista e o que se sabe dele. [data] é a de criação, em milissegundos. */
data class ParaRenomear(val nome: String, val data: Long? = null, val titulo: String? = null, val autor: String? = null)

enum class Letras(val rotulo: String) { IGUAIS("Como estão"), MINUSCULAS("minúsculas"), MAIUSCULAS("MAIÚSCULAS"), INICIAIS("Só Iniciais") }

enum class Separar(val rotulo: String, val campo: String?) {
    NAO("Não separar", null), ANO("Ano", "{ano}"), MES("Ano e mês", "{ano}-{mes}"), TIPO("Tipo", "{tipo}"), AUTOR("Autor", "{autor}"),
}

data class Regras(
    val procurar: String = "", val trocar: String = "", val regex: Boolean = false, val maiusculas: Boolean = false,
    val antes: String = "", val novo: String = "", val depois: String = "",
    val inicio: Int = 1, val casas: Int = 2, val porData: Boolean = false,
    val letras: Letras = Letras.IGUAIS, val separar: Separar = Separar.NAO,
) {
    private val escrito get() = trocar + antes + novo + depois + (separar.campo ?: "")
    val numera get() = "{n}" in escrito
    /** Se é preciso abrir os arquivos para saber a data, o título ou o autor. */
    val lerDentro get() = numera && porData || listOf("{data}", "{ano}", "{mes}", "{dia}", "{hora}", "{titulo}", "{autor}").any { it in escrito }
}

/** O que vai acontecer com um arquivo. [pasta] é a subpasta para onde ele vai. Com [problema], ele fica como está. */
data class Proposta(val nome: String, val pasta: String? = null, val problema: String? = null)

/** Uma mudança no aparelho: troca o nome do arquivo [i] ou leva-o para uma subpasta. */
sealed interface Passo { val i: Int }
data class Nomear(override val i: Int, val nome: String) : Passo
data class Mover(override val i: Int, val pasta: String) : Passo

/** Calcula os nomes novos de uma lista de arquivos. Não mexe em nada: só diz o que mudaria e em que ordem. */
object Renomear {
    /** Os campos que podem ser escritos no nome e o que o botão de cada um mostra. */
    val CAMPOS = listOf("{n}" to "Número", "{data}" to "Data", "{ano}" to "Ano", "{mes}" to "Mês", "{dia}" to "Dia", "{hora}" to "Hora",
        "{titulo}" to "Título", "{autor}" to "Autor", "{tipo}" to "Tipo", "{nome}" to "Nome atual")

    private const val MAX_BYTES = 240 // o Android aceita 255 em cada nome

    /** Nulo se a expressão e o texto novo servem; senão, o motivo, para mostrar embaixo do campo. */
    fun erroRegex(r: Regras): String? {
        if (!r.regex || r.procurar.isEmpty()) return null
        val e = runCatching { Regex(r.procurar) }.getOrElse { return "Expressão incompleta ou inválida" }
        // Só com um resultado de verdade daria para saber se o grupo existe: conta os da expressão
        val grupos = e.toPattern().matcher("").groupCount()
        val pedido = Regex("(?<!\\\\)\\$(\\d)").findAll(r.trocar).maxOfOrNull { it.groupValues[1].toInt() } ?: 0
        if (pedido > grupos) return if (grupos == 0) "A expressão não tem grupos entre parênteses" else "A expressão só tem $grupos ${if (grupos == 1) "grupo" else "grupos"}"
        return null
    }

    /** Ordem em que os números são dados: "2" vem antes de "10". */
    fun ordenar(itens: List<ParaRenomear>, porData: Boolean): List<Int> {
        val nomes = Comparator<Int> { a, b -> natural(itens[a].nome, itens[b].nome) }
        return itens.indices.sortedWith(if (porData) compareBy<Int> { itens[it].data ?: Long.MAX_VALUE }.then(nomes) else nomes)
    }

    private fun natural(a: String, b: String): Int {
        val p = PARTES.findAll(a.lowercase()).map { it.value }.toList(); val q = PARTES.findAll(b.lowercase()).map { it.value }.toList()
        for (k in 0 until minOf(p.size, q.size)) {
            val x = p[k]; val y = q[k]
            val c = if (x[0] in '0'..'9' && y[0] in '0'..'9') {
                val m = x.trimStart('0'); val n = y.trimStart('0')
                if (m.length != n.length) m.length - n.length else m.compareTo(n)
            } else x.compareTo(y)
            if (c != 0) return c
        }
        return if (p.size != q.size) p.size - q.size else a.compareTo(b)
    }

    private val PARTES = Regex("[0-9]+|[^0-9]+")

    private class SemDado(val oQue: String) : Exception()

    /**
     * O nome novo de cada arquivo, na ordem da lista. [ocupados] são os nomes que já existem e não estão nela, em minúsculas:
     * "nome.pdf" na mesma pasta e "pasta/nome.pdf" nas subpastas.
     */
    fun propor(itens: List<ParaRenomear>, r: Regras, ocupados: Set<String> = emptySet(), fuso: ZoneId = ZoneId.systemDefault()): List<Proposta> {
        val expressao = when {
            r.procurar.isEmpty() || erroRegex(r) != null -> null
            else -> runCatching {
                Regex(if (r.regex) r.procurar else Regex.escape(r.procurar), if (r.maiusculas) setOf() else setOf(RegexOption.IGNORE_CASE))
            }.getOrNull()
        }
        val numero = IntArray(itens.size).also { ns -> ordenar(itens, r.porData).forEachIndexed { k, i -> ns[i] = r.inicio + k } }
        val l = itens.mapIndexedTo(ArrayList()) { i, it ->
            try { um(it, numero[i], r, expressao, fuso) } catch (e: SemDado) { Proposta(it.nome, null, "Este arquivo não tem ${e.oQue}") }
        }
        recusarRepetidos(itens, l, ocupados)
        return l
    }

    private fun um(a: ParaRenomear, n: Int, r: Regras, expressao: Regex?, fuso: ZoneId): Proposta {
        val ponto = a.nome.lastIndexOf('.').takeIf { it > 0 } ?: a.nome.length
        val ext = a.nome.substring(ponto)
        var base = a.nome.substring(0, ponto)
        fun campos(modelo: String, valor: (String) -> String = { it }) = CAMPO.replace(modelo) { m ->
            valor(dado(m.groupValues[1], a, n, r.casas, base, ext, fuso))
        }
        // O que veio dos campos entra como texto, sem valer como parte da expressão
        if (expressao != null) base = expressao.replace(base, if (r.regex) campos(r.trocar, Regex::escapeReplacement) else Regex.escapeReplacement(campos(r.trocar)))
        val meio = if (r.novo.isBlank()) base else campos(r.novo)
        var novo = campos(r.antes) + meio + campos(r.depois)
        novo = when (r.letras) {
            Letras.IGUAIS -> novo
            Letras.MINUSCULAS -> novo.lowercase()
            Letras.MAIUSCULAS -> novo.uppercase()
            Letras.INICIAIS -> INICIO.replace(novo.lowercase()) { it.value.uppercase() }
        }
        novo = curto(limpo(novo), MAX_BYTES - ext.toByteArray().size)
        val pasta = r.separar.campo?.let { curto(limpo(campos(it)), MAX_BYTES) }
        if (novo.isEmpty()) return Proposta(a.nome, null, "O nome ficaria vazio")
        return Proposta(novo + ext, pasta)
    }

    internal val CAMPO = Regex("\\{(n|data|ano|mes|dia|hora|titulo|autor|tipo|nome)\\}")
    private val INICIO = Regex("(?<![\\p{L}\\p{N}'’])\\p{L}")

    private fun dado(campo: String, a: ParaRenomear, n: Int, casas: Int, base: String, ext: String, fuso: ZoneId): String {
        fun data(f: String) = Instant.ofEpochMilli(a.data ?: throw SemDado("data")).atZone(fuso).format(DateTimeFormatter.ofPattern(f, Locale.ROOT))
        return when (campo) {
            "n" -> n.toString().padStart(casas, '0')
            "data" -> data("yyyy-MM-dd")
            "ano" -> data("yyyy")
            "mes" -> data("MM")
            "dia" -> data("dd")
            "hora" -> data("HH-mm")
            "titulo" -> a.titulo?.trim()?.ifEmpty { null } ?: throw SemDado("título")
            "autor" -> a.autor?.trim()?.ifEmpty { null } ?: throw SemDado("autor")
            "tipo" -> ext.drop(1).uppercase().ifEmpty { "Sem tipo" }
            else -> base
        }
    }

    /** Tira o que o Android não aceita num nome. Barra e dois-pontos viram hífen, porque quase sempre separam duas coisas. */
    private fun limpo(s: String) = s.replace(Regex("\\s*[/\\\\:|]\\s*"), "-").replace(Regex("[*?\"<>\\p{Cntrl}]"), "").replace(Regex(" {2,}"), " ").trim().trimEnd('.', ' ')

    private fun curto(s: String, bytes: Int): String {
        var t = s
        while (t.toByteArray().size > bytes) t = t.dropLast(if (t.length > 1 && t.last().isLowSurrogate()) 2 else 1)
        return t.trimEnd()
    }

    private fun chave(p: Proposta) = (p.pasta?.let { "$it/" } ?: "") + p.nome
    private fun String.baixo() = lowercase()

    /** Marca quem ficaria com o nome de outro. Quem é recusado fica onde está, e o nome dele volta a estar ocupado. */
    private fun recusarRepetidos(itens: List<ParaRenomear>, l: MutableList<Proposta>, ocupados: Set<String>) {
        val fixos = ocupados.toHashSet()
        l.forEachIndexed { i, p -> if (p.problema != null) fixos += itens[i].nome.baixo() }
        while (true) {
            val quantos = HashMap<String, Int>()
            l.forEach { if (it.problema == null) quantos.merge(chave(it).baixo(), 1, Int::plus) }
            // Quem não muda de nome tem direito a ele; os outros é que esperam
            val ruins = l.indices.filter { i ->
                val p = l[i]
                p.problema == null && !(p.pasta == null && p.nome == itens[i].nome) && (chave(p).baixo() in fixos || quantos.getValue(chave(p).baixo()) > 1)
            }
            if (ruins.isEmpty()) return
            for (i in ruins) {
                l[i] = Proposta(l[i].nome, l[i].pasta, if (chave(l[i]).baixo() in fixos) "Já existe um arquivo com este nome" else "Mais de um arquivo ficaria com este nome")
                fixos += itens[i].nome.baixo()
            }
        }
    }

    /**
     * A ordem das mudanças. Um nome só é dado quando já está livre; numa troca em roda, como A por B e B por A, um deles
     * passa por um nome provisório.
     */
    fun passos(nomes: List<String>, propostas: List<Proposta>, ocupados: Set<String> = emptySet()): List<Passo> {
        val cheios = HashMap<String, Int>()
        fun por(n: String) { cheios.merge(n.baixo(), 1, Int::plus) }
        fun tirar(n: String) { cheios.computeIfPresent(n.baixo()) { _, q -> if (q > 1) q - 1 else null } }
        ocupados.forEach { if ('/' !in it) por(it) }
        nomes.forEach(::por)
        val atual = nomes.toMutableList()
        val r = ArrayList<Passo>()
        fun nomear(i: Int, n: String) { tirar(atual[i]); por(n); atual[i] = n; r += Nomear(i, n) }
        fun provisorio(i: Int): String { var k = 0; while ("~$i-$k ${propostas[i].nome}".baixo() in cheios) k++; return "~$i-$k ${propostas[i].nome}" }
        val falta = propostas.indices.filterTo(ArrayDeque()) { propostas[it].problema == null && (propostas[it].pasta != null || propostas[it].nome != nomes[it]) }
        while (falta.isNotEmpty()) {
            var andou = false
            repeat(falta.size) {
                val i = falta.removeFirst(); val p = propostas[i]; val livre = p.nome.baixo() !in cheios
                when {
                    p.pasta != null -> {
                        // Dentro da subpasta o nome está livre, mas aqui ainda pode ser de outro
                        val depois = p.nome != atual[i] && !livre
                        if (depois) nomear(i, provisorio(i)) else if (p.nome != atual[i]) nomear(i, p.nome)
                        r += Mover(i, p.pasta); tirar(atual[i])
                        if (depois) r += Nomear(i, p.nome)
                        andou = true
                    }
                    // Só muda maiúscula por minúscula: para o Android ainda é o mesmo nome
                    p.nome.equals(atual[i], ignoreCase = true) -> { nomear(i, provisorio(i)); nomear(i, p.nome); andou = true }
                    livre -> { nomear(i, p.nome); andou = true }
                    else -> falta.addLast(i)
                }
            }
            if (!andou) nomear(falta.first(), provisorio(falta.first()))
        }
        return r
    }

    /** Data que muitos apps põem no nome: "IMG_20240512_101500", "Captura 2024-05-12". */
    fun dataNoNome(nome: String, fuso: ZoneId = ZoneId.systemDefault()): Long? {
        val m = Regex("(?<!\\d)((?:19|20)\\d\\d)[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\\d|3[01])(?:[-_ T.]{1,3}([01]\\d|2[0-3])[-_.:h]?([0-5]\\d)[-_.:m]?([0-5]\\d)?(?!\\d))?").find(nome) ?: return null
        val g = m.groupValues
        return runCatching {
            val d = LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt())
            LocalDateTime.of(d.year, d.month, d.dayOfMonth, g[4].toIntOrNull() ?: 0, g[5].toIntOrNull() ?: 0, g[6].toIntOrNull() ?: 0).atZone(fuso).toInstant().toEpochMilli()
        }.getOrNull()
    }
}
