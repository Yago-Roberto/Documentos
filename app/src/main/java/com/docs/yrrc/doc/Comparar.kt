// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class Mudou(val nome: String) { ACRESCENTADO("Acrescentado"), REMOVIDO("Removido"), TROCADO("Trocado"), DESENHO("Desenho ou imagem"), TAMANHO("Tamanho da página") }

/**
 * Uma mudança, no lugar dela na versão nova. Cada faixa tem a página e os cantos, na ordem de [Letra.cantos]; o que foi
 * removido tem uma sem largura, onde estava o texto.
 */
class Diferenca(val tipo: Mudou, val antes: String, val agora: String, val pagina: Int, val faixas: List<Pair<Int, FloatArray>>)

/** As páginas de um documento, já lidas. */
class VersaoLida(val paginas: List<TextoDaPagina>, val tamanhos: List<Pair<Float, Float>>)

/** O que mudou de uma versão para a outra, pelas palavras. Não depende do MuPDF nem do Android, para dar para testar sem aparelho. */
object Comparar {
    internal class Palavra(var texto: String, val pagina: Int, /** Uma palavra dividida no fim da linha tem dois pedaços. */ val letras: MutableList<IntRange>, val x: Float, val y: Float)
    private class Beirada(val pagina: Int, val linha: Int, val pedacos: List<String>)

    /** Uma linha da beirada em pedaços: os números separados do resto. */
    private fun pedacos(s: String) = Regex("[0-9]+|[^0-9]+").findAll(s.trim()).map { it.value }.toList()

    internal class Versao(val v: VersaoLida) {
        var palavras = emptyList<Palavra>()
        private val beiradas = v.paginas.flatMapIndexed { p, t ->
            val alto = v.tamanhos[p].second
            t.linhas.mapIndexedNotNull { n, l ->
                val c = t.letras[l.inicio].cantos; val y = (c[1] + c[5]) / 2
                val s = pedacos(escrito(p, l.inicio until l.fim))
                // O mesmo texto no alto e no pé são dois modelos
                if ((y < alto * 0.1f || y > alto * 0.9f) && s.isNotEmpty()) Beirada(p, n, listOf(if (y < alto / 2) "alto" else "pé") + s) else null
            }
        }

        fun escrito(p: Int, r: IntRange) = buildString { for (k in r) appendCodePoint(v.paginas[p].letras[k].c) }

        private fun casa(m: List<String?>, l: List<String>) = m.size == l.size && m.indices.all { m[it]?.equals(l[it]) ?: l[it][0].isDigit() }

        /**
         * Os cabeçalhos e rodapés: linhas da beirada que aparecem em pelo menos metade das páginas, iguais ou com um número
         * que acompanha a página. No meio do texto, elas mudariam de lugar à toa. O número é nulo no modelo.
         */
        fun repetidos(): Set<List<String?>> {
            fun num(s: String) = s.toLongOrNull()
            val r = LinkedHashSet<List<String?>>()
            for (g in beiradas.groupBy { b -> b.pedacos.map { s -> s.takeIf { num(it) == null } } }.values) {
                val a = g[0]
                val modelo = a.pedacos.indices.map { k ->
                    if (g.all { it.pedacos[k] == a.pedacos[k] }) a.pedacos[k]
                    else if (g.map { b -> num(b.pedacos[k])?.minus(b.pagina) }.distinct().size == 1) null else ""
                }
                // Sem um modelo só, ainda pode haver linhas iguais entre as outras
                for (m in if ("" in modelo) g.map { it.pedacos }.distinct() else listOf(modelo)) {
                    val n = g.filter { casa(m, it.pedacos) }.map { it.pagina }.distinct().size
                    if (n >= 3 && n * 2 >= v.paginas.size) r += m
                }
            }
            return r
        }

        fun onde(m: List<String?>) = beiradas.filter { casa(m, it.pedacos) }.map { it.pagina to it.linha }

        fun separar(fora: Set<Pair<Int, Int>>) {
            val r = ArrayList<Palavra>()
            v.paginas.forEachIndexed { p, t ->
                var cortada = false
                t.linhas.forEachIndexed linha@{ n, l ->
                    if (p to n in fora) return@linha
                    var k = l.inicio
                    while (k < l.fim) {
                        if (Character.isWhitespace(t.letras[k].c) || t.letras[k].c == 0xA0) { k++; continue }
                        var fim = k; while (fim < l.fim && !Character.isWhitespace(t.letras[fim].c) && t.letras[fim].c != 0xA0) fim++
                        val s = escrito(p, k until fim); val c = t.letras[k].cantos
                        if (cortada && s[0].isLowerCase()) r.last().let { it.texto = it.texto.dropLast(1) + s; it.letras += k until fim }
                        else r += Palavra(s, p, mutableListOf(k until fim), (c[0] + c[6]) / 2, (c[1] + c[7]) / 2)
                        cortada = false
                        k = fim
                    }
                    cortada = r.lastOrNull()?.let { it.pagina == p && it.texto.length > 2 && it.texto.last() in "-\u00AD" } == true
                }
            }
            palavras = r
        }

        fun frase(r: IntRange) = r.joinToString(" ") { palavras[it].texto }

        /** Os cantos das palavras, com as da mesma linha juntas. */
        fun faixas(r: IntRange): List<Pair<Int, FloatArray>> {
            val trechos = ArrayList<Pair<Int, IntRange>>()
            for (i in r) for (l in palavras[i].letras) {
                val u = trechos.lastOrNull(); val p = palavras[i].pagina
                // Entre duas palavras seguidas só há espaços
                if (u != null && u.first == p && u.second.last < l.first && escrito(p, u.second.last + 1 until l.first).isBlank()) trechos[trechos.lastIndex] = p to (u.second.first..l.last)
                else trechos += p to l
            }
            return trechos.flatMap { (p, t) -> v.paginas[p].faixas(t.first, t.last + 1).map { p to it } }
        }

        /** Um risco sem largura entre a palavra [i] e a anterior. */
        fun vao(i: Int): List<Pair<Int, FloatArray>> {
            if (i > 0) faixas(i - 1..i - 1).lastOrNull()?.let { (p, f) -> return listOf(p to floatArrayOf(f[2], f[3], f[2], f[3], f[6], f[7], f[6], f[7])) }
            if (i in palavras.indices) faixas(i..i).firstOrNull()?.let { (p, f) -> return listOf(p to floatArrayOf(f[0], f[1], f[0], f[1], f[4], f[5], f[4], f[5])) }
            return emptyList()
        }
    }

    // ---------- As palavras ----------

    /** A maior subsequência crescente, pelo segundo valor. */
    private fun crescente(l: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val pontas = ArrayList<Int>(); val antes = IntArray(l.size) { -1 }
        for (i in l.indices) {
            var a = 0; var b = pontas.size
            while (a < b) { val m = (a + b) / 2; if (l[pontas[m]].second < l[i].second) a = m + 1 else b = m }
            if (a > 0) antes[i] = pontas[a - 1]
            if (a == pontas.size) pontas += i else pontas[a] = i
        }
        val r = ArrayList<Pair<Int, Int>>()
        var i = pontas.lastOrNull() ?: -1
        while (i >= 0) { r += l[i]; i = antes[i] }
        return r.asReversed()
    }

    /** Os trechos de [k] palavras que aparecem uma vez só em cada lado. */
    private fun unicos(a: IntArray, b: IntArray, k: Int): List<Pair<Int, Int>> {
        fun achar(x: IntArray): Map<List<Int>, Int> {
            val m = HashMap<List<Int>, Int>()
            for (i in 0..x.size - k) m.merge(List(k) { x[i + it] }, i) { _, _ -> -1 }
            return m
        }
        if (a.size < k || b.size < k) return emptyList()
        val mb = achar(b)
        return crescente(achar(a).mapNotNull { (w, i) -> mb[w]?.takeIf { i >= 0 && it >= 0 }?.let { i to it } }.sortedBy { it.first })
    }

    /** Junta em [r] os pares de palavras iguais. [i0] e [j0] são onde os trechos começam. */
    internal fun parear(a: IntArray, b: IntArray, i0: Int, j0: Int, r: MutableList<Pair<Int, Int>>) {
        var cab = 0; while (cab < a.size && cab < b.size && a[cab] == b[cab]) { r += i0 + cab to j0 + cab; cab++ }
        var pe = 0; while (pe < a.size - cab && pe < b.size - cab && a[a.size - 1 - pe] == b[b.size - 1 - pe]) pe++
        val ma = a.copyOfRange(cab, a.size - pe); val mb = b.copyOfRange(cab, b.size - pe)
        val i1 = i0 + cab; val j1 = j0 + cab
        if (ma.isNotEmpty() && mb.isNotEmpty()) {
            // Trechos maiores primeiro: uma palavra solta que se repete por acaso não puxa o resto para o lugar errado
            val ancoras = sequenceOf(4, 2, 1).map { unicos(ma, mb, it) }.firstOrNull { it.isNotEmpty() }
            if (ancoras != null) {
                var i = 0; var j = 0
                for ((x, y) in ancoras) {
                    if (x < i || y < j) continue
                    parear(ma.copyOfRange(i, x), mb.copyOfRange(j, y), i1 + i, j1 + j, r)
                    r += i1 + x to j1 + y
                    i = x + 1; j = y + 1
                }
                parear(ma.copyOfRange(i, ma.size), mb.copyOfRange(j, mb.size), i1 + i, j1 + j, r)
            } else if (ma.size.toLong() * mb.size <= 4_000_000) {
                // Só palavras repetidas: a maior sequência comum, pela tabela inteira
                val w = mb.size + 1; val t = IntArray((ma.size + 1) * w)
                for (i in ma.indices.reversed()) for (j in mb.indices.reversed())
                    t[i * w + j] = if (ma[i] == mb[j]) t[(i + 1) * w + j + 1] + 1 else max(t[(i + 1) * w + j], t[i * w + j + 1])
                var i = 0; var j = 0
                while (i < ma.size && j < mb.size) when {
                    ma[i] == mb[j] -> { r += i1 + i to j1 + j; i++; j++ }
                    t[(i + 1) * w + j] >= t[i * w + j + 1] -> i++
                    else -> j++
                }
            }
        }
        for (k in 0 until pe) r += i0 + a.size - pe + k to j0 + b.size - pe + k
    }

    /** Os vãos entre as palavras iguais. Um "de" sozinho entre duas trocas entra nelas, para a frase não sair em pedaços. */
    private fun trocas(a: Versao, b: Versao, iguais: List<Pair<Int, Int>>): List<Pair<IntRange, IntRange>> {
        val r = ArrayList<Pair<IntRange, IntRange>>()
        var i = 0; var j = 0
        for ((x, y) in iguais + (a.palavras.size to b.palavras.size)) {
            if (x > i || y > j) {
                val u = r.lastOrNull()
                val curta = u != null && x > i && y > j && i - u.first.last == 2 && j - u.second.last == 2 && !u.first.isEmpty() && !u.second.isEmpty() && b.palavras[j - 1].texto.length <= 3
                if (curta) r[r.lastIndex] = u!!.first.first until x to (u.second.first until y) else r += (i until x) to (j until y)
            }
            i = x + 1; j = y + 1
        }
        return r
    }

    /** As mudanças e, de cada página nova, a antiga que corresponde a ela, quando o texto não andou entre as duas. */
    class Resultado(val mudancas: List<Diferenca>, val pares: List<Pair<Int, Int>>, /** Páginas em que o texto correu e os desenhos não dão para comparar. */ val correram: List<Int>)

    fun texto(antiga: VersaoLida, nova: VersaoLida): Resultado {
        val a = Versao(antiga); val b = Versao(nova)
        // O que é cabeçalho numa versão também é na outra, mesmo que lá ele apareça em menos páginas
        val modelos = (a.repetidos() + b.repetidos()).toList()
        val la = modelos.map(a::onde); val lb = modelos.map(b::onde)
        a.separar(la.flatten().toSet()); b.separar(lb.flatten().toSet())
        val nomes = HashMap<String, Int>()
        fun numeros(v: Versao) = IntArray(v.palavras.size) { nomes.getOrPut(v.palavras[it].texto) { nomes.size } }
        val iguais = ArrayList<Pair<Int, Int>>().also { parear(numeros(a), numeros(b), 0, 0, it) }
        val r = ArrayList<Diferenca>()
        for ((x, y) in trocas(a, b, iguais)) {
            val tipo = if (x.isEmpty()) Mudou.ACRESCENTADO else if (y.isEmpty()) Mudou.REMOVIDO else Mudou.TROCADO
            val f = if (y.isEmpty()) b.vao(y.first) else b.faixas(y)
            r += Diferenca(tipo, a.frase(x), b.frase(y), f.firstOrNull()?.first ?: 0, f)
        }
        // Cabeçalho e rodapé: basta dizer uma vez
        fun trecho(v: Versao, x: Pair<Int, Int>) = v.v.paginas[x.first].linhas[x.second].let { it.inicio until it.fim }
        fun dito(v: Versao, x: Pair<Int, Int>) = v.escrito(x.first, trecho(v, x)).trim()
        fun emCima(v: Versao, x: Pair<Int, Int>) = v.v.paginas[x.first].letras[trecho(v, x).first].cantos[1] < v.v.tamanhos[x.first].second / 2
        val sairam = modelos.indices.filter { lb[it].isEmpty() && la[it].isNotEmpty() }.map { la[it][0] }.toMutableList()
        for (x in modelos.indices.filter { la[it].isEmpty() && lb[it].isNotEmpty() }.map { lb[it][0] }) {
            // Um cabeçalho novo toma o lugar de um cabeçalho, e um rodapé o de um rodapé
            val par = sairam.firstOrNull { emCima(a, it) == emCima(b, x) }?.also { sairam.remove(it) }
            val l = trecho(b, x)
            r += Diferenca(if (par != null) Mudou.TROCADO else Mudou.ACRESCENTADO, par?.let { dito(a, it) }.orEmpty(), dito(b, x), x.first,
                nova.paginas[x.first].faixas(l.first, l.last + 1).map { x.first to it })
        }
        for (x in sairam) r += Diferenca(Mudou.REMOVIDO, dito(a, x), "", min(x.first, max(nova.paginas.size - 1, 0)), emptyList())

        // Qual página antiga corresponde a cada nova: a que tem mais palavras em comum
        val votos = iguais.groupBy { b.palavras[it.second].pagina }
        val corresp = arrayOfNulls<Int>(nova.paginas.size)
        votos.forEach { (p, l) -> corresp[p] = l.groupingBy { a.palavras[it.first].pagina }.eachCount().maxByOrNull { it.value }!!.key }
        val textoA = a.palavras.mapTo(HashSet()) { it.pagina }; val textoB = b.palavras.mapTo(HashSet()) { it.pagina }
        // Páginas só de desenho seguem a anterior
        for (p in corresp.indices) if (corresp[p] == null && p !in textoB)
            corresp[p] = (if (p == 0) 0 else corresp[p - 1]?.plus(1))?.takeIf { it < antiga.paginas.size && it !in textoA }
        val pares = ArrayList<Pair<Int, Int>>(); val correram = ArrayList<Int>()
        corresp.forEachIndexed { p, q ->
            q ?: return@forEachIndexed
            val (aw, ah) = antiga.tamanhos[q]; val (bw, bh) = nova.tamanhos[p]
            if (abs(aw - bw) > 1 || abs(ah - bh) > 1) {
                fun mm(w: Float, h: Float) = "${Math.round(w * 25.4f / 72)} x ${Math.round(h * 25.4f / 72)} mm"
                r += Diferenca(Mudou.TAMANHO, mm(aw, ah), mm(bw, bh), p, emptyList())
                return@forEachIndexed
            }
            val l = votos[p].orEmpty()
            val fora = l.count { (i, j) -> val m = a.palavras[i]; val n = b.palavras[j]; m.pagina != q || abs(m.x - n.x) > 2 || abs(m.y - n.y) > 2 }
            if (fora * 10 > l.size) correram += p else pares += q to p
        }
        // Na ordem em que se lê a versão nova
        return Resultado(r.sortedWith(compareBy({ it.pagina }, { it.faixas.firstOrNull()?.second?.get(1) ?: -1f })), pares, correram)
    }

    // ---------- Os desenhos ----------

    private const val QUADRO = 8

    /**
     * Os retângulos em que as duas imagens são diferentes, em pontos da imagem: x0, y0, x1, y1. As cores vêm em ARGB, linha por
     * linha. O que toca em [tapados], que é o texto já comparado, fica de fora.
     */
    internal fun diferentes(a: IntArray, b: IntArray, w: Int, h: Int, tapados: List<FloatArray>): List<FloatArray> {
        val nx = (w + QUADRO - 1) / QUADRO; val ny = (h + QUADRO - 1) / QUADRO
        val mudou = BooleanArray(nx * ny)
        fun longe(p: Int, q: Int) = abs((p shr 16 and 255) - (q shr 16 and 255)) > 64 || abs((p shr 8 and 255) - (q shr 8 and 255)) > 64 || abs((p and 255) - (q and 255)) > 64
        for (ty in 0 until ny) for (tx in 0 until nx) {
            val x0 = tx * QUADRO; val y0 = ty * QUADRO; val x1 = min(x0 + QUADRO, w); val y1 = min(y0 + QUADRO, h)
            var n = 0
            for (y in y0 until y1) for (x in x0 until x1) if (a[y * w + x] != b[y * w + x] && longe(a[y * w + x], b[y * w + x])) n++
            // Um ponto ou dois são só a beirada de um traço
            mudou[ty * nx + tx] = n > 2 && tapados.none { it[0] < x1 && it[2] > x0 && it[1] < y1 && it[3] > y0 }
        }
        val r = ArrayList<FloatArray>()
        for (k in mudou.indices) {
            if (!mudou[k]) continue
            mudou[k] = false
            // Quadros vizinhos, com até dois de distância, são a mesma mudança
            val pilha = ArrayDeque(listOf(k)); var cx0 = nx; var cy0 = ny; var cx1 = 0; var cy1 = 0
            while (pilha.isNotEmpty()) {
                val i = pilha.removeLast(); val x = i % nx; val y = i / nx
                cx0 = min(cx0, x); cy0 = min(cy0, y); cx1 = max(cx1, x + 1); cy1 = max(cy1, y + 1)
                for (vy in max(0, y - 3)..min(ny - 1, y + 3)) for (vx in max(0, x - 3)..min(nx - 1, x + 3))
                    if (mudou[vy * nx + vx]) { mudou[vy * nx + vx] = false; pilha += vy * nx + vx }
            }
            r += floatArrayOf(cx0 * QUADRO.toFloat(), cy0 * QUADRO.toFloat(), cx1 * QUADRO.toFloat(), cy1 * QUADRO.toFloat())
        }
        // Uma área só, quando a página mudou por toda parte
        return if (r.size <= 12) r else listOf(floatArrayOf(r.minOf { it[0] }, r.minOf { it[1] }, r.maxOf { it[2] }, r.maxOf { it[3] }))
    }
}
