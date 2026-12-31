// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.graphics.Bitmap
import android.util.LruCache
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.Outline
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.PDFWidget
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * O MuPDF não é seguro para várias threads ao mesmo tempo, então todo acesso passa por uma única thread.
 */
object Mu {
    val thread: CoroutineDispatcher =
        Executors.newSingleThreadExecutor { r -> Thread(r, "mupdf").apply { priority = Thread.NORM_PRIORITY } }
            .asCoroutineDispatcher()

    suspend fun <T> run(bloco: () -> T): T = withContext(thread) { bloco() }
}

data class TamanhoPagina(val x0: Float, val y0: Float, val largura: Float, val altura: Float)

data class ItemSumario(val titulo: String, val pagina: Int, val nivel: Int)

data class Acerto(val pagina: Int, val quads: List<Quad>)

/** Campo de formulário tocado na página. */
sealed interface Campo {
    data class Texto(val pagina: Int, val valor: String, val multilinha: Boolean, val x: Float, val y: Float) : Campo
    data class Escolha(val pagina: Int, val opcoes: List<String>, val valor: String, val x: Float, val y: Float) : Campo
    data object Alternado : Campo
}

/** Como o texto é marcado. */
enum class Traco(internal val tipo: Int) {
    FUNDO(PDFAnnotation.TYPE_HIGHLIGHT), EMBAIXO(PDFAnnotation.TYPE_UNDERLINE), NO_MEIO(PDFAnnotation.TYPE_STRIKE_OUT)
}

/**
 * Documento aberto pelo MuPDF. Todas as funções que tocam o MuPDF são `suspend` e rodam em [Mu.thread].
 */
class DocAberto private constructor(val arquivo: File, private val doc: Document) {
    val pdf: PDFDocument? = doc as? PDFDocument
    val ehPdf get() = pdf != null
    var paginas: List<TamanhoPagina> = emptyList(); private set

    private val cache = object : LruCache<String, Bitmap>(memoriaCache()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    companion object {
        private fun memoriaCache(): Int {
            val max = Runtime.getRuntime().maxMemory()
            return (max / 4).coerceAtMost(256L * 1024 * 1024).toInt()
        }

        /** Abre o arquivo. Devolve o documento, que pode pedir senha antes de [preparar]. */
        suspend fun abrir(arquivo: File): DocAberto = Mu.run {
            DocAberto(arquivo, Document.openDocument(arquivo.absolutePath))
        }
    }

    suspend fun precisaSenha() = Mu.run { doc.needsPassword() }
    suspend fun senha(s: String) = Mu.run { doc.authenticatePassword(s).also { if (it) senhaUsada = s } }
    private var senhaUsada = ""

    /** Diagrama livros (EPUB e afins) e lê o tamanho de cada página. */
    suspend fun preparar(larguraPt: Float = 420f, alturaPt: Float = 680f, fonte: Float = 11f) = Mu.run {
        if (doc.isReflowable) doc.layout(larguraPt, alturaPt, fonte)
        val n = doc.countPages()
        paginas = (0 until n).map { i ->
            val p = doc.loadPage(i)
            try {
                val b = p.bounds
                TamanhoPagina(b.x0, b.y0, (b.x1 - b.x0).coerceAtLeast(1f), (b.y1 - b.y0).coerceAtLeast(1f))
            } finally { p.destroy() }
        }
        cache.evictAll()
        n
    }


    fun emCache(pagina: Int, largura: Int, versao: Int): Bitmap? = cache.get("$pagina/$largura/$versao")

    /** Desenha a página com a largura pedida, em pixels. */
    suspend fun desenhar(pagina: Int, largura: Int, versao: Int): Bitmap {
        val k = "$pagina/$largura/$versao"
        cache.get(k)?.let { return it }
        return Mu.run {
            cache.get(k) ?: run {
                val p = doc.loadPage(pagina)
                try {
                    val b = p.bounds
                    val escala = largura / (b.x1 - b.x0)
                    val bmp = AndroidDrawDevice.drawPage(p, Matrix(escala))
                    cache.put(k, bmp)
                    bmp
                } finally { p.destroy() }
            }
        }
    }

    fun limparCache(pagina: Int? = null) {
        if (pagina == null) cache.evictAll()
        else cache.snapshot().keys.filter { it.startsWith("$pagina/") }.forEach { cache.remove(it) }
    }

    suspend fun sumario(): List<ItemSumario> = Mu.run {
        val saida = mutableListOf<ItemSumario>()
        fun andar(l: Array<Outline>?, nivel: Int) {
            l ?: return
            for (o in l) {
                val pag = runCatching { doc.pageNumberFromLocation(doc.resolveLink(o)) }.getOrDefault(-1)
                saida += ItemSumario(o.title ?: "", pag, nivel)
                andar(o.down, nivel + 1)
            }
        }
        runCatching { andar(doc.loadOutline(), 0) }
        saida
    }

    /** Procura em todas as páginas, sem diferenciar maiúsculas nem acentos. */
    suspend fun buscar(texto: String, progresso: (Int) -> Unit = {}): List<Acerto> = Mu.run {
        val r = mutableListOf<Acerto>()
        val estilo = 1 or 2 // ignora maiúsculas e acentos
        for (i in paginas.indices) {
            val p = doc.loadPage(i)
            try {
                val q = p.search(texto, estilo)
                q?.forEach { grupo -> if (grupo != null) r += Acerto(i, grupo.toList()) }
            } finally { p.destroy() }
            progresso(i)
        }
        r
    }

    suspend fun textoPagina(pagina: Int): String = Mu.run {
        val p = doc.loadPage(pagina)
        try {
            val st = p.toStructuredText()
            try { st.asText() } finally { st.destroy() }
        } finally { p.destroy() }
    }

    /** O texto da página letra por letra, para selecionar um trecho. */
    suspend fun letras(pagina: Int): TextoDaPagina = Mu.run { doc.letrasDa(pagina) }

    // ---------- Edição (só PDF) ----------

    private fun <T> naPaginaPdf(i: Int, bloco: (PDFPage) -> T): T {
        val p = doc.loadPage(i) as PDFPage
        try {
            val r = bloco(p)
            p.update()
            return r
        } finally { p.destroy() }
    }

    private fun operacao(nome: String, bloco: () -> Unit) {
        val d = pdf ?: return
        runCatching { d.enableJournal() }
        d.beginOperation(nome)
        try { bloco(); d.endOperation() } catch (e: Throwable) { d.abandonOperation(); throw e }
    }

    suspend fun marcar(pagina: Int, a: Point, b: Point, cor: FloatArray): Boolean = Mu.run {
        var ok = false
        operacao("Marcar") {
            val pg = doc.loadPage(pagina)
            val quads: Array<Quad> = try {
                val st = pg.toStructuredText()
                try { st.highlight(a, b) ?: emptyArray() } finally { st.destroy() }
            } finally { pg.destroy() }
            if (quads.isNotEmpty()) {
                naPaginaPdf(pagina) { p ->
                    val an = p.createAnnotation(PDFAnnotation.TYPE_HIGHLIGHT)
                    an.setColor(cor)
                    an.setQuadPoints(quads)
                    an.update()
                }
                ok = true
            }
        }
        ok
    }

    /** Marca os trechos de linha dados pelos quatro cantos, na ordem de [Letra.cantos]. A [nota] fica presa à marcação. */
    suspend fun marcarFaixas(pagina: Int, faixas: List<FloatArray>, cor: FloatArray, traco: Traco = Traco.FUNDO, nota: String? = null) = Mu.run {
        if (faixas.isNotEmpty()) operacao("Marcar") {
            naPaginaPdf(pagina) { p ->
                val an = p.createAnnotation(traco.tipo)
                an.setColor(cor)
                an.setQuadPoints(faixas.map { Quad(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7]) }.toTypedArray())
                if (nota != null) an.setContents(nota)
                an.update()
            }
        }
    }

    /** Põe uma imagem na página, com a transparência dela. [area] e a imagem estão como a pessoa vê a página. */
    suspend fun imagem(pagina: Int, bmp: Bitmap, area: Rect) = Mu.run {
        operacao("Assinar") {
            naPaginaPdf(pagina) { p ->
                // A imagem é desenhada na página ainda sem girar. Em página girada, entra virada ao contrário para ficar em pé.
                val giro = ((p.getObject().getInheritable("Rotate").asInteger() % 360) + 360) % 360
                val virada = if (giro == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height,
                    android.graphics.Matrix().apply { postRotate(-giro.toFloat()) }, true)
                val png = java.io.ByteArrayOutputStream().also { virada.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                val img = com.artifex.mupdf.fitz.Image(png)
                try {
                    val an = p.createAnnotation(PDFAnnotation.TYPE_STAMP)
                    an.setRect(area)
                    an.setStampImage(img)
                    an.update()
                } finally { img.destroy() }
            }
        }
    }

    /** Se a anotação [indice] é uma marcação de texto. */
    suspend fun ehMarcacao(pagina: Int, indice: Int): Boolean = Mu.run {
        if (!ehPdf || indice < 0) return@run false
        val p = doc.loadPage(pagina) as PDFPage
        try { val t = p.annotations?.getOrNull(indice)?.type; Traco.entries.any { it.tipo == t } } finally { p.destroy() }
    }

    suspend fun tinta(pagina: Int, tracos: List<List<Point>>, cor: FloatArray, espessura: Float, opacidade: Float = 1f) =
        Mu.run {
            operacao("Caneta") {
                naPaginaPdf(pagina) { p ->
                    val an = p.createAnnotation(PDFAnnotation.TYPE_INK)
                    an.setColor(cor)
                    an.setBorderWidth(espessura)
                    if (opacidade < 1f) an.setOpacity(opacidade)
                    an.setInkList(tracos.map { it.toTypedArray() }.toTypedArray())
                    an.update()
                }
            }
        }

    suspend fun texto(pagina: Int, x: Float, y: Float, conteudo: String, cor: FloatArray, tamanho: Float = 12f) = Mu.run {
        operacao("Texto") {
            naPaginaPdf(pagina) { p ->
                val linhas = conteudo.lines()
                val larg = (linhas.maxOf { it.length } * tamanho * 0.55f + 12f).coerceIn(40f, 400f)
                val alt = linhas.size * tamanho * 1.25f + 8f
                val an = p.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                an.setRect(Rect(x, y, x + larg, y + alt))
                an.setDefaultAppearance("Helv", tamanho, cor)
                an.setContents(conteudo)
                an.setBorderWidth(0f)
                an.update()
            }
        }
    }

    /** Cobre [area] de preto e apaga o que havia ali, inclusive as cópias escondidas do texto. */
    suspend fun tarjar(pagina: Int, area: Rect) = Mu.run {
        val feitas = tarjas.getOrPut(pagina) { mutableListOf() }
        operacao("Tarjar") { Tarja.aplicar(pdf!!, pagina, area, feitas) }
        feitas += area
        Unit
    }

    /** Tarjas feitas e não desfeitas. Desfazer ou refazer esvazia a lista, para nunca tarjar de novo o que a pessoa trouxe de volta. */
    private val tarjas = mutableMapOf<Int, MutableList<Rect>>()

    /** Anotação sob o ponto, se houver. Devolve o índice dela na página. */
    suspend fun anotacaoEm(pagina: Int, x: Float, y: Float): Int = Mu.run {
        if (!ehPdf) return@run -1
        val p = doc.loadPage(pagina) as PDFPage
        try {
            val l = p.annotations ?: return@run -1
            l.indexOfLast { it.bounds.contains(x, y) && it.type != PDFAnnotation.TYPE_WIDGET }
        } finally { p.destroy() }
    }

    suspend fun medir(pagina: Int, m: Medida) = Mu.run {
        operacao("Medir") { naPaginaPdf(pagina) { p -> Medidor.gravar(pdf!!, p, m) } }
    }

    /** As linhas retas do desenho da página. */
    suspend fun linhas(pagina: Int): List<FloatArray> = Mu.run {
        val p = doc.loadPage(pagina) as? PDFPage ?: return@run emptyList()
        try { Medidor.linhas(p) } finally { p.destroy() }
    }

    /** Nota solta na página, com o ícone de comentário no ponto dado. */
    suspend fun nota(pagina: Int, x: Float, y: Float, texto: String, cor: FloatArray) = Mu.run {
        operacao("Nota") {
            naPaginaPdf(pagina) { p ->
                val an = p.createAnnotation(PDFAnnotation.TYPE_TEXT)
                an.setRect(Rect(x, y, x + 20f, y + 20f))
                an.setColor(cor)
                an.setContents(texto)
                an.update()
            }
        }
    }

    /** O que está escrito na nota sob o ponto e o índice dela, ou nulo se ali não há nota. O texto posto na página não conta. */
    suspend fun notaEm(pagina: Int, x: Float, y: Float): Pair<Int, String>? = Mu.run {
        if (!ehPdf) return@run null
        val p = doc.loadPage(pagina) as PDFPage
        try {
            val l = p.annotations ?: return@run null
            val i = l.indexOfLast {
                it.type != PDFAnnotation.TYPE_WIDGET && it.type != PDFAnnotation.TYPE_FREE_TEXT && it.type != PDFAnnotation.TYPE_POPUP &&
                    it.bounds.contains(x, y) && !it.contents.isNullOrBlank() && it.getObject().get(Medidor.CHAVE).isNull
            }
            if (i < 0) null else i to l[i].contents
        } finally { p.destroy() }
    }

    /** Troca o texto de uma nota. Vazio, a marcação fica sem nota, e a nota solta sai da página. */
    suspend fun mudarNota(pagina: Int, indice: Int, texto: String) = Mu.run {
        operacao("Nota") {
            naPaginaPdf(pagina) { p ->
                val a = p.annotations?.getOrNull(indice) ?: return@naPaginaPdf
                if (texto.isBlank() && a.type == PDFAnnotation.TYPE_TEXT) p.deleteAnnotation(a) else { a.setContents(texto); a.update() }
            }
        }
    }

    suspend fun apagarAnotacao(pagina: Int, indice: Int) = Mu.run {
        operacao("Apagar") {
            naPaginaPdf(pagina) { p ->
                val l = p.annotations
                if (l != null && indice in l.indices) p.deleteAnnotation(l[indice])
            }
        }
    }

    suspend fun podeDesfazer() = Mu.run { runCatching { pdf?.canUndo() == true }.getOrDefault(false) }
    suspend fun podeRefazer() = Mu.run { runCatching { pdf?.canRedo() == true }.getOrDefault(false) }
    suspend fun desfazer() = Mu.run { tarjas.clear(); pdf?.let { if (it.canUndo()) it.undo() } ; cache.evictAll() }
    suspend fun refazer() = Mu.run { tarjas.clear(); pdf?.let { if (it.canRedo()) it.redo() } ; cache.evictAll() }
    suspend fun alterado() = Mu.run { runCatching { pdf?.hasUnsavedChanges() == true }.getOrDefault(false) }

    // ---------- Formulários ----------

    /** Toca num campo de formulário. Caixas e botões de opção mudam na hora. */
    suspend fun tocarCampo(pagina: Int, x: Float, y: Float): Campo? = Mu.run {
        if (!ehPdf) return@run null
        val p = doc.loadPage(pagina) as PDFPage
        try {
            val w: PDFWidget = p.widgets?.firstOrNull { it.bounds.contains(x, y) } ?: return@run null
            if (w.isReadOnly) return@run null
            when {
                w.isCheckbox || w.isRadioButton -> {
                    operacao("Formulário") { w.toggle(); w.update() }
                    p.update()
                    Campo.Alternado
                }
                w.isText -> Campo.Texto(pagina, w.value ?: "", w.isMultiline, x, y)
                w.isChoice -> Campo.Escolha(pagina, w.options?.toList() ?: emptyList(), w.value ?: "", x, y)
                else -> null
            }
        } finally { p.destroy() }
    }

    suspend fun preencherCampo(pagina: Int, x: Float, y: Float, valor: String, escolha: Boolean) = Mu.run {
        operacao("Formulário") {
            naPaginaPdf(pagina) { p ->
                val w = p.widgets?.firstOrNull { it.bounds.contains(x, y) } ?: return@naPaginaPdf
                if (escolha) w.setChoiceValue(valor) else w.setTextValue(valor)
                w.update()
            }
        }
    }

    // ---------- Salvar ----------

    /** Salva o PDF inteiro num arquivo novo. */
    suspend fun salvarEm(destino: File, semSenha: Boolean = false) = Mu.run {
        val d = pdf ?: error("Só PDFs podem ser salvos")
        if (!semSenha || d.trailer.get("Encrypt").isNull) { d.save(destino.absolutePath, "garbage=compact"); return@run }
        // Salvar sem senha tira a proteção do documento que está aberto, e ele voltaria sem ela para o arquivo da pessoa.
        // Por isso a senha sai de uma cópia, aberta à parte.
        val copia = File(destino.path + ".parte")
        try {
            d.save(copia.absolutePath, "garbage=compact")
            check(Ferramentas.tirarSenha(copia, senhaUsada, destino)) { "Não foi possível preparar o arquivo." }
        } finally { copia.delete() }
    }

    /** Converte qualquer documento aberto (EPUB, XPS, imagem...) num PDF. */
    suspend fun converterParaPdf(destino: File) = Mu.run { Ferramentas.paraPdf(doc, destino) }

    fun fechar() {
        cache.evictAll()
        kotlinx.coroutines.CoroutineScope(Mu.thread).launch { runCatching { doc.destroy() } }
    }

    /** Converte pontos da página em pixels de uma imagem com [largura] pixels, e vice-versa. */
    fun escala(pagina: Int, largura: Int): Float = largura / paginas[pagina].largura
}

/** O texto de uma página letra por letra. Deve ser chamado dentro de [Mu.run]. */
internal fun Document.letrasDa(pagina: Int): TextoDaPagina {
    val p = loadPage(pagina)
    return try {
        val st = p.toStructuredText()
        try {
            val letras = ArrayList<Letra>(); val linhas = ArrayList<LinhaTexto>()
            st.blocks.orEmpty().forEachIndexed { n, b ->
                b.lines?.forEach { l ->
                    val ini = letras.size
                    l.chars?.forEach { c -> val q = c.quad; letras += Letra(c.c, floatArrayOf(q.ul_x, q.ul_y, q.ur_x, q.ur_y, q.ll_x, q.ll_y, q.lr_x, q.lr_y)) }
                    if (letras.size > ini) linhas += LinhaTexto(ini, letras.size, l.dir?.x ?: 1f, l.dir?.y ?: 0f, n)
                }
            }
            TextoDaPagina(letras, linhas)
        } finally { st.destroy() }
    } finally { p.destroy() }
}
