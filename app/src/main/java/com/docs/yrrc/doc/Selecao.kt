// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Uma letra da página. [cantos]: alto esquerdo, alto direito, baixo esquerdo e baixo direito, em pontos. */
class Letra(val c: Int, val cantos: FloatArray) {
    val x0 get() = min(min(cantos[0], cantos[2]), min(cantos[4], cantos[6]))
    val x1 get() = max(max(cantos[0], cantos[2]), max(cantos[4], cantos[6]))
    val y0 get() = min(min(cantos[1], cantos[3]), min(cantos[5], cantos[7]))
    val y1 get() = max(max(cantos[1], cantos[3]), max(cantos[5], cantos[7]))
}

/** Letras de [inicio] até antes de [fim], escritas na direção ([dx], [dy]). [bloco] junta as linhas de um parágrafo ou coluna. */
class LinhaTexto(val inicio: Int, val fim: Int, val dx: Float, val dy: Float, val bloco: Int = 0)

/**
 * O texto de uma página com o lugar de cada letra. As posições de seleção ficam entre as letras: a posição n é
 * antes da letra n. Não depende do MuPDF nem do Android, para dar para testar sem aparelho.
 */
class TextoDaPagina(val letras: List<Letra>, val linhas: List<LinhaTexto>) {
    private class Caixa(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        fun aoLado(x: Float) = max(max(x0 - x, x - x1), 0f)
        fun acima(y: Float) = max(max(y0 - y, y - y1), 0f)
        fun mais(o: Caixa) = Caixa(min(x0, o.x0), min(y0, o.y0), max(x1, o.x1), max(y1, o.y1))
    }

    private val caixas = linhas.map { l ->
        val g = letras.subList(l.inicio, l.fim)
        Caixa(g.minOf { it.x0 }, g.minOf { it.y0 }, g.maxOf { it.x1 }, g.maxOf { it.y1 })
    }

    /**
     * Parágrafo ou coluna de cada linha. O MuPDF já separa em blocos, mas com entrelinha larga cada linha vira um; por
     * isso, linhas alinhadas à esquerda, da mesma altura e com o mesmo passo entram no mesmo grupo.
     */
    private val grupo = IntArray(linhas.size).also { g ->
        for (k in 1 until linhas.size) {
            val i = k - 1
            val passo = if (i > 0 && g[i] == g[i - 1]) caixas[i].y0 - caixas[i - 1].y0 else null
            g[k] = if (linhas[k].bloco == linhas[i].bloco || logoAbaixo(i, k, passo)) g[i] else g[i] + 1
        }
    }

    private fun logoAbaixo(i: Int, k: Int, passo: Float?): Boolean {
        if (linhas[i].dx < 0.99f || linhas[k].dx < 0.99f) return false
        val a = caixas[i]; val b = caixas[k]
        val alt = a.y1 - a.y0; val desce = b.y0 - a.y0
        return desce > alt / 2 && b.y0 - a.y1 < alt && abs(b.y1 - b.y0 - alt) < alt * 0.1f && abs(b.x0 - a.x0) < alt * 0.3f &&
            (passo == null || abs(desce - passo) < passo * 0.15f)
    }

    private val blocos = HashMap<Int, Caixa>().apply {
        linhas.indices.forEach { i -> this[grupo[i]] = this[grupo[i]]?.mais(caixas[i]) ?: caixas[i] }
    }

    /**
     * A linha mais perto. Primeiro vale a altura, para o vazio ao lado de uma linha curta ainda ser dela; para os lados
     * conta a largura do bloco inteiro, para o dedo não pular para a outra coluna no vão entre dois parágrafos.
     */
    private fun linhaPerto(x: Float, y: Float): Int = linhas.indices.minWithOrNull(
        compareBy({ 4 * caixas[it].acima(y) + min(blocos.getValue(grupo[it]).aoLado(x), 40f) }, { caixas[it].aoLado(x) }),
    ) ?: -1

    /** A posição entre letras mais perto do ponto, ou -1 se a página não tem texto. */
    fun posicao(x: Float, y: Float): Int {
        val i = linhaPerto(x, y)
        if (i < 0) return -1
        val l = linhas[i]
        val t = x * l.dx + y * l.dy
        for (k in l.inicio until l.fim) {
            val c = letras[k].cantos
            val meio = ((c[4] + c[6]) * l.dx + (c[5] + c[7]) * l.dy) / 2
            if (t < meio) return k
        }
        return l.fim
    }

    /** A palavra sob o ponto, com uma folga para o dedo. Nulo se não há texto ali. */
    fun palavra(x: Float, y: Float, folga: Float = 6f): IntRange? {
        val i = linhaPerto(x, y)
        if (i < 0) return null
        val b = caixas[i]
        if (x < b.x0 - folga || x > b.x1 + folga || y < b.y0 - folga || y > b.y1 + folga) return null
        val l = linhas[i]
        val t = x * l.dx + y * l.dy
        val k = (l.inicio until l.fim).filter { !Character.isWhitespace(letras[it].c) }.minByOrNull {
            val c = letras[it].cantos
            abs(t - ((c[4] + c[6]) * l.dx + (c[5] + c[7]) * l.dy) / 2)
        } ?: return null
        var a = k; var z = k
        if (daPalavra(k, l)) {
            while (a > l.inicio && daPalavra(a - 1, l)) a--
            while (z < l.fim - 1 && daPalavra(z + 1, l)) z++
        } else {
            while (a > l.inicio && !Character.isWhitespace(letras[a - 1].c) && !daPalavra(a - 1, l)) a--
            while (z < l.fim - 1 && !Character.isWhitespace(letras[z + 1].c) && !daPalavra(z + 1, l)) z++
        }
        return a..z
    }

    /** O parágrafo inteiro em que a letra [k] está. */
    fun paragrafo(k: Int): IntRange {
        val i = linhas.indexOfFirst { k in it.inicio until it.fim }
        if (i < 0) return k..k
        var a = i; var z = i
        while (a > 0 && continua(a - 1, a)) a--
        while (z < linhas.lastIndex && continua(z, z + 1)) z++
        return linhas[a].inicio..<linhas[z].fim
    }

    private fun simples(k: Int) = letras[k].c.let { Character.isLetterOrDigit(it) || Character.getType(it) == Character.NON_SPACING_MARK.toInt() }

    /** Letras e números, e os sinais que ficam no meio deles: "guarda-corpo", "3,50", "nome@obra.com". */
    private fun daPalavra(k: Int, l: LinhaTexto): Boolean {
        if (simples(k)) return true
        if (k <= l.inicio || k >= l.fim - 1 || !simples(k - 1) || !simples(k + 1)) return false
        return when (letras[k].c.toChar()) {
            '-', '\'', '’', '.', '@', '_', '\u00AD' -> true
            ',' -> Character.isDigit(letras[k - 1].c) && Character.isDigit(letras[k + 1].c)
            else -> false
        }
    }

    private fun cru(a: Int, z: Int) = buildString { for (k in a until z) appendCodePoint(letras[k].c) }

    /**
     * O texto entre as duas posições, com cada parágrafo numa linha só: a quebra que existe porque a folha acabou some,
     * e a palavra dividida com hífen volta a ser uma.
     */
    fun texto(ini: Int, fim: Int): String = buildString {
        var antes = -1
        linhas.forEachIndexed { i, l ->
            val a = max(ini, l.inicio); val z = min(fim, l.fim)
            if (a >= z) return@forEachIndexed
            val t = cru(a, z)
            if (antes >= 0) {
                while (isNotEmpty() && last() == ' ') setLength(length - 1)
                when {
                    !continua(antes, i) -> append(if (mesmaAltura(antes, i)) '\t' else '\n')
                    dividida(this, t) -> setLength(length - 1)
                    !(length > 1 && last() == '-' && this[length - 2].isLetter()) -> append(' ')
                }
            }
            append(if (antes >= 0) t.trimStart() else t)
            antes = i
        }
    }.trimEnd()

    private fun mesmaAltura(i: Int, k: Int): Boolean {
        val a = caixas[i]; val b = caixas[k]
        return linhas[i].dx > 0.99f && linhas[k].dx > 0.99f && b.x0 > a.x1 && min(a.y1, b.y1) - max(a.y0, b.y0) > 0.6f * min(a.y1 - a.y0, b.y1 - b.y0)
    }

    /** Se a linha [k] é a continuação da [i]: a primeira palavra dela não caberia no que sobrou da outra. */
    private fun continua(i: Int, k: Int): Boolean {
        val l = linhas[i]; val n = linhas[k]
        if (grupo[i] != grupo[k] || l.dx < 0.99f || n.dx < 0.99f) return false
        val a = caixas[i]; val b = caixas[k]
        val alt = a.y1 - a.y0
        if (b.y0 < a.y0 + alt / 2 || b.y0 - a.y1 > alt || abs((b.y1 - b.y0) - alt) > alt * 0.25f) return false
        // Item de lista e linha recuada começam coisa nova
        val c = letras[n.inicio].c.toChar()
        if (c in "•◦▪–—*" || b.x0 - a.x0 > alt * 0.8f && i > 0 && grupo[i - 1] == grupo[i]) return false
        val palavra = (n.inicio until n.fim).takeWhile { !Character.isWhitespace(letras[it].c) }
        if (palavra.isEmpty()) return false
        val falta = letras[palavra.last()].x1 - letras[palavra.first()].x0
        return blocos.getValue(grupo[i]).x1 - a.x1 < falta + alt * 0.35f
    }

    /** Se o hífen no fim de [antes] só existe porque a linha acabou. Na dúvida, o resto da página diz como a palavra é escrita. */
    private fun dividida(antes: CharSequence, depois: String): Boolean {
        val ult = antes.last()
        if (ult == '\u00AD') return true
        if (ult != '-' || antes.length < 2 || !antes[antes.length - 2].isLetter() || depois.firstOrNull()?.isLowerCase() != true) return false
        val um = antes.subSequence(0, antes.length - 1).takeLastWhile { it.isLetter() }.toString().lowercase()
        val dois = depois.takeWhile { it.isLetter() }.lowercase()
        if ("$um$dois" in palavras) return true
        // "fazê-lo", "usá-la": o acento no fim só fica assim antes do pronome
        return "$um-$dois" !in palavras && !(um.last() in "áâêéíîôó" && Regex("l[oa]s?").matches(dois))
    }

    private val palavras by lazy {
        linhas.flatMapTo(HashSet()) { l -> Regex("\\p{L}+(?:-\\p{L}+)*").findAll(cru(l.inicio, l.fim).lowercase()).map { it.value } }
    }

    /** Os quatro cantos de cada trecho de linha entre as duas posições, na ordem de [Letra.cantos]. */
    fun faixas(ini: Int, fim: Int): List<FloatArray> = linhas.mapNotNull { l ->
        val a = max(ini, l.inicio); val z = min(fim, l.fim)
        if (a >= z) return@mapNotNull null
        if (l.dx > 0.99f) {
            val g = letras.subList(a, z)
            val x0 = g.minOf { it.x0 }; val x1 = g.maxOf { it.x1 }; val y0 = g.minOf { it.y0 }; val y1 = g.maxOf { it.y1 }
            floatArrayOf(x0, y0, x1, y0, x0, y1, x1, y1)
        } else {
            val p = letras[a].cantos; val u = letras[z - 1].cantos
            floatArrayOf(p[0], p[1], u[2], u[3], p[4], p[5], u[6], u[7])
        }
    }
}

/** Trecho escolhido na [pagina], de [ini] até antes de [fim]. */
data class Selecao(val pagina: Int, val texto: TextoDaPagina, val ini: Int, val fim: Int, /** Marcação sob o dedo, ou -1. */ val anotacao: Int = -1) {
    val conteudo get() = texto.texto(ini, fim)

    /** Leva uma das pontas para a posição [p]. Se passar da outra, elas trocam de papel. */
    fun comPonta(fixa: Int, p: Int): Selecao = if (p < 0 || p == fixa) this else copy(ini = min(fixa, p), fim = max(fixa, p))
}
