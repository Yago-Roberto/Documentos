// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Font
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.StructuredTextWalker
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.docs.yrrc.conv.PaginaLida
import com.docs.yrrc.ocr.ImagemOcr
import com.docs.yrrc.ocr.Ocr
import com.docs.yrrc.ocr.PaginaOcr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Reconhecimento de texto (OCR) em páginas digitalizadas e fotos. Os modelos vão dentro do app e nada sai do aparelho.
 * Eles ocupam memória, então são carregados no começo de cada trabalho e soltos no fim.
 */
object Reconhecer {
    private val fila = Executors.newSingleThreadExecutor { r -> Thread(r, "ocr") }.asCoroutineDispatcher()

    /** Lado maior da imagem lida, em pixels: uma A4 fica perto de 220 pontos por polegada. */
    private const val LADO = 2600f
    private const val DPI = 300f

    /** Lê imagens com os modelos já carregados. */
    class Leitor internal constructor(private val ocr: Ocr) {
        suspend fun ler(bmp: Bitmap): PaginaOcr {
            val c = coroutineContext
            val img = ImagemOcr(bmp.width, bmp.height, IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) })
            return withContext(fila) { ocr.ler(img) { c.ensureActive() } }
        }
    }

    suspend fun <T> usar(ctx: Context, bloco: suspend (Leitor) -> T): T {
        fun modelo(n: String) = ctx.assets.open("ocr/$n.onnx").use { it.readBytes() }
        var ocr: Ocr? = null
        try {
            withContext(fila) { ocr = Ocr(modelo("deteccao"), modelo("leitura"), Runtime.getRuntime().availableProcessors().coerceIn(1, 4)) }
            return bloco(Leitor(ocr!!))
        } finally { withContext(kotlinx.coroutines.NonCancellable + fila) { ocr?.close() } }
    }

    /** Desenha a página para o OCR e devolve quantos pixels vale cada ponto. Chame dentro de [Mu.run]. */
    private fun desenhar(d: Document, i: Int): Pair<Bitmap, Float> {
        val p = d.loadPage(i)
        try {
            val b = p.bounds
            val k = min(DPI / 72, LADO / max(b.x1 - b.x0, b.y1 - b.y0))
            return AndroidDrawDevice.drawPage(p, Matrix(k)) to k
        } finally { p.destroy() }
    }

    // ---------- Para o conversor ----------

    /** A página é uma digitalização: quase não tem texto, ou é uma imagem inteira com pouca coisa por cima, como um carimbo. */
    fun precisa(p: PaginaLida): Boolean {
        val n = p.linhas.sumOf { l -> l.letras.count { !Character.isWhitespace(it.c) } }
        return n < 8 || (p.cobertura > 0.6f && n < 100)
    }

    /** Troca as páginas digitalizadas de [ps] pelo texto reconhecido nelas. */
    suspend fun completar(ctx: Context, f: File, ps: List<PaginaLida>, andar: (String) -> Unit): List<PaginaLida> {
        val faltam = ps.indices.filter { precisa(ps[it]) }
        if (faltam.isEmpty()) return ps
        val r = ps.toMutableList()
        usar(ctx) { leitor ->
            val d = Mu.run { Document.openDocument(f.absolutePath) }
            try {
                Mu.run { if (d.isReflowable) d.layout(595f, 842f, 11f) }
                faltam.forEachIndexed { k, i ->
                    andar("Reconhecendo o texto, página ${k + 1} de ${faltam.size}")
                    val (bmp, esc) = Mu.run { desenhar(d, i) }
                    val o = try { leitor.ler(bmp) } finally { bmp.recycle() }
                    if (temTexto(o)) o.paraPagina(esc).let { n ->
                        // As figuras pequenas continuam no lugar; a digitalização inteira sai, porque virou texto
                        val area = ps[i].largura * ps[i].altura
                        val figs = if (n.largura == ps[i].largura || kotlin.math.abs(n.largura - ps[i].largura) < 2) ps[i].figuras.filter { (it.x1 - it.x0) * (it.y1 - it.y0) < area * 0.6f } else emptyList()
                        r[i] = PaginaLida(n.largura, n.altura, n.linhas, figs)
                    }
                }
            } finally { withContext(kotlinx.coroutines.NonCancellable) { Mu.run { d.destroy() } } }
        }
        return r
    }

    /** Texto de uma foto como página de documento, ou nulo se não houver texto nela. */
    suspend fun foto(ctx: Context, f: File): PaginaLida? {
        val bmp = withContext(Dispatchers.IO) { abrirFoto(f) }
        try {
            val o = usar(ctx) { it.ler(bmp) }
            return if (temTexto(o)) o.paraPagina(max(bmp.width, bmp.height) / 842f) else null
        } finally { bmp.recycle() }
    }

    private fun temTexto(o: PaginaOcr) = o.linhas.sumOf { l -> l.letras.count { Character.isLetterOrDigit(it.c) } } >= 3

    private fun abrirFoto(f: File): Bitmap {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, i, _ ->
            val m = max(i.size.width, i.size.height)
            if (m > LADO) d.setTargetSize((i.size.width * LADO / m).toInt().coerceAtLeast(1), (i.size.height * LADO / m).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        if (!b.hasAlpha()) return b
        // Transparente viraria preto
        return Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(b, 0f, 0f, null) }; b.recycle() }
    }

    // ---------- Texto invisível por cima da digitalização ----------

    /** Resultado de [pesquisavel]: páginas em que o texto entrou e páginas que estavam sem texto. */
    class Feito(val lidas: List<Int>, val semTexto: Int)

    /**
     * Põe o texto reconhecido, invisível, sobre cada página digitalizada de [d]. A imagem não muda, e o texto
     * passa a poder ser buscado, marcado e copiado.
     */
    suspend fun pesquisavel(ctx: Context, d: PDFDocument, andar: (Int, Int) -> Unit): Feito {
        val c = coroutineContext
        val faltam = Mu.run { (0 until d.countPages()).filter { i -> c.ensureActive(); semTexto(d, i) } }
        if (faltam.isEmpty()) return Feito(emptyList(), 0)
        // Lê tudo antes de escrever, para cancelar no meio não deixar o documento pela metade
        val prontas = usar(ctx) { leitor ->
            faltam.mapIndexedNotNull { k, i ->
                andar(k + 1, faltam.size)
                val (bmp, esc) = Mu.run { desenhar(d, i) }
                val o = try { leitor.ler(bmp) } finally { bmp.recycle() }
                if (o.linhas.isEmpty()) null else Triple(i, o, esc)
            }
        }
        if (prontas.isNotEmpty()) Mu.run {
            runCatching { d.enableJournal() }
            d.beginOperation("Reconhecer texto")
            try {
                val fonte = Font("Helvetica")
                val ref = d.addFont(fonte)
                prontas.forEach { (i, o, k) -> camada(d, i, o, k, fonte, ref) }
                d.endOperation()
            } catch (e: Throwable) { d.abandonOperation(); throw e }
        }
        return Feito(prontas.map { it.first }, faltam.size)
    }

    private fun semTexto(d: PDFDocument, i: Int): Boolean {
        // Página que o app já leu, mesmo que tenha pouco texto
        val fontes = d.findPage(i).get("Resources").let { if (it.isNull) it else it.get("Font") }
        if (!fontes.isNull && !fontes.get("OcrF").isNull) return false
        val p = d.loadPage(i)
        try {
            var n = 0; var figura = 0f
            val b = p.bounds
            val st = p.toStructuredText("preserve-images")
            try {
                st.walk(object : StructuredTextWalker {
                    override fun onImageBlock(bbox: Rect, transform: Matrix, image: Image) { figura = max(figura, (bbox.x1 - bbox.x0) * (bbox.y1 - bbox.y0)) }
                    override fun beginTextBlock(bbox: Rect, flags: Int) {}
                    override fun endTextBlock() {}
                    override fun beginLine(bbox: Rect, wmode: Int, dir: Point) {}
                    override fun endLine() {}
                    override fun onChar(c: Int, origin: Point, font: Font, size: Float, q: Quad, argb: Int, flags: Int, bidi: Int) { if (!Character.isWhitespace(c)) n++ }
                    override fun beginStruct(standard: String?, raw: String?, index: Int) {}
                    override fun endStruct() {}
                    override fun onVector(bbox: Rect, info: StructuredTextWalker.VectorInfo, argb: Int) {}
                })
            } finally { st.destroy() }
            return n < 8 || (figura > 0.6f * (b.x1 - b.x0) * (b.y1 - b.y0) && n < 100)
        } finally { p.destroy() }
    }

    private fun camada(d: PDFDocument, i: Int, o: PaginaOcr, k: Float, fonte: Font, ref: PDFObject) {
        val p = d.loadPage(i) as PDFPage
        val b: Rect; val inv: FloatArray; val jaTem: List<Rect>
        try {
            b = p.bounds
            inv = inversa(p.transform)
            val st = p.toStructuredText()
            jaTem = try { st.blocks.flatMap { bl -> bl.lines.map { it.bbox } } } finally { st.destroy() }
        } finally { p.destroy() }
        val s = StringBuilder("q BT 3 Tr /OcrF 1 Tf\n")
        for (l in o.linhas) {
            val cx = l.cx / k + b.x0; val cy = l.cy / k + b.y0
            // Um carimbo digital por cima já tem o próprio texto
            if (jaTem.any { cx >= it.x0 && cx <= it.x1 && cy >= it.y0 && cy <= it.y1 }) continue
            val co = cos(l.ang); val se = sin(l.ang)
            val tam = l.h * 0.8f / k
            // Começo da linha de base: um quarto da altura acima do pé da caixa
            val v = l.h * 0.26f / k; val u = -l.w / 2 / k
            var a = 0
            while (a < l.letras.size) {
                // Uma palavra por vez, com o espaço depois dela, esticada para ficar em cima da original
                var z = a
                while (z < l.letras.size - 1 && l.letras[z].c != 32) z++
                val gl = (a..z).map { fonte.encodeCharacter(l.letras[it].c).let { g -> if (g > 0) g else fonte.encodeCharacter('?'.code) } }
                val natural = gl.sumOf { fonte.advanceGlyph(it).toDouble() }.toFloat() * tam
                val larg = (l.letras[z].u1 - l.letras[a].u0) / k
                if (natural > 0 && larg > 0) {
                    val e = larg / natural
                    val x = u + l.letras[a].u0 / k
                    val m = vezes(floatArrayOf(co * tam * e, se * tam * e, se * tam, -co * tam, cx + x * co - v * se, cy + x * se + v * co), inv)
                    s.append(m.joinToString(" ") { "%.4f".format(Locale.ROOT, it) }).append(" Tm <").append(gl.joinToString("") { "%04X".format(it) }).append("> Tj\n")
                }
                a = z + 1
            }
        }
        s.append("ET Q\n")

        val pag = d.findPage(i)
        // Os recursos podem vir da página de cima na árvore: copia para não mudar as outras
        val velho = pag.get("Resources").takeIf { !it.isNull }
        val res = velho ?: d.newDictionary().also { n ->
            val pai = pag.getInheritable("Resources")
            if (!pai.isNull) pai.resolve().forEachPar { ch, va -> n.put(ch, va) }
            pag.put("Resources", n)
        }
        val fontes = d.newDictionary()
        res.get("Font").takeIf { !it.isNull }?.resolve()?.forEachPar { ch, va -> fontes.put(ch, va) }
        fontes.put("OcrF", ref)
        res.put("Font", fontes)
        val novo = d.newArray()
        novo.push(d.addStream("q\n"))
        val atual = pag.get("Contents")
        if (atual.isArray) for (j in 0 until atual.size()) novo.push(atual.get(j)) else if (!atual.isNull) novo.push(atual)
        novo.push(d.addStream("\nQ\n$s"))
        pag.put("Contents", novo)
    }

    private inline fun PDFObject.forEachPar(f: (PDFObject, PDFObject) -> Unit) { for (ch in this) f(ch, get(ch)) }

    /** Do sistema de coordenadas do MuPDF, com o y para baixo, para o da página no PDF. */
    private fun inversa(m: Matrix): FloatArray {
        val det = m.a * m.d - m.b * m.c
        return floatArrayOf(m.d / det, -m.b / det, -m.c / det, m.a / det, (m.c * m.f - m.d * m.e) / det, (m.b * m.e - m.a * m.f) / det)
    }

    private fun vezes(a: FloatArray, b: FloatArray) = floatArrayOf(
        a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3],
        a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5],
    )
}
