// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.scan

import java.util.stream.IntStream
import kotlin.math.max
import kotlin.math.min

enum class Filtro(val nome: String) {
    AUTO("Automático"), ORIGINAL("Original"), CINZA("Cinza"), PRETO("Preto e branco")
}

/** Tratamento da página já recortada. [brilho] e [contraste] vão de -1 a 1. */
data class Ajuste(val filtro: Filtro = Filtro.AUTO, val brilho: Float = 0f, val contraste: Float = 0f)

/** Filtros da digitalização. Trabalham direto nos pixels ARGB, com uma linha por vez em paralelo. */
object Filtros {
    /** Muda [px] no lugar. */
    fun aplicar(px: IntArray, w: Int, h: Int, a: Ajuste) {
        when (a.filtro) {
            Filtro.ORIGINAL -> {}
            Filtro.AUTO, Filtro.CINZA -> clarear(px, w, h, a.filtro == Filtro.CINZA)
            Filtro.PRETO -> { clarear(px, w, h, true); limiar(px, w, h, a); return }
        }
        if (a.brilho != 0f || a.contraste != 0f) {
            val t = curva(a)
            linhas(h) { y -> for (i in y * w until (y + 1) * w) { val p = px[i]; px[i] = cor(t[p shr 16 and 255], t[p shr 8 and 255], t[p and 255]) } }
        }
    }

    private fun linhas(h: Int, f: (Int) -> Unit) = IntStream.range(0, h).parallel().forEach(f)
    private fun cor(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b
    private fun luz(p: Int) = (77 * (p shr 16 and 255) + 150 * (p shr 8 and 255) + 29 * (p and 255)) shr 8

    private fun curva(a: Ajuste) = IntArray(256) {
        val k = if (a.contraste >= 0) 1 + a.contraste * 1.5f else 1 + a.contraste * 0.7f
        ((it - 140) * k + 140 + a.brilho * 80).toInt().coerceIn(0, 255)
    }

    /**
     * Tira a sombra e deixa o papel branco: estima a cor do papel em volta de cada ponto e divide por ela.
     * A cor da tinta fica, porque a divisão é a mesma conta para o papel e para o que está escrito nele.
     */
    private fun clarear(px: IntArray, w: Int, h: Int, cinza: Boolean) {
        val passo = max(4, max(w, h) / 110)
        val gw = (w + passo - 1) / passo; val gh = (h + passo - 1) / passo
        val fundo = Array(3) { FloatArray(gw * gh) }
        // Cor do papel em cada quadradinho: a média dos pontos mais claros, que são os que não têm tinta
        linhas(gh) { gy ->
            val hist = IntArray(256)
            for (gx in 0 until gw) {
                hist.fill(0); var n = 0
                val x0 = gx * passo; val x1 = min(w, x0 + passo); val y0 = gy * passo; val y1 = min(h, y0 + passo)
                for (y in y0 until y1) for (x in x0 until x1) { hist[luz(px[y * w + x])]++; n++ }
                var corte = 255; var acima = 0
                while (corte > 0 && acima + hist[corte] < n * 0.3f) { acima += hist[corte]; corte-- }
                var r = 0; var g = 0; var b = 0; var m = 0
                for (y in y0 until y1) for (x in x0 until x1) { val p = px[y * w + x]; if (luz(p) >= corte) { r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255; m++ } }
                val i = gy * gw + gx; m = max(1, m)
                fundo[0][i] = r.toFloat() / m; fundo[1][i] = g.toFloat() / m; fundo[2][i] = b.toFloat() / m
            }
        }
        // Papel típico da página, para não clarear uma foto ou uma tarja escura como se fossem sombra
        val claros = FloatArray(gw * gh) { (fundo[0][it] * 77 + fundo[1][it] * 150 + fundo[2][it] * 29) / 256 }
        val tipico = claros.sortedArray()[(claros.size * 0.8f).toInt().coerceAtMost(claros.size - 1)]
        preencher(fundo, claros, gw, gh, tipico)
        // O branco sai um pouco antes do papel estimado, para o grão do papel sumir
        val saida = IntArray(1025) { i ->
            val v = i / 1024f * 1.12f // 1 é o papel
            val t = ((v - 0.12f) / (0.98f - 0.12f)).coerceIn(0f, 1f)
            // Escurece um pouco o meio: letra fraca fica mais firme
            val c = t * (0.72f + 0.28f * t)
            (c * 255).toInt().coerceIn(0, 255)
        }
        linhas(h) { y ->
            val fy = ((y + 0.5f) / passo - 0.5f).coerceIn(0f, gh - 1f); val j = min(fy.toInt(), max(0, gh - 2)); val ty = fy - j; val j2 = min(j + 1, gh - 1)
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / passo - 0.5f).coerceIn(0f, gw - 1f); val i = min(fx.toInt(), max(0, gw - 2)); val tx = fx - i; val i2 = min(i + 1, gw - 1)
                val p = px[y * w + x]
                fun canal(k: Int, v: Int): Int {
                    val f = fundo[k]
                    val b = (f[j * gw + i] * (1 - tx) + f[j * gw + i2] * tx) * (1 - ty) + (f[j2 * gw + i] * (1 - tx) + f[j2 * gw + i2] * tx) * ty
                    return min(1024, (v / max(12f, b) / 1.12f * 1024).toInt())
                }
                var r = canal(0, p shr 16 and 255); var g = canal(1, p shr 8 and 255); var b = canal(2, p and 255)
                if (cinza) { val l = (77 * r + 150 * g + 29 * b) shr 8; r = l; g = l; b = l }
                px[y * w + x] = cor(saida[r], saida[g], saida[b])
            }
        }
        limparBeiras(px, w, h)
        nitidez(px, w, h)
    }

    /** Troca os quadradinhos cobertos por tinta ou figura pelo papel em volta e alisa o resultado. */
    private fun preencher(fundo: Array<FloatArray>, claros: FloatArray, gw: Int, gh: Int, tipico: Float) {
        // Um quadradinho bem mais escuro que os vizinhos claros está coberto; sombra muda devagar e passa
        val r = max(2, max(gw, gh) / 14)
        val teto = maximo(claros, gw, gh, r)
        val vale = BooleanArray(claros.size) { claros[it] >= teto[it] * 0.86f && claros[it] >= tipico * 0.3f }
        if (vale.none { it }) return
        val peso = FloatArray(claros.size) { if (vale[it]) 1f else 0f }
        for (k in 0..2) for (i in claros.indices) fundo[k][i] *= peso[i]
        // Média ponderada em janelas cada vez maiores, até todo mundo ter um valor
        val soma = Array(3) { FloatArray(claros.size) }; val visto = BooleanArray(claros.size)
        var raio = 1
        while (raio < 2 * max(gw, gh)) {
            val p = caixa(peso, gw, gh, raio); val c = Array(3) { caixa(fundo[it], gw, gh, raio) }
            for (i in claros.indices) if (!visto[i] && p[i] > 0.24f / 1f) { visto[i] = true; for (k in 0..2) soma[k][i] = c[k][i] / p[i] }
            if (visto.all { it }) break
            if (raio > max(gw, gh)) for (i in claros.indices) if (!visto[i] && p[i] > 0f) { visto[i] = true; for (k in 0..2) soma[k][i] = c[k][i] / p[i] }
            raio *= 2
        }
        for (k in 0..2) { val a = caixa(caixa(soma[k], gw, gh, 1), gw, gh, 1); a.copyInto(fundo[k]) }
    }

    private fun maximo(v: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val a = FloatArray(v.size) { i -> val x = i % w; val y = i / w; var m = 0f; for (u in max(0, x - r)..min(w - 1, x + r)) m = max(m, v[y * w + u]); m }
        return FloatArray(v.size) { i -> val x = i % w; val y = i / w; var m = 0f; for (u in max(0, y - r)..min(h - 1, y + r)) m = max(m, a[u * w + x]); m }
    }

    /** Média numa janela quadrada de raio [r]. */
    private fun caixa(v: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val s = DoubleArray((w + 1) * (h + 1))
        for (y in 0 until h) { var l = 0.0; for (x in 0 until w) { l += v[y * w + x]; s[(y + 1) * (w + 1) + x + 1] = s[y * (w + 1) + x + 1] + l } }
        return FloatArray(v.size) { i ->
            val x = i % w; val y = i / w
            val x0 = max(0, x - r); val x1 = min(w, x + r + 1); val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
            ((s[y1 * (w + 1) + x1] - s[y0 * (w + 1) + x1] - s[y1 * (w + 1) + x0] + s[y0 * (w + 1) + x0]) / ((x1 - x0) * (y1 - y0))).toFloat()
        }
    }

    /** Papel curvo deixa uma lasca da mesa na beira. Ela só some quando o papel branco aparece logo depois. */
    private fun limparBeiras(px: IntArray, w: Int, h: Int) {
        fun trilha(inicio: Int, passo: Int, limite: Int) {
            var n = 0
            while (n < limite && luz(px[inicio + n * passo]) < 200) n++
            if (n == 0 || n >= limite) return
            // Mais dois pontos de folga para a transição entre a mesa e o papel
            for (k in 0 until min(limite, n + 2)) px[inicio + k * passo] = -1
        }
        val lx = max(3, w / 40); val ly = max(3, h / 40)
        linhas(h) { y -> trilha(y * w, 1, lx); trilha(y * w + w - 1, -1, lx) }
        IntStream.range(0, w).parallel().forEach { x -> trilha(x, w, ly); trilha((h - 1) * w + x, -w, ly) }
    }

    /** Realce leve das bordas, medido na luz para não criar contornos coloridos. */
    private fun nitidez(px: IntArray, w: Int, h: Int) {
        if (w < 3 || h < 3) return
        val l = ByteArray(w * h)
        linhas(h) { y -> for (i in y * w until (y + 1) * w) l[i] = luz(px[i]).toByte() }
        fun v(i: Int) = l[i].toInt() and 255
        linhas(h - 2) { yy ->
            val y = yy + 1
            for (x in 1 until w - 1) {
                val i = y * w + x; val c = v(i)
                val m = (4 * c + 2 * (v(i - 1) + v(i + 1) + v(i - w) + v(i + w)) + v(i - w - 1) + v(i - w + 1) + v(i + w - 1) + v(i + w + 1)) / 16
                val d = (c - m) * 7 / 10
                if (d < -2 || d > 2) { val p = px[i]; px[i] = cor(((p shr 16 and 255) + d).coerceIn(0, 255), ((p shr 8 and 255) + d).coerceIn(0, 255), ((p and 255) + d).coerceIn(0, 255)) }
            }
        }
    }

    /** Só preto e branco puros. O corte acompanha o que há em volta, então letra clara e tarja escura saem legíveis. */
    private fun limiar(px: IntArray, w: Int, h: Int, a: Ajuste) {
        val r = max(8, max(w, h) / 90)
        val k = 0.22f - a.contraste * 0.15f; val desl = -a.brilho * 60
        // As somas ficam por faixas, para uma foto de 12 MP não pedir centenas de MB de uma vez.
        // Os valores saem de uma cópia da luz, porque as faixas vizinhas leem linhas umas das outras.
        val luz = ByteArray(w * h)
        linhas(h) { y -> for (i in y * w until (y + 1) * w) luz[i] = px[i].toByte() }
        val alt = 128
        linhas((h + alt - 1) / alt) { f ->
            val yi = f * alt; val yf = min(h, yi + alt)
            val de = max(0, yi - r); val ate = min(h, yf + r + 1); val lw = w + 1
            // A conta pode dar a volta no Int: a diferença entre dois cantos sempre cabe
            val s = IntArray(lw * (ate - de + 1)); val q = IntArray(lw * (ate - de + 1))
            for (y in de until ate) {
                var l = 0; var m = 0
                for (x in 0 until w) {
                    val v = luz[y * w + x].toInt() and 255; l += v; m += v * v
                    val i = (y - de + 1) * lw + x + 1; s[i] = s[i - lw] + l; q[i] = q[i - lw] + m
                }
            }
            for (y in yi until yf) {
                val c = (max(0, y - r) - de) * lw; val b = (min(h, y + r + 1) - de) * lw; val na = (b - c) / lw
                for (x in 0 until w) {
                    val x0 = max(0, x - r); val x1 = min(w, x + r + 1); val n = ((x1 - x0) * na).toDouble()
                    val m = (s[b + x1] - s[c + x1] - s[b + x0] + s[c + x0]) / n
                    val d = kotlin.math.sqrt(max(0.0, (q[b + x1] - q[c + x1] - q[b + x0] + q[c + x0]) / n - m * m))
                    // Sauvola, com piso para tarjas e teto para o papel limpo não ganhar pontos
                    val t = (m * (1 + k * (d / 128 - 1))).coerceIn(70.0, 205.0) + desl
                    val i = y * w + x
                    px[i] = if ((luz[i].toInt() and 255) > t) -1 else (255 shl 24)
                }
            }
        }
    }
}
