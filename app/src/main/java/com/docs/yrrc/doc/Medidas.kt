// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import com.artifex.mupdf.fitz.ColorSpace
import com.artifex.mupdf.fitz.DefaultColorSpaces
import com.artifex.mupdf.fitz.Device
import com.artifex.mupdf.fitz.Font
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Path
import com.artifex.mupdf.fitz.PathWalker
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.Shade
import com.artifex.mupdf.fitz.StrokeState
import com.artifex.mupdf.fitz.Text
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Medida sobre um desenho em escala. [minimo] é de quantos pontos ela precisa. */
enum class TipoMedida(val nome: String, val minimo: Int) { DISTANCIA("Distância", 2), PERIMETRO("Perímetro", 2), AREA("Área", 3) }

/** [pontos] em pontos do papel, como a página é vista. A [escala] diz quantas vezes o real é maior que o papel. */
data class Medida(val tipo: TipoMedida, val pontos: List<Pair<Float, Float>>, val escala: Float) {
    /** O contorno, em metros. Numa área, ele fecha. */
    val comprimento: Double get() {
        val l = if (tipo == TipoMedida.AREA && pontos.size > 2) pontos + pontos[0] else pontos
        return l.zipWithNext { a, b -> hypot((a.first - b.first).toDouble(), (a.second - b.second).toDouble()) }.sum() * METRO * escala
    }

    /** O dobro da área com sinal e o centro. As contas partem do primeiro ponto, para não perder precisão longe da origem. */
    private fun cruz(): Triple<Double, Double, Double> {
        val o = pontos.firstOrNull() ?: return Triple(0.0, 0.0, 0.0)
        val l = pontos.map { (it.first - o.first).toDouble() to (it.second - o.second).toDouble() }
        var a = 0.0; var x = 0.0; var y = 0.0
        for (i in l.indices) {
            val p = l[i]; val q = l[(i + 1) % l.size]
            val c = p.first * q.second - q.first * p.second
            a += c; x += (p.first + q.first) * c; y += (p.second + q.second) * c
        }
        return if (abs(a) < 1e-6) Triple(a, o.first.toDouble(), o.second.toDouble()) else Triple(a, o.first + x / (3 * a), o.second + y / (3 * a))
    }

    /** Em metros quadrados. */
    val superficie: Double get() = abs(cruz().first / 2) * (METRO * escala) * (METRO * escala)

    val valor: String get() = if (tipo == TipoMedida.AREA) superficieEscrita(superficie) else comprimentoEscrito(comprimento)

    /** Onde o valor é escrito: no centro da área ou na metade do caminho. */
    val lugarDoValor: Pair<Float, Float> get() {
        if (tipo == TipoMedida.AREA) return cruz().let { it.second.toFloat() to it.third.toFloat() }
        fun d(a: Pair<Float, Float>, b: Pair<Float, Float>) = hypot(a.first - b.first, a.second - b.second)
        var falta = pontos.zipWithNext(::d).sum() / 2
        for ((a, b) in pontos.zipWithNext()) {
            val t = d(a, b)
            if (t >= falta && t > 0) return (a.first + (b.first - a.first) * falta / t) to (a.second + (b.second - a.second) * falta / t)
            falta -= t
        }
        return pontos.lastOrNull() ?: (0f to 0f)
    }

    val pronta get() = pontos.size >= tipo.minimo && comprimento > 0

    companion object {
        /** Um ponto do papel, em metros. */
        const val METRO = 0.0254 / 72
        private val pt = Locale.forLanguageTag("pt-BR")
        private fun n(v: Double, casas: Int) = "%.${casas}f".format(pt, v)

        /** Um comprimento em metros, na unidade em que ele se lê melhor. */
        fun comprimentoEscrito(m: Double) = when { m >= 1 -> "${n(m, 2)} m"; m >= 0.01 -> "${n(m * 100, 1)} cm"; else -> "${n(m * 1000, 1)} mm" }
        fun superficieEscrita(m2: Double) = if (m2 >= 1) "${n(m2, 2)} m²" else "${n(m2 * 1e4, 1)} cm²"

        /** "1:50", ou "1:47,3" numa escala tirada de uma medida conhecida. */
        fun escalaEscrita(e: Float) = "1:" + n(e.toDouble(), 2).trimEnd('0').trimEnd(',')

        /** Lê "50", "1:50" ou "47,3". Nulo se não é uma escala. */
        fun lerNumero(t: String): Float? = t.trim().removePrefix("1:").trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it > 0 }
    }
}

/**
 * Grava a medida no PDF e acha as linhas do desenho. A medida é uma cota comum do PDF, que os outros leitores também
 * mostram. Deve ser chamado dentro de [Mu.run].
 */
object Medidor {
    /** A escala, guardada na anotação. É o que diz que ela é uma medida nossa. */
    const val CHAVE = "DocEscala"
    private val AZUL = floatArrayOf(0.059f, 0.373f, 0.722f)

    private fun n(v: Float) = "%.4f".format(Locale.ROOT, v)

    fun gravar(d: PDFDocument, pg: PDFPage, m: Medida) {
        val pts = m.pontos.map { Point(it.first, it.second) }.toTypedArray()
        val a = when (m.tipo) {
            TipoMedida.DISTANCIA -> pg.createAnnotation(PDFAnnotation.TYPE_LINE).apply { setLine(pts[0], pts[1]) }
            TipoMedida.PERIMETRO -> pg.createAnnotation(PDFAnnotation.TYPE_POLY_LINE).apply { setVertices(pts) }
            TipoMedida.AREA -> pg.createAnnotation(PDFAnnotation.TYPE_POLYGON).apply { setVertices(pts) }
        }
        val b = pg.bounds
        // Numa prancha grande, a letra acompanha a folha
        val tam = (max(b.x1 - b.x0, b.y1 - b.y0) / 84).coerceIn(8f, 30f)
        val valor = m.valor
        a.setContents(valor); a.setColor(AZUL); a.setBorderWidth(tam / 8); a.update()

        val v = Matrix.Inverted(pg.transform)
        fun ponto(x: Float, y: Float) = Point(x * v.a + y * v.c + v.e, x * v.b + y * v.d + v.f)
        val f = Font("Helvetica")
        val larg = try { valor.sumOf { f.advanceGlyph(f.encodeCharacter(it.code)).toDouble() }.toFloat() * tam } finally { f.destroy() }
        val (cx, cy) = m.lugarDoValor
        val cw = larg / 2 + tam * 0.6f; val ch = tam * 0.8f
        val caixa = listOf(cx - cw to cy - ch, cx + cw to cy - ch, cx + cw to cy + ch, cx - cw to cy + ch)
        fun caminho(l: List<Pair<Float, Float>>) = l.withIndex().joinToString("") { (i, p) -> ponto(p.first, p.second).let { "${n(it.x)} ${n(it.y)} ${if (i == 0) "m" else "l"} " } }
        val azul = AZUL.joinToString(" ", transform = ::n)
        val s = StringBuilder("q $azul RG $azul rg ${n(tam / 8)} w 1 J 1 j ")
        if (m.tipo == TipoMedida.AREA) s.append("q /Claro gs ${caminho(m.pontos)}h f Q ${caminho(m.pontos)}h S ") else s.append("${caminho(m.pontos)}S ")
        val k = tam * 0.3f
        for ((x, y) in m.pontos) s.append("1 g ${caminho(listOf(x - k to y, x to y - k, x + k to y, x to y + k))}h B ")
        // A base do texto e os dois sentidos dele, para sair em pé também numa página girada
        val tx = cx - larg / 2; val ty = cy + tam * 0.36f
        val o = ponto(tx, ty); val d1 = ponto(tx + 1, ty); val d2 = ponto(tx, ty - 1)
        s.append("$azul rg ${caminho(caixa)}h f 1 g BT /Letra ${n(tam)} Tf ${listOf(d1.x - o.x, d1.y - o.y, d2.x - o.x, d2.y - o.y, o.x, o.y).joinToString(" ", transform = ::n)} Tm " +
            "<${Escritor.letras(valor)}> Tj ET Q")

        val todos = (m.pontos.flatMap { listOf(it.first - tam to it.second - tam, it.first + tam to it.second + tam) } + caixa).map { ponto(it.first, it.second) }
        // O retângulo da anotação e o do desenho são o mesmo, para o desenho não esticar
        val r = Rect(todos.minOf { it.x }, todos.minOf { it.y }, todos.maxOf { it.x }, todos.maxOf { it.y })
        val dic = d.newDictionary().apply {
            put("Type", d.newName("XObject")); put("Subtype", d.newName("Form")); put("BBox", r)
            put("Resources", d.newDictionary().apply {
                put("Font", d.newDictionary().apply { put("Letra", d.newDictionary().apply {
                    put("Type", d.newName("Font")); put("Subtype", d.newName("Type1")); put("BaseFont", d.newName("Helvetica")); put("Encoding", d.newName("WinAnsiEncoding"))
                }) })
                put("ExtGState", d.newDictionary().apply { put("Claro", d.newDictionary().apply { put("ca", 0.15f) }) })
            })
        }
        val obj = a.getObject()
        obj.put("AP", d.newDictionary().apply { put("N", d.addStream(s.toString(), dic)) })
        obj.put("Rect", r)
        obj.put(CHAVE, d.newReal(m.escala))
        obj.put("IT", d.newName(when (m.tipo) { TipoMedida.DISTANCIA -> "LineDimension"; TipoMedida.PERIMETRO -> "PolyLineDimension"; TipoMedida.AREA -> "PolygonDimension" }))
        // A escala como o PDF a descreve, para outros programas
        fun unidade(u: String, c: Float) = d.newArray().apply { push(d.newDictionary().apply { put("U", d.newString(u)); put("C", c); put("D", d.newInteger(100)) }) }
        obj.put("Measure", d.newDictionary().apply {
            put("Type", d.newName("Measure")); put("Subtype", d.newName("RL")); put("R", d.newString(Medida.escalaEscrita(m.escala).replace(',', '.')))
            put("X", unidade("m", (Medida.METRO * m.escala).toFloat())); put("D", unidade("m", 1f)); put("A", unidade("m2", 1f))
        })
    }

    /** Os traços retos do desenho da página, em x0, y0, x1, y1, para a medida se prender neles. */
    fun linhas(pg: PDFPage): List<FloatArray> {
        val r = ArrayList<FloatArray>()
        val dev = Tracos(r)
        try { pg.run(dev, Matrix()); dev.close() } finally { dev.destroy() }
        return r
    }

    /** O ponto do desenho mais perto de ([x], [y]), até [alcance]. As pontas e os cantos ganham do meio de uma linha. */
    fun prender(linhas: List<FloatArray>, x: Float, y: Float, alcance: Float): Pair<Float, Float>? {
        var ponta: Pair<Float, Float>? = null; var dp = alcance
        var meio: Pair<Float, Float>? = null; var dm = alcance
        for (l in linhas) {
            // A maioria das linhas de uma prancha está longe
            if (min(l[0], l[2]) - alcance > x || max(l[0], l[2]) + alcance < x || min(l[1], l[3]) - alcance > y || max(l[1], l[3]) + alcance < y) continue
            for (i in 0..2 step 2) { val d = hypot(l[i] - x, l[i + 1] - y); if (d < dp) { dp = d; ponta = l[i] to l[i + 1] } }
            val dx = l[2] - l[0]; val dy = l[3] - l[1]; val q = dx * dx + dy * dy
            if (q > 0) {
                val k = (((x - l[0]) * dx + (y - l[1]) * dy) / q).coerceIn(0f, 1f)
                val px = l[0] + dx * k; val py = l[1] + dy * k
                val d = hypot(px - x, py - y)
                if (d < dm) { dm = d; meio = px to py }
            }
        }
        return ponta ?: meio
    }

    /** Dispositivo que só guarda as linhas retas e as pontas das curvas. */
    private class Tracos(val r: MutableList<FloatArray>) : Device() {
        private fun ler(p: Path, m: Matrix) {
            if (r.size > MAX) return
            p.walk(object : PathWalker {
                var x = 0f; var y = 0f; var ix = 0f; var iy = 0f
                fun por(a: Float, b: Float, c: Float, d: Float) {
                    val l = floatArrayOf(a * m.a + b * m.c + m.e, a * m.b + b * m.d + m.f, c * m.a + d * m.c + m.e, c * m.b + d * m.d + m.f)
                    if (l.all { it.isFinite() }) r += l
                }
                override fun moveTo(a: Float, b: Float) { x = a; y = b; ix = a; iy = b }
                override fun lineTo(a: Float, b: Float) { por(x, y, a, b); x = a; y = b }
                // De uma curva, só as pontas servem para prender
                override fun curveTo(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float) { por(x, y, x, y); por(e, f, e, f); x = e; y = f }
                override fun closePath() { por(x, y, ix, iy); x = ix; y = iy }
            })
        }
        // As etiquetas e as marcas das medidas já feitas não são do desenho
        private fun nossa(c: FloatArray?) = c != null && c.size == 3 && c.indices.all { abs(c[it] - AZUL[it]) < 0.004f }
        override fun fillPath(p: Path, evenOdd: Boolean, m: Matrix, cs: ColorSpace?, c: FloatArray?, a: Float, cp: Int) { if (!nossa(c)) ler(p, m) }
        override fun strokePath(p: Path, s: StrokeState?, m: Matrix, cs: ColorSpace?, c: FloatArray?, a: Float, cp: Int) { if (!nossa(c)) ler(p, m) }
        override fun close() {}
        override fun clipPath(p: Path?, e: Boolean, m: Matrix?) {}
        override fun clipStrokePath(p: Path?, s: StrokeState?, m: Matrix?) {}
        override fun fillText(t: Text?, m: Matrix?, cs: ColorSpace?, c: FloatArray?, a: Float, cp: Int) {}
        override fun strokeText(t: Text?, s: StrokeState?, m: Matrix?, cs: ColorSpace?, c: FloatArray?, a: Float, cp: Int) {}
        override fun clipText(t: Text?, m: Matrix?) {}
        override fun clipStrokeText(t: Text?, s: StrokeState?, m: Matrix?) {}
        override fun ignoreText(t: Text?, m: Matrix?) {}
        override fun fillShade(s: Shade?, m: Matrix?, a: Float, cp: Int) {}
        override fun fillImage(i: Image?, m: Matrix?, a: Float, cp: Int) {}
        override fun fillImageMask(i: Image?, m: Matrix?, cs: ColorSpace?, c: FloatArray?, a: Float, cp: Int) {}
        override fun clipImageMask(i: Image?, m: Matrix?) {}
        override fun popClip() {}
        override fun beginMask(r: Rect?, l: Boolean, cs: ColorSpace?, c: FloatArray?, cp: Int) {}
        override fun endMask() {}
        override fun beginGroup(r: Rect?, cs: ColorSpace?, i: Boolean, k: Boolean, b: Int, a: Float) {}
        override fun endGroup() {}
        override fun beginTile(a: Rect?, v: Rect?, x: Float, y: Float, m: Matrix?, id: Int, doc: Int): Int = 0
        override fun endTile() {}
        override fun renderFlags(a: Int, b: Int) {}
        override fun setDefaultColorSpaces(d: DefaultColorSpaces?) {}
        override fun beginLayer(n: String?) {}
        override fun endLayer() {}
        override fun beginStructure(s: Int, r: String?, i: Int) {}
        override fun endStructure() {}
        override fun beginMetatext(m: Int, t: String?) {}
        override fun endMetatext() {}
    }

    /** Limite de linhas por página, para uma prancha enorme não encher a memória. */
    private const val MAX = 400_000
}
