// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

/** Família dos formatos de saída, que dá a cor da bolinha na tela. */
enum class Grupo { DOCUMENTO, TABELA, APRESENTACAO, IMAGEM, DESENHO, LEGENDA }

/** Um formato de saída do conversor. [cor] pinta o cartaz do resultado; o texto por cima é sempre branco. */
class Fmt(val id: String, val nome: String, val grupo: Grupo, val mime: String, val cor: Long) {
    val sigla get() = id.uppercase()
}

/** O que dá para fazer com cada tipo de arquivo de entrada. */
enum class Origem {
    PDF, LIVRO, EPUB, IMAGEM, IMAGEM_MU, TEXTO, MARKDOWN, HTML, TABELA, JSON, DOCX, OFFICE_TEXTO, PLANILHA, APRESENTACAO, DESENHO, DWG, LEGENDA
}

/** Catálogo de formatos e as conversões que o app sabe fazer. */
object Formatos {
    val todos = listOf(
        Fmt("pdf", "PDF", Grupo.DOCUMENTO, "application/pdf", 0xFFC0392B),
        Fmt("docx", "Word", Grupo.DOCUMENTO, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", 0xFF2459B3),
        Fmt("odt", "LibreOffice", Grupo.DOCUMENTO, "application/vnd.oasis.opendocument.text", 0xFF1F6F8B),
        Fmt("rtf", "Rich Text", Grupo.DOCUMENTO, "application/rtf", 0xFF5B5F97),
        Fmt("md", "Markdown", Grupo.DOCUMENTO, "text/markdown", 0xFF3B4252),
        Fmt("html", "Página web", Grupo.DOCUMENTO, "text/html", 0xFFB4490F),
        Fmt("epub", "Livro digital", Grupo.DOCUMENTO, "application/epub+zip", 0xFF6B3FA0),
        Fmt("txt", "Texto puro", Grupo.DOCUMENTO, "text/plain", 0xFF55606E),
        Fmt("xlsx", "Excel", Grupo.TABELA, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", 0xFF1B7346),
        Fmt("ods", "LibreOffice Calc", Grupo.TABELA, "application/vnd.oasis.opendocument.spreadsheet", 0xFF2F7D32),
        Fmt("csv", "CSV", Grupo.TABELA, "text/csv", 0xFF00796B),
        Fmt("json", "JSON", Grupo.TABELA, "application/json", 0xFF7A5C00),
        Fmt("pptx", "PowerPoint", Grupo.APRESENTACAO, "application/vnd.openxmlformats-officedocument.presentationml.presentation", 0xFFB8401F),
        Fmt("odp", "LibreOffice Impress", Grupo.APRESENTACAO, "application/vnd.oasis.opendocument.presentation", 0xFF9C4A1A),
        Fmt("jpg", "JPEG", Grupo.IMAGEM, "image/jpeg", 0xFFA83268),
        Fmt("png", "PNG", Grupo.IMAGEM, "image/png", 0xFF1D6FA5),
        Fmt("webp", "WebP", Grupo.IMAGEM, "image/webp", 0xFF2A7F62),
        Fmt("svg", "SVG", Grupo.IMAGEM, "image/svg+xml", 0xFF9A5B00),
        Fmt("dxf", "AutoCAD DXF", Grupo.DESENHO, "image/vnd.dxf", 0xFF455A64),
        Fmt("odg", "LibreOffice Draw", Grupo.DESENHO, "application/vnd.oasis.opendocument.graphics", 0xFF8A6D00),
        Fmt("srt", "SubRip", Grupo.LEGENDA, "application/x-subrip", 0xFF4A5568),
        Fmt("vtt", "WebVTT", Grupo.LEGENDA, "text/vtt", 0xFF2C5282),
    )
    private val porId = todos.associateBy { it.id }
    fun de(id: String): Fmt = porId.getValue(id)

    private val origens: Map<String, Origem> = buildMap {
        fun p(o: Origem, s: String) = s.split(' ').forEach { put(it, o) }
        p(Origem.PDF, "pdf xps oxps")
        p(Origem.EPUB, "epub")
        p(Origem.LIVRO, "mobi fb2 cbz cbt")
        p(Origem.IMAGEM, "jpg jpeg png webp gif bmp heic heif avif")
        p(Origem.IMAGEM_MU, "tif tiff svg")
        p(Origem.TEXTO, "txt log")
        p(Origem.MARKDOWN, "md markdown")
        p(Origem.HTML, "html htm xhtml")
        p(Origem.TABELA, "csv tsv")
        p(Origem.JSON, "json")
        p(Origem.DOCX, "docx")
        p(Origem.OFFICE_TEXTO, "doc docm dot dotx odt fodt ott rtf wpd wps pages abw hwp lwp")
        p(Origem.PLANILHA, "xls xlsx xlsm xlsb xlt xltx ods fods ots numbers")
        p(Origem.APRESENTACAO, "ppt pptx pptm pps ppsx pot potx odp fodp otp key")
        p(Origem.DESENHO, "dxf odg fodg vsd vsdx pub cdr")
        p(Origem.DWG, "dwg")
        p(Origem.LEGENDA, "srt vtt")
    }

    fun extensao(nome: String) = nome.substringAfterLast('.', "").lowercase()
    /** Extensão sem as variações de escrita: .jpeg vira jpg e .htm vira html. */
    fun sigla(nome: String) = when (val e = extensao(nome)) { "jpeg" -> "jpg"; "htm", "xhtml" -> "html"; "markdown" -> "md"; "tiff" -> "tif"; else -> e }
    fun origem(nome: String): Origem? = origens[extensao(nome)]

    // Do mais para o menos usado
    private val alvosDe: Map<Origem, String> = mapOf(
        Origem.PDF to "docx jpg txt xlsx png md html epub odt rtf csv webp svg pdf",
        Origem.EPUB to "pdf docx txt html md odt rtf jpg png",
        Origem.LIVRO to "pdf jpg png txt docx epub html md",
        Origem.IMAGEM to "pdf jpg png webp docx txt md xlsx",
        Origem.IMAGEM_MU to "pdf png jpg webp docx txt md xlsx",
        Origem.TEXTO to "pdf docx md html epub odt rtf",
        Origem.MARKDOWN to "pdf docx html epub odt rtf txt",
        Origem.HTML to "pdf docx md epub txt odt rtf",
        Origem.TABELA to "xlsx pdf json html docx ods md csv",
        Origem.JSON to "xlsx csv pdf html docx ods md",
        Origem.DOCX to "pdf odt md html epub txt rtf jpg png xlsx",
        Origem.OFFICE_TEXTO to "pdf docx odt md html epub txt rtf jpg png xlsx",
        Origem.PLANILHA to "pdf xlsx csv json ods html docx md jpg png",
        Origem.APRESENTACAO to "pdf pptx jpg odp png",
        Origem.DESENHO to "pdf png svg jpg odg",
        Origem.DWG to "pdf dxf png svg jpg odg",
        Origem.LEGENDA to "srt vtt txt pdf docx",
    )

    /** Formatos para onde [nome] pode ir, do mais para o menos usado, sem o próprio formato. */
    fun alvos(nome: String): List<Fmt> {
        val o = origem(nome) ?: return emptyList()
        val propria = sigla(nome)
        return alvosDe.getValue(o).split(' ').filter { it != propria }.map(::de)
    }

    /** Formatos que servem para todos os arquivos escolhidos. */
    fun alvosComuns(nomes: List<String>): List<Fmt> {
        if (nomes.isEmpty()) return emptyList()
        val listas = nomes.map { n -> alvos(n).map { it.id } }
        return listas.first().filter { id -> listas.all { id in it } }.map(::de)
    }

    /** O alvo gera páginas como imagem, então a resolução importa. */
    fun usaDpi(origem: Origem?, alvo: String) = alvo in setOf("jpg", "png", "webp") && origem != Origem.IMAGEM
    /** O alvo precisa do texto do arquivo, então páginas digitalizadas e fotos passam pelo reconhecimento. */
    fun usaOcr(origem: Origem?, alvo: String) = origem in setOf(Origem.PDF, Origem.LIVRO, Origem.IMAGEM, Origem.IMAGEM_MU) &&
        alvo in setOf("docx", "odt", "rtf", "txt", "md", "html", "epub", "xlsx", "csv", "json")
    fun usaQualidade(alvo: String) = alvo == "jpg" || alvo == "webp"
}
