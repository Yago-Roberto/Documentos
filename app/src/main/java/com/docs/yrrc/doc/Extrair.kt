// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.graphics.Bitmap
import android.graphics.Color
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.DocumentWriter
import com.artifex.mupdf.fitz.Font
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.Page
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.StructuredTextWalker
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.docs.yrrc.conv.FiguraPag
import com.docs.yrrc.conv.Letra
import com.docs.yrrc.conv.LinhaPag
import com.docs.yrrc.conv.PaginaLida
import java.io.ByteArrayOutputStream
import java.io.File

/** Lê letras, posições, links e figuras das páginas, para montar um documento editável. Chame dentro de [Mu.run]. */
object Extrair {
    fun paginas(f: File, figuras: Boolean, progresso: (Int, Int) -> Unit = { _, _ -> }): List<PaginaLida> {
        val d = Document.openDocument(f.absolutePath)
        try {
            if (d.needsPassword()) throw IllegalStateException("Este arquivo tem senha. Abra no leitor, salve uma cópia sem senha e converta a cópia.")
            if (d.isReflowable) d.layout(595f, 842f, 11f)
            val n = d.countPages()
            return (0 until n).map { i ->
                progresso(i, n)
                val p = d.loadPage(i)
                try { pagina(p, figuras) } finally { p.destroy() }
            }
        } finally { d.destroy() }
    }

    private val pesados = listOf("bold", "black", "heavy")

    private class Estilo(val negrito: Boolean, val italico: Boolean, val mono: Boolean)

    private fun pagina(p: Page, comFiguras: Boolean): PaginaLida {
        val b = p.bounds
        val links = runCatching { p.links }.getOrNull().orEmpty().mapNotNull { l ->
            val u = l.uri ?: return@mapNotNull null
            if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("mailto:")) l.bounds to u else null
        }
        val linhas = mutableListOf<LinhaPag>()
        val figuras = mutableListOf<FiguraPag>()
        var letras = mutableListOf<Letra>()
        var deitada = false
        var maior = 0f
        // Perguntar o estilo da fonte a cada letra seria lento: guarda a última
        var fonte: Font? = null
        var estilo = Estilo(false, false, false)
        val st = p.toStructuredText("preserve-images,preserve-whitespace")
        try {
            st.walk(object : StructuredTextWalker {
                override fun onImageBlock(bbox: Rect, transform: Matrix, image: Image) {
                    val w = bbox.x1 - bbox.x0; val h = bbox.y1 - bbox.y0
                    maior = maxOf(maior, w * h)
                    if (!comFiguras || w < 12 || h < 12) return
                    runCatching { imagem(bbox, transform, image) }.getOrNull()?.let { (bytes, ext) ->
                        figuras += FiguraPag(bbox.x0 - b.x0, bbox.y0 - b.y0, bbox.x1 - b.x0, bbox.y1 - b.y0, bytes, ext)
                    }
                }
                override fun beginTextBlock(bbox: Rect, flags: Int) {}
                override fun endTextBlock() {}
                override fun beginLine(bbox: Rect, wmode: Int, dir: Point) { letras = mutableListOf(); deitada = kotlin.math.abs(dir.y) > 0.3f }
                override fun endLine() {
                    // Texto na vertical (carimbos e margens) atrapalha a ordem de leitura
                    if (letras.isNotEmpty() && !deitada) linhas += LinhaPag(letras)
                    letras = mutableListOf()
                }
                override fun onChar(c: Int, origin: Point, font: Font, size: Float, q: Quad, argb: Int, flags: Int, bidi: Int) {
                    if (font !== fonte) {
                        fonte = font
                        // Muitos PDFs só dizem o peso no nome da fonte
                        val n = font.name.orEmpty().lowercase()
                        estilo = Estilo(font.isBold || pesados.any { it in n }, font.isItalic || "italic" in n || "oblique" in n, font.isMono)
                    }
                    val x0 = minOf(q.ul_x, q.ll_x); val x1 = maxOf(q.ur_x, q.lr_x)
                    val y0 = minOf(q.ul_y, q.ur_y); val y1 = maxOf(q.ll_y, q.lr_y)
                    val cx = (x0 + x1) / 2; val cy = (y0 + y1) / 2
                    val link = links.firstOrNull { (r, _) -> cx >= r.x0 && cx <= r.x1 && cy >= r.y0 && cy <= r.y1 }?.second
                    letras += Letra(c, x0 - b.x0, y0 - b.y0, x1 - b.x0, y1 - b.y0, size, estilo.negrito, estilo.italico, estilo.mono, argb and 0xFFFFFF, link)
                }
                override fun beginStruct(standard: String?, raw: String?, index: Int) {}
                override fun endStruct() {}
                override fun onVector(bbox: Rect, info: StructuredTextWalker.VectorInfo, argb: Int) {}
            })
        } finally { st.destroy() }
        val area = (b.x1 - b.x0) * (b.y1 - b.y0)
        // Digitalização que já veio com o texto reconhecido: a imagem da folha inteira só repetiria o texto
        val texto = linhas.sumOf { it.letras.size } >= 100
        return PaginaLida(b.x1 - b.x0, b.y1 - b.y0, linhas, if (texto) figuras.filter { (it.x1 - it.x0) * (it.y1 - it.y0) < area * 0.85f } else figuras, maior / area)
    }

    /** Redesenha a imagem como aparece na página (girada, com máscara e em RGB) e devolve JPEG ou PNG. */
    private fun imagem(bbox: Rect, t: Matrix, img: Image): Pair<ByteArray, String> {
        val w = bbox.x1 - bbox.x0; val h = bbox.y1 - bbox.y0
        val k = (maxOf(img.width, img.height) / maxOf(w, h)).coerceAtMost(1800f / maxOf(w, h)).coerceAtLeast(1f)
        val bmp = Bitmap.createBitmap((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        try {
            bmp.eraseColor(Color.WHITE)
            val dev = AndroidDrawDevice(bmp, 0, 0, false)
            try {
                dev.fillImage(img, Matrix(t.a * k, t.b * k, t.c * k, t.d * k, (t.e - bbox.x0) * k, (t.f - bbox.y0) * k), 1f, 0)
                dev.close()
            } finally { dev.destroy() }
            // Desenhos com poucas cores ficam melhores em PNG; fotos, em JPEG
            val cores = HashSet<Int>()
            val px = maxOf(1, bmp.width / 60); val py = maxOf(1, bmp.height / 60)
            var y = 0
            while (y < bmp.height && cores.size <= 200) { var x = 0; while (x < bmp.width) { cores += bmp.getPixel(x, y); x += px }; y += py }
            val o = ByteArrayOutputStream()
            val foto = cores.size > 200
            bmp.compress(if (foto) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 88, o)
            return o.toByteArray() to if (foto) "jpg" else "png"
        } finally { bmp.recycle() }
    }

    /** Uma página por arquivo SVG, com o texto como contorno, para ficar igual em qualquer programa. */
    fun paraSvg(f: File, pasta: File, nome: String, progresso: (Int, Int) -> Unit): List<File> {
        val tmp = File(pasta, "svg").apply { deleteRecursively(); mkdirs() }
        val d = Document.openDocument(f.absolutePath)
        try {
            val n = d.countPages()
            for (i in 0 until n) {
                progresso(i, n)
                val w = DocumentWriter(File(tmp, "p%05d_.svg".format(i)).absolutePath, "svg", "text=path")
                try {
                    val p = d.loadPage(i)
                    try { p.run(w.beginPage(p.bounds), Matrix()); w.endPage() } finally { p.destroy() }
                    w.close()
                } finally { w.destroy() }
            }
        } finally { d.destroy() }
        val feitos = tmp.listFiles().orEmpty().filter { it.length() > 0 }.sortedBy { it.name }
        val dig = feitos.size.toString().length
        return feitos.mapIndexed { i, a ->
            val s = File(pasta, if (feitos.size == 1) "$nome.svg" else "$nome - ${(i + 1).toString().padStart(dig, '0')}.svg")
            s.delete()
            if (!a.renameTo(s)) a.copyTo(s, overwrite = true)
            s
        }.also { tmp.deleteRecursively() }
    }
}
