// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import com.artifex.mupdf.fitz.Buffer
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Rect

/**
 * Tarja que apaga de verdade. A do MuPDF tira o texto, os traços e os pontos de imagem sob o retângulo, mas deixa
 * cópias do que estava escrito em outros lugares do PDF: comentários, valores de formulário, texto para leitores de
 * tela, dados de outros programas e propriedades do documento. Aqui essas cópias saem também.
 */
internal object Tarja {
    // Texto alternativo escrito dentro do conteúdo da página, entre parênteses ou em hexadecimal
    private val alternativo = Regex("/(?:ActualText|Alt|E)\\s*(?:\\([^\\\\()]*+(?:\\\\[\\s\\S][^\\\\()]*+)*+\\)|<[0-9A-Fa-f\\s]*+>)")
    private val chavesAlternativas = listOf("ActualText", "Alt", "E")

    internal fun semTextoAlternativo(conteudo: String): String = alternativo.replace(conteudo, "")

    /**
     * Deve rodar dentro de uma operação do diário do MuPDF, para dar para desfazer. As [anteriores] da mesma página são
     * refeitas junto, porque uma tarja nova que encosta numa antiga tiraria o preto dela.
     */
    fun aplicar(d: PDFDocument, pagina: Int, area: Rect, anteriores: List<Rect> = emptyList()) {
        val p = d.loadPage(pagina) as PDFPage
        try {
            fun toca(r: Rect) = r.x0 < area.x1 && r.x1 > area.x0 && r.y0 < area.y1 && r.y1 > area.y0
            p.annotations.orEmpty().filter { it.type != PDFAnnotation.TYPE_WIDGET && toca(it.bounds) }.forEach { p.deleteAnnotation(it) }
            p.widgets.orEmpty().filter { toca(it.bounds) }.forEach { w ->
                // O valor pode estar no campo que reúne vários quadros
                var o: PDFObject = w.`object`
                var nivel = 0
                while (o.isDictionary && nivel++ < 16) {
                    for (k in listOf("V", "DV", "RV", "AP", "MK", "TU", "Opt")) o.delete(k)
                    o = o.get("Parent")
                }
                p.deleteAnnotation(w)
            }
            (anteriores + area).forEach { r -> p.createAnnotation(PDFAnnotation.TYPE_REDACT).apply { setRect(r); update() } }
            p.applyRedactions(true, PDFPage.REDACT_IMAGE_PIXELS, PDFPage.REDACT_LINE_ART_REMOVE_IF_TOUCHED, PDFPage.REDACT_TEXT_REMOVE)
            p.update()
        } finally { p.destroy() }

        val o = d.findPage(pagina)
        for (k in listOf("PieceInfo", "Thumb", "Metadata")) o.delete(k)
        val c = o.get("Contents")
        if (c.isArray) for (i in 0 until c.size()) limpar(c.get(i)) else limpar(c)
        recursos(o.getInheritable("Resources"), 0)

        val raiz = d.trailer.get("Root")
        for (k in listOf("StructTreeRoot", "MarkInfo", "Metadata", "PieceInfo")) raiz.delete(k)
        val form = raiz.get("AcroForm")
        if (form.isDictionary) form.delete("XFA")
        d.trailer.delete("Info")
    }

    private fun limpar(fluxo: PDFObject) {
        if (!fluxo.isStream) return
        val antes = String(fluxo.readStream(), Charsets.ISO_8859_1) // guarda os bytes como estão
        val depois = semTextoAlternativo(antes)
        if (depois.length != antes.length) fluxo.writeStream(Buffer().apply { writeBytes(depois.toByteArray(Charsets.ISO_8859_1)) })
    }

    /** O iterador de um dicionário do MuPDF devolve as chaves. */
    private fun valores(o: PDFObject): List<PDFObject> = if (o.isDictionary) o.map { o.get(it) } else emptyList()

    /** Desenhos reaproveitados e propriedades de texto que a página usa. */
    private fun recursos(r: PDFObject, nivel: Int) {
        if (!r.isDictionary || nivel > 8) return
        for (v in valores(r.get("Properties"))) if (v.isDictionary) chavesAlternativas.forEach { v.delete(it) }
        for (x in valores(r.get("XObject"))) if (x.isStream && x.get("Subtype").asName() == "Form") {
            limpar(x); x.delete("PieceInfo"); x.delete("Metadata")
            recursos(x.get("Resources"), nivel + 1)
        }
    }
}
