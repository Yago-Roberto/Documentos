// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.graphics.Bitmap
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.DocumentWriter
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import java.io.File

/**
 * Operações em PDF feitas no próprio aparelho. Cada função abre e fecha os documentos que usa e
 * deve ser chamada dentro de [Mu.run].
 */
object Ferramentas {

    private const val SALVAR = "garbage=compact,compress"

    /** Escreve qualquer documento que o MuPDF abre (EPUB, XPS, CBZ, imagem...) como PDF. */
    fun paraPdf(doc: Document, destino: File, progresso: (Int, Int) -> Unit = { _, _ -> }) {
        val w = DocumentWriter(destino.absolutePath, "pdf", "compress")
        try {
            val n = doc.countPages()
            for (i in 0 until n) {
                progresso(i, n)
                val p = doc.loadPage(i)
                try {
                    val dev = w.beginPage(p.bounds)
                    p.run(dev, Matrix())
                    w.endPage()
                } finally { p.destroy() }
            }
        } finally { w.close(); w.destroy() }
    }

    /** Abre um arquivo que não pede senha. Sem esta conferência o MuPDF falha depois, com uma mensagem que não ajuda. */
    private fun abrir(f: File): Document {
        val d = Document.openDocument(f.absolutePath)
        if (d.needsPassword()) { d.destroy(); throw IllegalStateException("Este arquivo tem senha. Tire a senha em Ferramentas e tente de novo.") }
        return d
    }

    private fun abrirComoPdf(f: File, temp: File): PDFDocument {
        val d = abrir(f)
        if (d is PDFDocument) return d
        try {
            if (d.isReflowable) d.layout(420f, 680f, 11f)
            val t = File(temp, "conv_${System.nanoTime()}.pdf")
            paraPdf(d, t)
            return Document.openDocument(t.absolutePath) as PDFDocument
        } finally { d.destroy() }
    }

    fun contarPaginas(f: File): Int {
        val d = abrir(f)
        try {
            if (d.isReflowable) d.layout(420f, 680f, 11f)
            return d.countPages()
        } finally { d.destroy() }
    }

    /** Junta os arquivos na ordem dada. Arquivos que não são PDF são convertidos antes. */
    fun juntar(arquivos: List<File>, destino: File, temp: File, progresso: (Int) -> Unit = {}) {
        val saida = PDFDocument()
        try {
            arquivos.forEachIndexed { k, f ->
                val src = abrirComoPdf(f, temp)
                try {
                    val n = src.countPages()
                    val mapa = saida.newPDFGraftMap()
                    for (i in 0 until n) mapa.graftPage(-1, src, i)
                } finally { src.destroy() }
                progresso(k)
            }
            saida.save(destino.absolutePath, SALVAR)
        } finally { saida.destroy() }
    }

    /** Copia só as páginas pedidas (base 0), na ordem dada, para um PDF novo. */
    fun extrair(origem: File, paginas: List<Int>, destino: File, temp: File) {
        val src = abrirComoPdf(origem, temp)
        val saida = PDFDocument()
        try {
            val mapa = saida.newPDFGraftMap()
            paginas.forEach { mapa.graftPage(-1, src, it) }
            saida.save(destino.absolutePath, SALVAR)
        } finally { saida.destroy(); src.destroy() }
    }

    /** Separa cada página num PDF próprio dentro de [pasta] e devolve os arquivos criados. */
    fun separar(origem: File, pasta: File, nomeBase: String, temp: File): List<File> {
        val src = abrirComoPdf(origem, temp)
        try {
            val n = src.countPages()
            val dig = n.toString().length
            return (0 until n).map { i ->
                val saida = PDFDocument()
                try {
                    saida.newPDFGraftMap().graftPage(-1, src, i)
                    val f = File(pasta, "$nomeBase - ${(i + 1).toString().padStart(dig, '0')}.pdf")
                    saida.save(f.absolutePath, SALVAR)
                    f
                } finally { saida.destroy() }
            }
        } finally { src.destroy() }
    }

    /**
     * Reorganiza as páginas: [ordem] lista as páginas originais (base 0) que ficam, na nova ordem,
     * e [giros] soma graus de rotação a páginas originais.
     */
    fun organizar(origem: File, ordem: List<Int>, giros: Map<Int, Int>, destino: File, temp: File) {
        val d = abrirComoPdf(origem, temp)
        try {
            giros.forEach { (pag, graus) ->
                if (graus % 360 != 0) {
                    val obj = d.findPage(pag)
                    val atual = runCatching { obj.get("Rotate").asInteger() }.getOrDefault(0)
                    obj.put("Rotate", ((atual + graus) % 360 + 360) % 360)
                }
            }
            d.rearrangePages(ordem.toIntArray())
            d.save(destino.absolutePath, SALVAR)
        } finally { d.destroy() }
    }

    /** Compressão sem perda: remove objetos repetidos, compacta fontes e fluxos. */
    fun comprimir(origem: File, destino: File, temp: File) {
        val d = abrirComoPdf(origem, temp)
        try {
            runCatching { d.subsetFonts() }
            d.save(destino.absolutePath, "garbage=deduplicate,compress,compress-fonts,compress-images,clean")
        } finally { d.destroy() }
    }

    fun temSenha(f: File): Boolean {
        val d = Document.openDocument(f.absolutePath)
        try { return d.needsPassword() } finally { d.destroy() }
    }

    /** O que há de errado com uma senha nova, ou nulo se ela serve. */
    fun problemaDaSenha(s: String): String? = when {
        s.isEmpty() -> "Escreva uma senha"
        // O PDF guarda no máximo 127 bytes, e o MuPDF não passa emojis do jeito que outros leitores esperam
        s.toByteArray().size > 120 -> "A senha é longa demais"
        s.any { it.isSurrogate() || it.isISOControl() } -> "Use só letras, números e sinais"
        else -> null
    }

    /** Valor entre aspas para as opções do MuPDF, onde a vírgula separa uma opção da outra. */
    internal fun entreAspas(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    /** Grava uma cópia que só abre com [senha] (AES de 256 bits) e confere se ela abre mesmo. */
    fun porSenha(origem: File, senha: String, destino: File) {
        problemaDaSenha(senha)?.let { throw IllegalStateException(it) }
        val d = abrir(origem) as? PDFDocument ?: throw IllegalStateException("Escolha um PDF.")
        try {
            if (!d.trailer.get("Encrypt").isNull) throw IllegalStateException("Quem criou este PDF limitou as mudanças nele.")
            val s = entreAspas(senha)
            d.save(destino.absolutePath, "$SALVAR,encrypt=aes-256,user-password=$s,owner-password=$s")
        } finally { d.destroy() }
        val c = Document.openDocument(destino.absolutePath)
        val abre = try { c.needsPassword() && c.authenticatePassword(senha) && c.countPages() > 0 } finally { c.destroy() }
        if (!abre) { destino.delete(); throw IllegalStateException("Não foi possível pôr esta senha. Tente outra.") }
    }

    /** Grava uma cópia sem senha. Devolve falso se [senha] não abre o arquivo. */
    fun tirarSenha(origem: File, senha: String, destino: File): Boolean {
        val d = Document.openDocument(origem.absolutePath) as? PDFDocument ?: throw IllegalStateException("Escolha um PDF.")
        try {
            if (d.needsPassword() && !d.authenticatePassword(senha)) return false
            d.save(destino.absolutePath, "$SALVAR,encrypt=none")
            return true
        } finally { d.destroy() }
    }

    /**
     * Monta um PDF com uma imagem por página. As imagens já vêm prontas em JPEG ou PNG.
     * [a4] encaixa cada imagem numa folha A4 com margem; senão a página tem o formato da imagem.
     */
    fun imagensParaPdf(imagens: List<File>, destino: File, a4: Boolean, margemA4: Float = 28f) {
        val d = PDFDocument()
        try {
            imagens.forEach { f ->
                val img = Image(f.absolutePath)
                try {
                    val iw = img.width.toFloat().coerceAtLeast(1f)
                    val ih = img.height.toFloat().coerceAtLeast(1f)
                    val deitada = iw > ih
                    val (pw, ph) = if (a4) (if (deitada) 842f to 595f else 595f to 842f)
                    else (if (deitada) 842f to 842f * ih / iw else 595f to 595f * ih / iw)
                    val margem = if (a4) margemA4 else 0f
                    val esc = minOf((pw - 2 * margem) / iw, (ph - 2 * margem) / ih)
                    val w = iw * esc
                    val h = ih * esc
                    val x = (pw - w) / 2
                    val y = (ph - h) / 2
                    val obj = d.addImage(img)
                    val xobj = d.newDictionary()
                    xobj.put("Im0", obj)
                    val res = d.newDictionary()
                    res.put("XObject", xobj)
                    val conteudo = "q %.3f 0 0 %.3f %.3f %.3f cm /Im0 Do Q".format(java.util.Locale.ROOT, w, h, x, y)
                    val pagina = d.addPage(Rect(0f, 0f, pw, ph), 0, res, conteudo)
                    d.insertPage(-1, pagina)
                } finally { img.destroy() }
            }
            d.save(destino.absolutePath, SALVAR)
        } finally { d.destroy() }
    }

    fun paraTexto(origem: File): String {
        val d = abrir(origem)
        try {
            if (d.isReflowable) d.layout(420f, 680f, 11f)
            return buildString {
                for (i in 0 until d.countPages()) {
                    val p = d.loadPage(i)
                    try {
                        val st = p.toStructuredText()
                        try { append(st.asText()) } finally { st.destroy() }
                    } finally { p.destroy() }
                    append('\n')
                }
            }
        } finally { d.destroy() }
    }

    /** Miniatura da primeira página, com [largura] pixels. */
    fun miniatura(f: File, largura: Int): Bitmap? {
        val d = runCatching { Document.openDocument(f.absolutePath) }.getOrNull() ?: return null
        try {
            if (d.needsPassword()) return null
            if (d.isReflowable) d.layout(420f, 680f, 11f)
            if (d.countPages() < 1) return null
            val p = d.loadPage(0)
            try {
                val b = p.bounds
                return AndroidDrawDevice.drawPage(p, Matrix(largura / (b.x1 - b.x0)))
            } finally { p.destroy() }
        } finally { d.destroy() }
    }

    /** Miniaturas de todas as páginas, para organizar. */
    fun miniaturas(f: File, largura: Int, temp: File): List<Bitmap> {
        val d = abrirComoPdf(f, temp)
        try {
            return (0 until d.countPages()).map { i ->
                val p = d.loadPage(i)
                try {
                    val b = p.bounds
                    AndroidDrawDevice.drawPage(p, Matrix(largura / (b.x1 - b.x0)))
                } finally { p.destroy() }
            }
        } finally { d.destroy() }
    }
}
