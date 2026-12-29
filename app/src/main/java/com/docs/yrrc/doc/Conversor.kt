// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.docs.yrrc.conv.Bloco
import com.docs.yrrc.conv.Dados
import com.docs.yrrc.conv.Doc
import com.docs.yrrc.conv.Figura
import com.docs.yrrc.conv.Folha
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.conv.GravarDocx
import com.docs.yrrc.conv.GravarEpub
import com.docs.yrrc.conv.GravarHtml
import com.docs.yrrc.conv.GravarTexto
import com.docs.yrrc.conv.Legendas
import com.docs.yrrc.conv.LerDocx
import com.docs.yrrc.conv.LerEpub
import com.docs.yrrc.conv.LerHtml
import com.docs.yrrc.conv.LerMarkdown
import com.docs.yrrc.conv.LerTexto
import com.docs.yrrc.conv.Origem
import com.docs.yrrc.conv.PaginasParaDoc
import com.docs.yrrc.conv.Paragrafo
import com.docs.yrrc.conv.Tabela
import com.docs.yrrc.conv.Trecho
import com.docs.yrrc.conv.decodificarTexto
import com.docs.yrrc.data.Arquivos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/** Escolhas da pessoa para a conversão. */
data class OpcoesConv(val dpi: Int = 150, val qualidade: Int = 90, val separador: Char = ';', val ocr: Boolean = true)

/**
 * Converte um arquivo para outro formato, escolhendo o motor e, quando preciso, passando por um
 * formato no meio do caminho. Tudo roda no aparelho.
 */
class Conversor(private val ctx: Context, private val op: OpcoesConv = OpcoesConv()) {

    /** Converte [entrada] para o formato [alvo] dentro de [pasta]. Pode gerar vários arquivos (um por página ou planilha). */
    suspend fun converter(entrada: File, alvo: String, pasta: File, aoAndar: (String) -> Unit = {}): List<File> {
        pasta.mkdirs()
        val o = Formatos.origem(entrada.name) ?: throw IllegalStateException("Este tipo de arquivo ainda não pode ser convertido.")
        val temp = File(pasta, ".temp").apply { mkdirs() }
        try {
            val r = fazer(entrada, o, alvo, pasta, temp, aoAndar)
            coroutineContext.ensureActive()
            if (r.isEmpty() || r.any { !it.exists() || it.length() == 0L }) throw IllegalStateException("A conversão não gerou nenhum arquivo.")
            return r
        } finally { temp.deleteRecursively() }
    }

    private suspend fun fazer(e: File, o: Origem, alvo: String, pasta: File, temp: File, andar: (String) -> Unit): List<File> {
        val nome = Arquivos.semExtensao(e.name)
        val saida = File(pasta, "$nome.$alvo")
        when (alvo) {
            "jpg", "png", "webp" -> return if (o == Origem.IMAGEM) listOf(io { imagem(e, saida, alvo) }) else paginasImagem(paraPaginado(e, o, temp, andar), nome, alvo, pasta, andar)
            "svg" -> {
                val f = paraPaginado(e, o, temp, andar)
                return comMu(andar) { p -> Extrair.paraSvg(f, pasta, nome, p) }
            }
            "pdf" -> {
                val f = paraPaginado(e, o, temp, andar)
                if (Formatos.extensao(f.name) == "pdf") { if (f != saida) io { f.copyTo(saida, overwrite = true) } }
                else comMu(andar) { p ->
                    val d = abrir(f)
                    try { Ferramentas.paraPdf(d, saida, p) } finally { d.destroy() }
                }
                return listOf(saida)
            }
            "dxf" -> { Dwg.paraDxf(e, saida); return listOf(saida) }
            "srt", "vtt" -> return listOf(io { val t = texto(e); saida.also { it.writeText(if (alvo == "srt") Legendas.paraSrt(t) else Legendas.paraVtt(t)) } })
            "xlsx", "csv", "json" -> if (o != Origem.PLANILHA) return tabelas(e, o, alvo, nome, saida, pasta, temp, andar)
            else if (alvo != "xlsx") return daPlanilha(e, alvo, nome, saida, pasta, temp, andar)
            "ods" -> if (o != Origem.PLANILHA) {
                val x = tabelas(e, o, "xlsx", nome, File(temp, "$nome.xlsx"), temp, temp, andar).first()
                return listOf(office(x, saida, andar))
            }
        }
        // Dentro da família do Office o LibreOffice converte direto e guarda mais do original
        val nativo = when (o) {
            Origem.DOCX, Origem.OFFICE_TEXTO -> alvo in setOf("odt", "rtf", "docx")
            Origem.PLANILHA -> alvo in setOf("xlsx", "ods")
            Origem.APRESENTACAO -> alvo in setOf("pptx", "odp")
            Origem.DESENHO, Origem.DWG -> alvo == "odg"
            else -> false
        }
        if (nativo) return listOf(office(if (o == Origem.DWG) dxfDe(e, temp) else e, saida, andar))
        // Os outros passam por um documento com parágrafos, títulos, listas, tabelas e figuras
        val d = lerDoc(e, o, temp, comFiguras = alvo != "txt" && alvo != "md", andar)
        if (d.blocos.none { it !is Figura || alvo !in setOf("txt", "md") }) throw IllegalStateException(SEM_TEXTO)
        andar("Gravando")
        when (alvo) {
            "docx" -> io { GravarDocx.gravar(d, saida) }
            "html" -> io { GravarHtml.gravar(d, saida) }
            "epub" -> io { GravarEpub.gravar(if (d.titulo.isEmpty()) Doc(d.blocos, nome) else d, saida) }
            "md" -> io { saida.writeText(GravarTexto.markdown(d)) }
            "txt" -> io { saida.writeText(GravarTexto.puro(d)) }
            "odt", "rtf" -> { val x = File(temp, "$nome.docx"); io { GravarDocx.gravar(d, x) }; office(x, saida, andar) }
            else -> throw IllegalStateException("Esta conversão não existe.")
        }
        return listOf(saida)
    }

    /** PDF igual ao original, ou feito da foto, com o texto reconhecido por cima, invisível. */
    suspend fun pdfComTexto(entrada: File, saida: File, andar: (Int, Int) -> Unit): Reconhecer.Feito {
        val o = Formatos.origem(entrada.name)
        val temp = File(ctx.cacheDir, "ocr_${System.nanoTime()}").apply { mkdirs() }
        try {
            val f = if (o == Origem.PDF && Formatos.extensao(entrada.name) == "pdf") entrada
            else if (o != null && (o == Origem.IMAGEM || o == Origem.IMAGEM_MU || o == Origem.PDF)) converter(entrada, "pdf", temp).first()
            else throw IllegalStateException("Escolha um PDF ou uma imagem.")
            val d = Mu.run { abrir(f) } as? com.artifex.mupdf.fitz.PDFDocument ?: throw IllegalStateException("Este PDF está danificado.")
            try {
                val r = Reconhecer.pesquisavel(ctx, d, andar)
                if (r.lidas.isNotEmpty()) Mu.run { runCatching { d.subsetFonts() }; d.save(saida.absolutePath, "garbage=compact,compress") }
                return r
            } finally { withContext(kotlinx.coroutines.NonCancellable) { Mu.run { d.destroy() } } }
        } finally { temp.deleteRecursively() }
    }

    // ---------- Leitura ----------

    private suspend fun lerDoc(e: File, o: Origem, temp: File, comFiguras: Boolean, andar: (String) -> Unit): Doc = when (o) {
        Origem.DOCX -> io { LerDocx.ler(e) }
        Origem.OFFICE_TEXTO -> { val x = office(e, File(temp, "lido.docx"), andar); io { LerDocx.ler(x) } }
        Origem.MARKDOWN -> io { LerMarkdown.ler(texto(e)) }
        Origem.HTML -> io { LerHtml.ler(texto(e)) }
        Origem.TEXTO -> io { LerTexto.ler(texto(e)) }
        Origem.LEGENDA -> io { LerTexto.ler(Legendas.paraTexto(texto(e)).replace("\n", "\n\n")) }
        Origem.EPUB -> io { LerEpub.ler(e) }
        Origem.TABELA -> io { Dados.paraDoc(Dados.lerCsv(texto(e)), "") }
        Origem.JSON -> io { Dados.paraDoc(Dados.lerJson(texto(e)), "") }
        Origem.PLANILHA -> {
            val fs = folhas(e, temp, andar)
            Doc(fs.flatMap { f ->
                val t = if (fs.size > 1) listOf<Bloco>(Paragrafo(listOf(Trecho(f.nome)), nivel = 2)) else emptyList()
                t + Dados.paraDoc(f.linhas, "").blocos
            })
        }
        Origem.IMAGEM -> {
            if (op.ocr) andar("Reconhecendo o texto")
            val lida = if (op.ocr) Reconhecer.foto(ctx, e) else null
            if (lida != null) withContext(Dispatchers.Default) { PaginasParaDoc.montar(listOf(lida)) } else io {
                val j = File(temp, "img.jpg"); imagem(e, j, "jpg")
                Doc(listOfNotNull(com.docs.yrrc.conv.figuraDe(j.readBytes(), 482f)))
            }
        }
        Origem.PDF, Origem.LIVRO, Origem.IMAGEM_MU -> {
            val lidas = comMu(andar) { p -> Extrair.paginas(e, comFiguras, p) }
            val ps = if (op.ocr) Reconhecer.completar(ctx, e, lidas, andar) else lidas
            withContext(Dispatchers.Default) {
                val d = PaginasParaDoc.montar(ps)
                if (d.blocos.isNotEmpty()) d else throw IllegalStateException(SEM_TEXTO)
            }
        }
        Origem.APRESENTACAO, Origem.DESENHO, Origem.DWG -> throw IllegalStateException("Esta conversão não existe.")
    }

    /** Arquivo com páginas prontas para desenhar: o próprio, se o MuPDF abre, ou um PDF feito dele. */
    private suspend fun paraPaginado(e: File, o: Origem, temp: File, andar: (String) -> Unit): File = when (o) {
        Origem.PDF, Origem.LIVRO, Origem.EPUB, Origem.IMAGEM_MU -> e
        Origem.IMAGEM -> {
            val j = File(temp, "img.jpg"); io { imagem(e, j, "jpg", ladoMax = 4000) }
            File(temp, "img.pdf").also { p -> Mu.run { Ferramentas.imagensParaPdf(listOf(j), p, a4 = false) } }
        }
        Origem.DWG -> office(dxfDe(e, temp), File(temp, "paginas.pdf"), andar)
        Origem.DOCX, Origem.OFFICE_TEXTO, Origem.PLANILHA, Origem.APRESENTACAO, Origem.DESENHO -> office(e, File(temp, "paginas.pdf"), andar)
        Origem.TEXTO, Origem.MARKDOWN, Origem.HTML, Origem.TABELA, Origem.JSON, Origem.LEGENDA -> {
            val d = lerDoc(e, o, temp, true, andar)
            // Tabela larga cabe melhor na folha deitada
            val deitada = d.blocos.any { it is Tabela && it.colunas > 6 }
            val x = File(temp, "paginas.docx")
            io { GravarDocx.gravar(if (deitada) Doc(d.blocos, d.titulo, 842f, 595f) else d, x) }
            office(x, File(temp, "paginas.pdf"), andar)
        }
    }

    private suspend fun tabelas(e: File, o: Origem, alvo: String, nome: String, saida: File, pasta: File, temp: File, andar: (String) -> Unit): List<File> {
        val fs = when (o) {
            Origem.TABELA -> listOf(Folha(nome, io { Dados.lerCsv(texto(e)) }))
            Origem.JSON -> listOf(Folha(nome, io { Dados.lerJson(texto(e)) }))
            else -> Dados.tabelasDe(lerDoc(e, o, temp, false, andar)).ifEmpty { throw IllegalStateException("Não encontrei nenhuma tabela neste arquivo.") }
        }
        if (fs.all { it.linhas.isEmpty() }) throw IllegalStateException("O arquivo está vazio.")
        return gravarFolhas(fs, alvo, nome, saida, pasta)
    }

    private suspend fun gravarFolhas(fs: List<Folha>, alvo: String, nome: String, saida: File, pasta: File): List<File> = io {
        if (alvo == "xlsx") { Dados.gravarXlsx(fs, saida); return@io listOf(saida) }
        val usados = mutableSetOf<String>()
        fs.map { f ->
            var s = if (fs.size == 1) saida else File(pasta, "$nome - ${f.nome.replace(Regex("[\\\\/:*?\"<>|]"), "_")}.$alvo")
            var k = 2
            while (!usados.add(s.name.lowercase())) s = File(pasta, "$nome - ${f.nome} (${k++}).$alvo")
            // A marca no começo faz o Excel reconhecer os acentos
            s.writeText(if (alvo == "csv") "\uFEFF" + Dados.gravarCsv(f.linhas, op.separador) else Dados.gravarJson(f.linhas))
            s
        }
    }

    private suspend fun daPlanilha(e: File, alvo: String, nome: String, saida: File, pasta: File, temp: File, andar: (String) -> Unit) =
        gravarFolhas(folhas(e, temp, andar), alvo, nome, saida, pasta)

    /** Todas as planilhas do arquivo, com os valores como aparecem na tela. */
    private suspend fun folhas(e: File, temp: File, andar: (String) -> Unit): List<Folha> {
        andar("Lendo a planilha")
        val dir = File(temp, "folhas").apply { deleteRecursively(); mkdirs() }
        val r = LibreOffice.planilhaParaCsv(ctx, e, dir).map { (n, f) -> Folha(n, io { Dados.lerCsv(f.readText().removePrefix("\uFEFF"), ',') }) }
            .filter { f -> f.linhas.any { l -> l.any { it.isNotBlank() } } }
        return r.ifEmpty { throw IllegalStateException("A planilha está vazia.") }
    }

    // ---------- Motores ----------

    private suspend fun office(e: File, saida: File, andar: (String) -> Unit): File {
        andar("Convertendo com o LibreOffice")
        LibreOffice.converter(ctx, e, saida)
        return saida
    }

    private suspend fun dxfDe(e: File, temp: File): File = File(temp, Arquivos.semExtensao(e.name) + ".dxf").also { Dwg.paraDxf(e, it) }

    private fun abrir(f: File): Document {
        val d = Document.openDocument(f.absolutePath)
        if (d.needsPassword()) { d.destroy(); throw IllegalStateException("Este arquivo tem senha. Tire a senha em Ferramentas e tente de novo.") }
        if (d.isReflowable) d.layout(420f, 680f, 11f)
        return d
    }

    /** Roda na thread do MuPDF e para entre uma página e outra se a pessoa cancelar. */
    private suspend fun <T> comMu(andar: (String) -> Unit, bloco: (progresso: (Int, Int) -> Unit) -> T): T {
        val c = coroutineContext
        return Mu.run { bloco { i, n -> c.ensureActive(); andar("Página ${i + 1} de $n") } }
    }

    private suspend fun paginasImagem(f: File, nome: String, alvo: String, pasta: File, andar: (String) -> Unit): List<File> = comMu(andar) { p ->
        val d = abrir(f)
        try {
            val n = d.countPages()
            val dig = n.toString().length
            (0 until n).map { i ->
                p(i, n)
                val pg = d.loadPage(i)
                try {
                    val b = pg.bounds
                    // Folhas enormes (pranchas A0) não podem estourar a memória
                    val k = minOf(op.dpi / 72f, 9000f / maxOf(b.x1 - b.x0, b.y1 - b.y0))
                    val bmp = AndroidDrawDevice.drawPage(pg, Matrix(k))
                    val s = File(pasta, if (n == 1) "$nome.$alvo" else "$nome - ${(i + 1).toString().padStart(dig, '0')}.$alvo")
                    gravarBitmap(bmp, s, alvo)
                    bmp.recycle()
                    s
                } finally { pg.destroy() }
            }
        } finally { d.destroy() }
    }

    private fun imagem(e: File, saida: File, alvo: String, ladoMax: Int = 12000): File {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(e)) { dec, info, _ ->
            val m = maxOf(info.size.width, info.size.height)
            if (m > ladoMax) { val k = ladoMax.toFloat() / m; dec.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)) }
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try { gravarBitmap(bmp, saida, alvo) } finally { bmp.recycle() }
        return saida
    }

    private fun gravarBitmap(bmp: Bitmap, saida: File, alvo: String) {
        // JPEG não tem transparência: sem um fundo branco, ela viraria preto
        val b = if (alvo == "jpg" && bmp.hasAlpha()) Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            .also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(bmp, 0f, 0f, null) } } else bmp
        val ok = saida.outputStream().use {
            when (alvo) {
                "jpg" -> b.compress(Bitmap.CompressFormat.JPEG, op.qualidade, it)
                "webp" -> b.compress(Bitmap.CompressFormat.WEBP_LOSSY, op.qualidade, it)
                else -> b.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        if (b !== bmp) b.recycle()
        if (!ok) throw IllegalStateException("Não foi possível gravar a imagem.")
    }

    private fun texto(f: File) = decodificarTexto(f.readBytes())
    private suspend fun <T> io(b: () -> T): T = withContext(Dispatchers.IO) { b() }

    companion object {
        private const val SEM_TEXTO = "Não encontrei texto neste arquivo."

        /** Mensagem para a pessoa quando a conversão falha. */
        fun mensagem(t: Throwable): String = when (t) {
            is OutOfMemoryError -> "O arquivo é grande demais para a memória do aparelho."
            is IllegalStateException, is IllegalArgumentException -> t.message ?: "Não foi possível converter."
            is ImageDecoder.DecodeException -> "Esta imagem está danificada ou o aparelho não lê este formato."
            is java.util.zip.ZipException -> "O arquivo está danificado."
            else -> "Não foi possível converter este arquivo."
        }
    }
}
