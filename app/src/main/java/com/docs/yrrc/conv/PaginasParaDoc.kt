// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

import kotlin.math.abs

/** Uma letra da página, na posição em que está desenhada (origem no alto à esquerda, em pontos). */
class Letra(val c: Int, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val tamanho: Float,
            val negrito: Boolean, val italico: Boolean, val mono: Boolean, val cor: Int,
            val link: String? = null)

/** Uma linha como o PDF a guarda. Numa tabela, cada célula costuma ser uma linha separada. */
class LinhaPag(val letras: List<Letra>) {
    val x0 = letras.minOf { it.x0 }; val x1 = letras.maxOf { it.x1 }
    val y0 = letras.minOf { it.y0 }; val y1 = letras.maxOf { it.y1 }
    val texto: String = buildString { letras.forEach { appendCodePoint(it.c) } }
    val tamanho = letras.filter { !Character.isWhitespace(it.c) }.groupingBy { it.tamanho }.eachCount().maxByOrNull { it.value }?.key ?: letras[0].tamanho
    val alt get() = y1 - y0
}

class FiguraPag(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val bytes: ByteArray, val ext: String)

class PaginaLida(val largura: Float, val altura: Float, val linhas: List<LinhaPag>, val figuras: List<FiguraPag>,
                 /** Parte da página ocupada pela maior imagem: perto de 1 numa digitalização. */ val cobertura: Float = 0f)

/**
 * Reconstrói um documento editável a partir das letras soltas de um PDF: junta linhas em parágrafos,
 * reconhece títulos pelo tamanho, listas, colunas e tabelas, e tira cabeçalhos e rodapés repetidos.
 */
object PaginasParaDoc {
    private val marcador = Regex("^\\s*[•◦▪▫●○■□‣⁃∙·\\uF0B7\\uF0A7]\\s*")
    private val traco = Regex("^\\s*[-–—]\\s+(?=\\S)")
    private val numerado = Regex("^\\s*(\\d{1,3}(\\.\\d{1,3})*[.)]?|[a-zA-Z][.)])\\s+\\S")

    /** Linha visual: uma ou mais células lado a lado. */
    private class Fileira(val cel: MutableList<LinhaPag>) {
        val y0 get() = cel.minOf { it.y0 }; val y1 get() = cel.maxOf { it.y1 }
        val x0 get() = cel.minOf { it.x0 }; val x1 get() = cel.maxOf { it.x1 }
        val tamanho get() = cel.maxOf { it.tamanho }
    }

    fun montar(paginas: List<PaginaLida>, titulo: String = ""): Doc {
        val repetidas = repetidas(paginas)
        val conta = HashMap<Float, Int>()
        paginas.forEach { p -> p.linhas.forEach { l -> l.letras.forEach { if (!Character.isWhitespace(it.c)) conta.merge(meio(it.tamanho), 1, Int::plus) } } }
        val corpo = conta.maxByOrNull { it.value }?.key ?: 11f
        // Cada tamanho maior que o do corpo é um nível de título
        val grandes = conta.keys.filter { it >= corpo * 1.12f && it >= corpo + 1f }.sortedDescending()
        val blocos = mutableListOf<Bloco>()
        val titulos = mutableSetOf<String>()
        paginas.forEachIndexed { n, p ->
            val linhas = p.linhas.filter {
                it.texto.isNotBlank() && (chave(it) !in repetidas.getOrElse(n) { emptySet() } ||
                    // "Furo 1", "Furo 2": título no alto de cada página é conteúdo; só a repetição exata sai
                    (grandes.isNotEmpty() && meio(it.tamanho) >= grandes.last() && titulos.add(it.texto.trim())))
            }
            val letras = linhas.sumOf { it.letras.size }
            val figs = p.figuras.filter { f ->
                val w = f.x1 - f.x0; val h = f.y1 - f.y0
                // Pontinhos e fios não interessam; fundo de página inteira só fica se a página não tiver texto
                w >= 12 && h >= 12 && !(w * h > 0.8f * p.largura * p.altura && letras > 40)
            }
            val daPagina = mutableListOf<Bloco>()
            regioes(linhas, p.largura).forEach { r ->
                val b = regiao(r, p, corpo, grandes, figs.filter { f -> dentro(f, r, linhas) }).toMutableList()
                emendar(daPagina, b)
                daPagina += b
            }
            // Figuras que não caíram em nenhuma região (página só de imagem, por exemplo)
            val usadas = daPagina.filterIsInstance<Figura>().map { it.bytes }.toSet()
            figs.filter { it.bytes !in usadas }.forEach { daPagina += fig(it) }
            if (daPagina.isEmpty()) return@forEachIndexed
            val pri = daPagina.first()
            if (!emendar(blocos, daPagina) && blocos.isNotEmpty() && (pri is Figura && daPagina.size == 1 || pri is Paragrafo && pri.nivel == 1)) blocos += QuebraPagina
            blocos += daPagina
        }
        numerar(blocos)
        val p0 = paginas.firstOrNull()
        return Doc(blocos, titulo.ifEmpty { blocos.filterIsInstance<Paragrafo>().firstOrNull { it.nivel == 1 }?.texto?.take(120) ?: "" }, p0?.largura ?: 595f, p0?.altura ?: 842f)
    }

    /** Junta o parágrafo cortado no fim de uma coluna ou página com a continuação dele. */
    private fun emendar(antes: MutableList<Bloco>, depois: MutableList<Bloco>): Boolean {
        val a = antes.lastOrNull() as? Paragrafo ?: return false
        val d = depois.firstOrNull() as? Paragrafo ?: return false
        if (a.nivel != 0 || d.nivel != 0 || d.lista != null || a.alinhar != Alinhar.ESQUERDA || a.texto.length < 60) return false
        if (a.texto.trimEnd().last() in ".:;!?" || d.texto.firstOrNull()?.isLowerCase() != true) return false
        antes[antes.lastIndex] = a.copy(trechos = ligar(a.trechos, d.trechos))
        depois.removeAt(0)
        return true
    }

    /** Uma sequência que começa em 1 e segue sem pular vira lista numerada de verdade. */
    private fun numerar(b: MutableList<Bloco>) {
        val re = Regex("^(\\d{1,3})[.)]\\s+(?=\\S)")
        fun num(x: Bloco?) = (x as? Paragrafo)?.takeIf { it.nivel == 0 && it.lista == null }?.let { re.find(it.texto)?.groupValues?.get(1)?.toInt() }
        var i = 0
        while (i < b.size) {
            if (num(b[i]) != 1 || num(b.getOrNull(i + 1)) != 2) { i++; continue }
            var n = 1
            while (num(b.getOrNull(i)) == n) {
                val p = b[i] as Paragrafo
                var cortar = re.find(p.texto)!!.value.length
                val t = p.trechos.mapNotNull { x -> val k = minOf(cortar, x.texto.length); cortar -= k; x.copy(texto = x.texto.drop(k)).takeIf { it.texto.isNotEmpty() } }
                b[i] = p.copy(trechos = t, lista = Lista.NUMERO, iniciaLista = n == 1)
                n++; i++
            }
        }
    }

    private fun meio(t: Float) = Math.round(t * 2) / 2f
    private fun fig(f: FiguraPag) = Figura(f.bytes, f.ext, f.x1 - f.x0, f.y1 - f.y0)
    private fun chave(l: LinhaPag) = l.texto.trim().replace(Regex("\\d+"), "#") + "@" + Math.round(l.y0 / 4)
    private fun dentro(f: FiguraPag, r: List<LinhaPag>, todas: List<LinhaPag>): Boolean {
        fun dist(l: LinhaPag) = maxOf(0f, l.y0 - f.y1, f.y0 - l.y1) + 0.5f * maxOf(0f, l.x0 - f.x1, f.x0 - l.x1)
        val m = todas.minByOrNull { dist(it) } ?: return false
        return m in r
    }

    /** Cabeçalhos e rodapés: a mesma linha, no mesmo lugar do alto ou do pé, na maioria das páginas. */
    private fun repetidas(ps: List<PaginaLida>): List<Set<String>> {
        if (ps.size < 3) return ps.map { emptySet() }
        fun borda(p: PaginaLida) = p.linhas.filter { it.texto.isNotBlank() && (it.y1 < p.altura * 0.1f || it.y0 > p.altura * 0.9f) }.map { chave(it) }.toSet()
        val b = ps.map { borda(it) }
        val n = HashMap<String, Int>(); b.forEach { s -> s.forEach { n.merge(it, 1, Int::plus) } }
        val rep = n.filterValues { it >= 3 && it >= ps.size * 0.5f }.keys
        return b.map { s -> s.filter { it in rep }.toSet() }
    }

    /** Separa a página em regiões na ordem de leitura. Texto em duas colunas vira uma região por coluna. */
    private fun regioes(ls: List<LinhaPag>, largura: Float): List<List<LinhaPag>> {
        if (ls.size < 12) return listOf(ls)
        var melhor = 0f; var menos = Int.MAX_VALUE
        var x = largura * 0.35f
        while (x <= largura * 0.65f) { val c = ls.count { it.x0 < x - 2 && it.x1 > x + 2 }; if (c < menos || (c == menos && abs(x - largura / 2) < abs(melhor - largura / 2))) { menos = c; melhor = x }; x += 3f }
        val esq = ls.filter { it.x1 <= melhor + 2 }; val dir = ls.filter { it.x0 >= melhor - 2 }
        fun cheia(l: List<LinhaPag>, w: Float) = l.size >= 6 && l.count { it.x1 - it.x0 > w * 0.6f } >= l.size * 0.55f
        val x0 = ls.minOf { it.x0 }; val x1 = ls.maxOf { it.x1 }
        if (menos > ls.size * 0.2f || !cheia(esq, melhor - x0) || !cheia(dir, x1 - melhor)) return listOf(ls)
        // Linhas que atravessam o meio dividem a página em faixas
        val cruzam = ls.filter { it !in esq && it !in dir }.sortedBy { it.y0 }
        val r = mutableListOf<List<LinhaPag>>()
        var y = -1f
        val cortes = cruzam.map { it.y0 } + Float.MAX_VALUE
        var pend = mutableListOf<LinhaPag>()
        cortes.forEachIndexed { i, c ->
            val e = esq.filter { it.y0 >= y && it.y0 < c }; val d = dir.filter { it.y0 >= y && it.y0 < c }
            if (e.isNotEmpty() || d.isNotEmpty()) { if (pend.isNotEmpty()) { r += pend; pend = mutableListOf() }; if (e.isNotEmpty()) r += e; if (d.isNotEmpty()) r += d }
            if (i < cruzam.size) { pend += cruzam[i]; y = c }
        }
        if (pend.isNotEmpty()) r += pend
        return r
    }

    private fun regiao(ls: List<LinhaPag>, p: PaginaLida, corpo: Float, grandes: List<Float>, figs: List<FiguraPag>): List<Bloco> {
        if (ls.isEmpty()) return figs.sortedBy { it.y0 }.map { fig(it) }
        val fil = mutableListOf<Fileira>()
        ls.sortedBy { (it.y0 + it.y1) / 2 }.forEach { l ->
            val u = fil.lastOrNull()
            val cab = u != null && minOf(u.y1, l.y1) - maxOf(u.y0, l.y0) > 0.55f * minOf(u.y1 - u.y0, l.alt)
            if (cab) u.cel += l else fil += Fileira(mutableListOf(l))
        }
        // Pedaços da mesma frase voltam a ser um só; o que fica separado por um vão largo é célula
        fil.forEach { f ->
            val c = f.cel.flatMap { dividir(it) }.sortedBy { it.x0 }.toMutableList()
            var i = 1
            while (i < c.size) {
                val vao = c[i].x0 - c[i - 1].x1
                val inicioLista = i == 1 && (marcador.matches(c[0].texto) || Regex("^\\s*(\\d{1,3}(\\.\\d+)*[.)]|[-–])\\s*$").matches(c[0].texto)) && vao < 40
                if (vao < c[i].tamanho * 1.0f || inicioLista) {
                    val esp = if (vao > c[i].tamanho * 0.12f || inicioLista) listOf(c[i - 1].letras.last().let { Letra(32, it.x1, it.y0, c[i].x0, it.y1, it.tamanho, it.negrito, it.italico, it.mono, it.cor) }) else emptyList()
                    c[i - 1] = LinhaPag(c[i - 1].letras + esp + c[i].letras); c.removeAt(i)
                } else i++
            }
            f.cel.clear(); f.cel += c
        }
        val esq = ls.minOf { it.x0 }; val dir = ls.maxOf { it.x1 }
        val saida = mutableListOf<Pair<Float, Bloco>>()
        var i = 0
        while (i < fil.size) {
            val fim = fimTabela(fil, i)
            if (fim > i + 1) { tabela(fil.subList(i, fim))?.let { t -> saida += fil[i].y0 to t; i = fim } ?: run { i = paragrafo(fil, i, esq, dir, p, corpo, grandes, saida) } }
            else i = paragrafo(fil, i, esq, dir, p, corpo, grandes, saida)
        }
        figs.forEach { f -> saida += f.y0 to fig(f) }
        return saida.sortedBy { it.first }.map { it.second }
    }

    /** Quebra uma linha onde há um vão largo: alguns PDFs guardam a fileira inteira da tabela numa linha só. */
    private fun dividir(l: LinhaPag): List<LinhaPag> {
        val r = mutableListOf<LinhaPag>(); var a = mutableListOf<Letra>(); var ult: Letra? = null
        for (c in l.letras) {
            val branco = Character.isWhitespace(c.c)
            if (!branco) {
                ult?.let { u -> if (c.x0 - u.x1 > l.tamanho * 1.6f) { while (a.isNotEmpty() && Character.isWhitespace(a.last().c)) a.removeAt(a.lastIndex); if (a.isNotEmpty()) r += LinhaPag(a); a = mutableListOf() } }
                ult = c
            }
            if (!branco || a.isNotEmpty()) a += c
        }
        while (a.isNotEmpty() && Character.isWhitespace(a.last().c)) a.removeAt(a.lastIndex)
        if (a.isNotEmpty()) r += LinhaPag(a)
        return r.ifEmpty { listOf(l) }
    }

    private fun fimTabela(f: List<Fileira>, de: Int): Int {
        if (f[de].cel.size < 2) return de
        var k = de + 1; var ultima = de + 1
        while (k < f.size) {
            val vao = f[k].y0 - f[k - 1].y1
            if (vao > maxOf(f[k].tamanho, f[k - 1].tamanho) * 2.4f) break
            if (f[k].cel.size >= 2) { ultima = k + 1; k++ }
            // Uma fileira com uma célula só continua a tabela se for resto de uma célula de cima
            else if (vao < f[k].tamanho * 0.7f && f[k].x0 > f[de].cel[0].x1 && k + 1 - ultima <= 3) k++
            else if (f[k].cel[0].x1 - f[k].cel[0].x0 < (f[de].x1 - f[de].x0) * 0.35f && k + 1 < f.size && f[k + 1].cel.size >= 2) k++
            else break
        }
        // As células soltas no fim, logo abaixo da última fileira, ainda são dela
        while (ultima < f.size && f[ultima].cel.size == 1 && f[ultima].x0 > f[de].cel[0].x1 && f[ultima].y0 - f[ultima - 1].y1 < f[ultima].tamanho * 0.5f) ultima++
        return ultima
    }

    private fun tabela(f: List<Fileira>): Tabela? {
        // Colunas: faixas de x em que as células das várias fileiras se sobrepõem. As fileiras com mais células mandam.
        val max = f.maxOf { it.cel.size }
        val guia = f.filter { it.cel.size == max }
        val cols = mutableListOf<FloatArray>()
        guia.flatMap { it.cel }.sortedBy { it.x0 }.forEach { c ->
            val u = cols.lastOrNull()
            if (u != null && c.x0 < u[1] - 1f) u[1] = maxOf(u[1], c.x1) else cols += floatArrayOf(c.x0, c.x1)
        }
        if (cols.size < 2 || cols.size < max) return null
        if (f.count { it.cel.size >= 2 } < 2) return null
        // Texto corrido em dois lados não é tabela
        if (cols.size == 2 && f.all { r -> r.cel.size == 2 && r.cel.all { it.texto.length > 45 } }) return null
        val linhas = mutableListOf<MutableList<MutableList<Trecho>>>()
        var antes: Fileira? = null
        f.forEach { r ->
            val a = antes
            val perto = a != null && r.y0 - a.y1 < r.tamanho * 0.45f
            // Resto da fileira de cima: sem a primeira coluna, ou uma célula cheia que continua em minúscula
            val cont = perto && (r.cel.size < cols.size && r.cel[0].x0 > cols[0][1] || r.cel.any { c ->
                c.texto.trimStart().first().isLowerCase() && a!!.cel.any { u ->
                    val k = cols.firstOrNull { u.x0 >= it[0] - 1f && u.x1 <= it[1] + 1f }
                    k != null && abs(u.x0 - c.x0) < 3f && u.x1 - k[0] > (k[1] - k[0]) * 0.85f && u.texto.length > 12
                }
            })
            if (!cont) linhas.add(MutableList(cols.size) { mutableListOf() })
            r.cel.forEach { c ->
                val k = cols.indices.maxByOrNull { j -> val s = minOf(c.x1, cols[j][1]) - maxOf(c.x0, cols[j][0]); if (s > 0) s else s - 1000 }!!
                val cel = linhas.last()[k]
                if (cel.isNotEmpty()) cel += Trecho(" ")
                cel += trechos(c, null)
            }
            antes = r
        }
        val negritoPri = f[0].cel.all { c -> c.letras.filter { !Character.isWhitespace(it.c) }.all { it.negrito } }
        val prontas = linhas.map { l -> l.map { aparar(it) } }
        val semNum = prontas[0].all { c -> Dados.numero(c.joinToString("") { it.texto }) == null } && prontas.drop(1).any { l -> l.any { c -> Dados.numero(c.joinToString("") { it.texto }) != null } }
        return Tabela(prontas, cabecalho = negritoPri || semNum)
    }

    private fun trechos(l: LinhaPag, corpo: Float?): List<Trecho> {
        val r = mutableListOf<Trecho>(); val sb = StringBuilder(); var ref: Letra? = null
        fun igual(a: Letra, b: Letra) = a.negrito == b.negrito && a.italico == b.italico && a.mono == b.mono && a.cor == b.cor && a.link == b.link && meio(a.tamanho) == meio(b.tamanho)
        fun solta() {
            val c = ref ?: return
            // Texto quase preto fica com a cor normal, para seguir o tema de quem abre
            val escuro = listOf(c.cor shr 16 and 255, c.cor shr 8 and 255, c.cor and 255).all { it < 60 }
            val t = meio(c.tamanho)
            r += Trecho(sb.toString(), c.negrito, c.italico, codigo = c.mono, link = c.link, cor = if (escuro || c.link != null) null else c.cor and 0xFFFFFF, tamanho = t.takeIf { corpo != null && abs(it - 11f) >= 0.5f })
            sb.clear()
        }
        for (c in l.letras) {
            if (!Character.isWhitespace(c.c) && ref != null && !igual(ref!!, c)) { solta(); ref = c } else if (ref == null) ref = c
            sb.append(when (c.c) { 0xFB00 -> "ff"; 0xFB01 -> "fi"; 0xFB02 -> "fl"; 0xFB03 -> "ffi"; 0xFB04 -> "ffl"; 0xAD -> "-"; 0xA0 -> " "; else -> String(Character.toChars(c.c)) })
        }
        solta()
        return compactar(r)
    }

    private fun ligar(a: List<Trecho>, b: List<Trecho>): List<Trecho> {
        if (a.isEmpty()) return b
        val u = a.last(); val t = u.texto.trimEnd()
        // Palavra cortada no fim da linha: "constru-" + "ção"
        if (t.length > 1 && t.last() in "-\u2010" && t[t.length - 2].isLetter() && b.firstOrNull()?.texto?.trimStart()?.firstOrNull()?.isLowerCase() == true)
            return compactar(a.dropLast(1) + u.copy(texto = t.dropLast(1)) + b)
        return compactar(a.dropLast(1) + u.copy(texto = "$t ") + b)
    }

    private fun paragrafo(f: List<Fileira>, de: Int, esq: Float, dir: Float, p: PaginaLida, corpo: Float, grandes: List<Float>, saida: MutableList<Pair<Float, Bloco>>): Int {
        fun junta(r: Fileira): LinhaPag = if (r.cel.size == 1) r.cel[0] else LinhaPag(r.cel.flatMapIndexed { i, c ->
            if (i == 0) c.letras else listOf(c.letras[0].let { Letra(9, r.cel[i - 1].x1, it.y0, it.x0, it.y1, it.tamanho, it.negrito, it.italico, it.mono, it.cor) }) + c.letras })
        val l0 = junta(f[de]); val t0 = l0.texto.trim()
        fun negrito(l: LinhaPag) = l.letras.filter { !Character.isWhitespace(it.c) }.all { it.negrito }
        val tam = meio(l0.tamanho)
        val marca = marcador.find(l0.texto) ?: traco.find(l0.texto)
        val largo = dir - esq
        val nivel = when {
            marca != null || t0.length > 200 || t0.none { it.isLetter() } -> 0
            grandes.any { abs(it - tam) < 0.3f } -> (grandes.indexOfFirst { abs(it - tam) < 0.3f } + 1).coerceAtMost(4)
            negrito(l0) && t0.length < 90 && t0.last() !in ".;," && tam >= corpo - 0.2f && l0.x1 < dir - largo * 0.12f &&
                (de + 1 >= f.size || !negrito(junta(f[de + 1])) || f[de + 1].y0 - f[de].y1 > tam * 0.6f) -> (grandes.size + 1).coerceIn(2, 5)
            else -> 0
        }
        var tr = trechos(l0, corpo)
        var k = de + 1; var ant = f[de]; var ultimo = l0
        val centro = abs((l0.x0 + l0.x1) / 2 - (esq + dir) / 2) < 5f && l0.x0 - esq > largo * 0.12f
        while (k < f.size && f[k].cel.size == 1 && ant.cel.size == 1) {
            val l = junta(f[k]); val vao = f[k].y0 - ant.y1
            if (abs(meio(l.tamanho) - tam) > 0.6f || vao > tam * 0.75f || vao < -tam) break
            if (marcador.containsMatchIn(l.texto) || traco.containsMatchIn(l.texto) || numerado.containsMatchIn(l.texto) && ultimo.x1 < dir - largo * 0.1f) break
            if (nivel > 0) { if (negrito(l) != negrito(l0) || vao > tam * 0.6f) break }
            else {
                // Linha curta termina o parágrafo; recuo na primeira linha começa outro
                val prox = l.texto.trim().substringBefore(' ').length * tam * 0.5f
                if (!centro && ultimo.x1 + prox < dir - largo * 0.06f) break
                if (marca == null && l.x0 > ultimo.x0 + tam * 0.9f && k > de + 1) break
                if (centro && abs((l.x0 + l.x1) / 2 - (esq + dir) / 2) > 5f) break
                if (negrito(l0) && !negrito(l) && ultimo.texto.trim().last() in ".:") break
            }
            tr = ligar(tr, trechos(l, corpo)); ultimo = l; ant = f[k]; k++
        }
        var ts = aparar(tr)
        if (marca != null && ts.isNotEmpty()) {
            // O marcador vira item de lista de verdade
            var cortar = (marcador.find(ts.joinToString("") { it.texto }) ?: traco.find(ts.joinToString("") { it.texto }))?.value?.length ?: 0
            ts = ts.mapNotNull { t -> if (cortar == 0) t else { val n = minOf(cortar, t.texto.length); cortar -= n; t.copy(texto = t.texto.drop(n)).takeIf { it.texto.isNotEmpty() } } }
            ts = aparar(ts)
        }
        if (ts.isNotEmpty()) saida += f[de].y0 to Paragrafo(
            if (nivel > 0) compactar(ts.map { it.copy(negrito = false, tamanho = null) }) else ts, nivel,
            if (marca != null) Lista.MARCADOR else null,
            if (marca != null) ((l0.x0 - esq) / 18f).toInt().coerceIn(0, 4) else 0,
            when { centro -> Alinhar.CENTRO; l0.x1 > dir - 3 && l0.x0 > esq + largo * 0.45f && k == de + 1 -> Alinhar.DIREITA; else -> Alinhar.ESQUERDA })
        return k
    }
}
