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

    /**
     * Uma página do PDF que está sendo montado. [arquivo] é a posição na lista de origens, ou -1 para uma folha em branco, e
     * [giro] soma graus aos que a página já tem.
     */
    data class Folha(val arquivo: Int, val pagina: Int, val giro: Int = 0)

    /**
     * Monta um PDF com as [folhas] na ordem dada. A primeira origem é o documento de base: o sumário, os formulários e as
     * propriedades dela continuam. A mesma página pode aparecer mais de uma vez, e as cópias são independentes.
     */
    fun montar(origens: List<File>, folhas: List<Folha>, destino: File, temp: File) {
        val d = abrirComoPdf(origens[0], temp)
        // De onde saem as cópias: a base também, aberta outra vez
        val outras = HashMap<Int, Pair<PDFDocument, com.artifex.mupdf.fitz.PDFGraftMap>>()
        try {
            var n = d.countPages()
            val usadas = HashSet<Int>()
            val ordem = IntArray(folhas.size) { -1 }
            folhas.forEachIndexed { k, f ->
                if (f.arquivo < 0) return@forEachIndexed
                ordem[k] = if (f.arquivo == 0 && usadas.add(f.pagina)) f.pagina else {
                    val (src, mapa) = outras.getOrPut(f.arquivo) { abrirComoPdf(origens[f.arquivo], temp) to d.newPDFGraftMap() }
                    mapa.graftPage(-1, src, f.pagina)
                    copiarAnotacoes(d, d.findPage(n), src, src.findPage(f.pagina), mapa)
                    n++
                }
                if (f.giro % 360 != 0) d.findPage(ordem[k]).let { p ->
                    val g = p.getInheritable("Rotate")
                    p.put("Rotate", (((if (g.isNumber) g.asInteger() else 0) + f.giro) % 360 + 360) % 360)
                }
            }
            // A folha em branco fica do tamanho da vizinha, já girada
            folhas.forEachIndexed { k, f ->
                if (f.arquivo >= 0) return@forEachIndexed
                val perto = (k - 1 downTo 0).firstOrNull { folhas[it].arquivo >= 0 } ?: (k + 1..folhas.lastIndex).firstOrNull { folhas[it].arquivo >= 0 }
                val b = if (perto == null) Rect(0f, 0f, 595f, 842f) else d.loadPage(ordem[perto]).let { p -> try { p.bounds } finally { p.destroy() } }
                d.insertPage(-1, d.addPage(Rect(0f, 0f, b.x1 - b.x0, b.y1 - b.y0), 0, d.newDictionary(), ""))
                ordem[k] = n++
            }
            d.rearrangePages(ordem)
            // Com cópias, as fontes e as imagens repetidas voltam a ser uma só
            d.save(destino.absolutePath, if (outras.isEmpty()) SALVAR else "garbage=deduplicate,compress")
        } finally { outras.values.forEach { it.first.destroy() }; d.destroy() }
    }

    /** O MuPDF copia a página sem as anotações. Vão junto as que se mostram sozinhas, sem as ligações com a página de antes. */
    private fun copiarAnotacoes(d: PDFDocument, nova: com.artifex.mupdf.fitz.PDFObject, src: PDFDocument, velha: com.artifex.mupdf.fitz.PDFObject,
                                mapa: com.artifex.mupdf.fitz.PDFGraftMap) {
        val l = velha.get("Annots")
        if (!l.isArray || !nova.get("Annots").isNull) return
        val saida = d.newArray()
        for (i in 0 until l.size()) {
            val a = l.get(i)
            val tipo = a.get("Subtype").let { if (it.isName) it.asName() else "" }
            // Um link para outra página traria o documento inteiro atrás
            if (tipo == "Popup" || tipo == "Link" && a.get("A").get("URI").isNull) continue
            val c = src.newDictionary()
            for (k in a) if (k.asName() !in listOf("P", "Popup", "Parent", "IRT", "StructParent")) c.put(k, a.get(k))
            // Copiar um dicionário solto com listas dentro corrompe a memória no MuPDF 1.28.5; por referência, não
            saida.push(mapa.graftObject(src.addObject(c)))
        }
        if (saida.size() > 0) nova.put("Annots", saida)
    }

    /** Grava uma cópia com marca-d'água ou cabeçalho em todas as páginas. */
    fun escrever(origem: File, o: Escrita, destino: File, temp: File) {
        val d = abrirComoPdf(origem, temp)
        try { Escritor.escrever(d, o); d.save(destino.absolutePath, SALVAR) } finally { d.destroy() }
    }

    /** Como a [pagina] fica depois de [escrever], com [largura] pixels. */
    fun previa(origem: File, o: Escrita, pagina: Int, largura: Int, temp: File): Bitmap {
        val d = abrirComoPdf(origem, temp)
        try {
            Escritor.escrever(d, o, pagina)
            val p = d.loadPage(pagina)
            try { return p.bounds.let { b -> AndroidDrawDevice.drawPage(p, Matrix(largura / (b.x1 - b.x0))) } } finally { p.destroy() }
        } finally { d.destroy() }
    }

    /** Grava uma cópia sem os dados que não aparecem ao ler e diz o que saiu. */
    fun limpar(origem: File, o: Limpar, destino: File): Achados {
        val d = abrir(origem) as? PDFDocument ?: throw IllegalStateException("Escolha um PDF.")
        try { return Limpeza.limpar(d, o).also { d.save(destino.absolutePath, SALVAR) } } finally { d.destroy() }
    }

    /**
     * Compara a versão [antiga] com a [nova] e grava em [destino] a nova com cada mudança marcada, com o texto de antes numa
     * nota. [passo] recebe a página em andamento e o total.
     */
    fun comparar(antiga: File, nova: File, destino: File, temp: File, passo: (Int, Int) -> Unit = { _, _ -> }): Comparar.Resultado {
        val a = abrirComoPdf(antiga, temp)
        try {
            val b = abrirComoPdf(nova, temp)
            try {
                val na = a.countPages(); val nb = b.countPages(); val total = na + 2 * nb
                var n = 0
                fun ler(d: PDFDocument, paginas: Int) = VersaoLida(List(paginas) { passo(n++, total); d.letrasDa(it) }, List(paginas) { i ->
                    d.loadPage(i).let { p -> try { p.bounds.let { it.x1 - it.x0 to it.y1 - it.y0 } } finally { p.destroy() } }
                })
                val va = ler(a, na); val vb = ler(b, nb)
                val r = Comparar.texto(va, vb)
                val desenhos = r.pares.flatMap { (q, p) ->
                    passo(n++, total)
                    desenhosDiferentes(a, q, va, b, p, vb).map { Diferenca(Mudou.DESENHO, "", "", p, listOf(p to it)) }
                }
                val tudo = (r.mudancas + desenhos).sortedBy { it.pagina }
                marcarMudancas(b, tudo)
                b.save(destino.absolutePath, SALVAR)
                return Comparar.Resultado(tudo, r.pares, r.correram)
            } finally { b.destroy() }
        } finally { a.destroy() }
    }

    /** Os cantos do que mudou no desenho de uma página, fora do texto. */
    private fun desenhosDiferentes(a: PDFDocument, q: Int, va: VersaoLida, b: PDFDocument, p: Int, vb: VersaoLida): List<FloatArray> {
        val (w, h) = vb.tamanhos[p]
        val k = minOf(1400f / maxOf(w, h), 1f)
        fun pontos(d: PDFDocument, i: Int): Triple<IntArray, Int, Int> = d.loadPage(i).let { pg ->
            try {
                val x = AndroidDrawDevice.drawPage(pg, Matrix(k))
                Triple(IntArray(x.width * x.height).also { x.getPixels(it, 0, x.width, 0, 0, x.width, x.height) }, x.width, x.height).also { x.recycle() }
            } finally { pg.destroy() }
        }
        val (ia, wa, ha) = pontos(a, q); val (ib, wb, hb) = pontos(b, p)
        if (wa != wb || ha != hb) return emptyList()
        // O texto já foi comparado pelas palavras
        val b0 = b.loadPage(p).let { pg -> try { pg.bounds } finally { pg.destroy() } }
        val tapados = listOf(va.paginas[q], vb.paginas[p]).flatMap { t -> t.faixas(0, t.letras.size) }.map { f ->
            floatArrayOf((minOf(f[0], f[4]) - b0.x0) * k - 2, (minOf(f[1], f[3]) - b0.y0) * k - 2, (maxOf(f[2], f[6]) - b0.x0) * k + 2, (maxOf(f[5], f[7]) - b0.y0) * k + 2)
        }
        return Comparar.diferentes(ia, ib, wa, ha, tapados).map { c ->
            val x0 = c[0] / k + b0.x0; val y0 = c[1] / k + b0.y0; val x1 = c[2] / k + b0.x0; val y1 = c[3] / k + b0.y0
            floatArrayOf(x0, y0, x1, y0, x0, y1, x1, y1)
        }
    }

    private fun marcarMudancas(d: PDFDocument, l: List<Diferenca>) {
        for ((pagina, dela) in l.flatMap { m -> m.faixas.groupBy({ it.first }, { it.second }).map { Triple(it.key, m, it.value) } }.groupBy { it.first }) {
            val p = d.loadPage(pagina) as com.artifex.mupdf.fitz.PDFPage
            try {
                for ((_, m, faixas) in dela) {
                    val a = if (m.tipo == Mudou.DESENHO) p.createAnnotation(com.artifex.mupdf.fitz.PDFAnnotation.TYPE_SQUARE).apply {
                        val f = faixas[0]; setRect(Rect(f[0], f[1], f[6], f[7])); setBorderWidth(1.5f); setColor(floatArrayOf(0.12f, 0.31f, 0.85f))
                    } else p.createAnnotation(com.artifex.mupdf.fitz.PDFAnnotation.TYPE_HIGHLIGHT).apply {
                        // O que foi removido não tem largura: a marca fica no vão onde ele estava
                        setQuadPoints(faixas.map { f -> val g = if (m.tipo == Mudou.REMOVIDO) 2f else 0f
                            com.artifex.mupdf.fitz.Quad(f[0] - g, f[1], f[2] + g, f[3], f[4] - g, f[5], f[6] + g, f[7]) }.toTypedArray())
                        setColor(when (m.tipo) { Mudou.ACRESCENTADO -> floatArrayOf(0.44f, 0.83f, 0.56f); Mudou.REMOVIDO -> floatArrayOf(0.95f, 0.35f, 0.35f); else -> floatArrayOf(1f, 0.84f, 0.29f) })
                    }
                    a.setContents(if (m.antes.isEmpty()) m.tipo.nome else "${m.tipo.nome}. Antes: ${m.antes}")
                    a.update()
                }
                p.update()
            } finally { p.destroy() }
        }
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
