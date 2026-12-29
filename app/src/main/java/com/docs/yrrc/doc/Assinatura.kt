// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.docs.yrrc.scan.Ajuste
import com.docs.yrrc.scan.Filtros
import kotlin.math.max
import kotlin.math.min

/** Prepara a imagem de uma assinatura pronta: tira o papel de trás e a sobra em volta. */
object Assinatura {
    private const val LADO = 1600

    /** Lê a imagem já girada como a câmera marcou, com a transparência que ela tiver. */
    fun ler(ctx: Context, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            val maior = max(info.size.width, info.size.height)
            if (maior > LADO) {
                val k = LADO.toFloat() / maior
                d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            }
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }

    /** Nulo quando não sobra nada visível. */
    fun preparar(b: Bitmap, tirarFundo: Boolean): Bitmap? {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        if (tirarFundo) tirarPapel(px, w, h)
        val c = sobra(px, w, h) ?: return null
        return Bitmap.createBitmap(px, c[1] * w + c[0], w, c[2] - c[0], c[3] - c[1], Bitmap.Config.ARGB_8888)
    }

    fun transparente(b: Bitmap): Boolean {
        if (!b.hasAlpha()) return false
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        return transparente(px)
    }

    /** Verdadeiro se a imagem já vem recortada, e não só com um canto arredondado. */
    internal fun transparente(px: IntArray) = px.count { it ushr 24 < 128 } > px.size / 10

    /**
     * Deixa só a tinta. O filtro do scanner iguala a luz do papel e o leva ao branco; depois, cada ponto vira a cor
     * da tinta com a transparência que, sobre branco, dá a mesma cor de antes.
     */
    internal fun tirarPapel(px: IntArray, w: Int, h: Int) {
        for (i in px.indices) px[i] = sobreBranco(px[i])
        Filtros.aplicar(px, w, h, Ajuste())
        for (i in px.indices) {
            val p = px[i]
            val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
            val a = 255 - min(r, min(g, b))
            // Abaixo disto é grão do papel; logo acima, a transparência cresce aos poucos para o traço não serrilhar
            val s = if (a <= GRAO) 0 else min(255, (a - GRAO) * 255 / (200 - GRAO))
            px[i] = if (s == 0) 0 else {
                fun tinta(v: Int) = (255 - (255 - v) * 255 / a).coerceIn(0, 255)
                (s shl 24) or (tinta(r) shl 16) or (tinta(g) shl 8) or tinta(b)
            }
        }
    }

    private const val GRAO = 28

    private fun sobreBranco(p: Int): Int {
        val a = p ushr 24
        if (a == 255) return p
        fun m(v: Int) = (v * a + 255 * (255 - a)) / 255
        return (255 shl 24) or (m(p shr 16 and 255) shl 16) or (m(p shr 8 and 255) shl 8) or m(p and 255)
    }

    /** Esquerda, alto, direita e baixo do que aparece, com uma folga pequena. Um cisco solto não conta. */
    internal fun sobra(px: IntArray, w: Int, h: Int): IntArray? {
        val col = IntArray(w); val lin = IntArray(h)
        for (y in 0 until h) for (x in 0 until w) if (px[y * w + x] ushr 24 > 40) { col[x]++; lin[y]++ }
        val minimo = max(1, min(w, h) / 200)
        fun pontas(v: IntArray): Pair<Int, Int>? {
            val a = v.indexOfFirst { it >= minimo }
            return if (a < 0) null else a to v.indexOfLast { it >= minimo } + 1
        }
        val (x0, x1) = pontas(col) ?: return null
        val (y0, y1) = pontas(lin) ?: return null
        val f = max(2, max(x1 - x0, y1 - y0) / 60)
        return intArrayOf(max(0, x0 - f), max(0, y0 - f), min(w, x1 + f), min(h, y1 + f))
    }
}
