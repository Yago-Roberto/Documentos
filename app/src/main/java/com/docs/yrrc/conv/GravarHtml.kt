// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipOutputStream

object GravarHtml {
    private val css = "body{font:17px/1.6 system-ui,-apple-system,Roboto,sans-serif;max-width:44rem;margin:0 auto;padding:2rem 1.25rem;color:#1a1c20;background:#fff}" +
        "h1,h2,h3,h4,h5,h6{line-height:1.25;margin:1.8em 0 .5em}h1{font-size:2rem;margin-top:0}img{max-width:100%;height:auto}" +
        ".t{overflow-x:auto}table{border-collapse:collapse;margin:1em 0}td,th{border:1px solid #c9cdd4;padding:.4em .7em;text-align:left;vertical-align:top}th{background:#eef0f4}" +
        "pre{background:#f3f4f6;padding:1em;border-radius:8px;overflow:auto}code{font:0.9em ui-monospace,monospace}blockquote{border-left:4px solid #c9cdd4;margin:1em 0;padding-left:1em;color:#555b66}"

    fun gravar(d: Doc, destino: File) = destino.writeText(
        "<!DOCTYPE html>\n<html lang=\"pt-BR\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n<title>${xml(d.titulo.ifEmpty { "Documento" })}</title>\n<style>$css</style>\n</head>\n<body>\n" +
            corpo(d.blocos) { "data:image/${if (it.ext == "jpg") "jpeg" else it.ext};base64," + Base64.getEncoder().encodeToString(it.bytes) } + "</body>\n</html>\n")

    /** Só o miolo, em XHTML válido, para servir também ao EPUB. */
    fun corpo(blocos: List<Bloco>, src: (Figura) -> String): String = buildString {
        val abertas = ArrayDeque<String>()
        fun listasAte(n: Int) { while (abertas.size > n) append("</li></${abertas.removeLast()}>\n") }
        for (b in blocos) {
            if (b !is Paragrafo || b.lista == null) listasAte(0)
            when (b) {
                is Paragrafo -> {
                    val est = when (b.alinhar) { Alinhar.CENTRO -> " style=\"text-align:center\""; Alinhar.DIREITA -> " style=\"text-align:right\""; else -> "" }
                    val t = b.trechos.joinToString("") { trecho(it, b.codigo) }
                    if (b.lista != null) {
                        val tag = if (b.lista == Lista.NUMERO) "ol" else "ul"
                        listasAte(b.recuo + 1)
                        if (abertas.size == b.recuo + 1 && (abertas.last() != tag || (b.iniciaLista && b.recuo == 0))) listasAte(b.recuo)
                        if (abertas.size == b.recuo + 1) append("</li>\n<li>")
                        else while (abertas.size < b.recuo + 1) { append("<$tag>\n<li>"); abertas.addLast(tag) }
                        append(t)
                    } else append(when {
                        b.nivel > 0 -> "<h${b.nivel}$est>$t</h${b.nivel}>\n"
                        b.codigo -> "<pre><code>$t</code></pre>\n"
                        b.citacao -> "<blockquote><p>$t</p></blockquote>\n"
                        else -> "<p$est>$t</p>\n"
                    })
                }
                is Tabela -> {
                    append("<div class=\"t\"><table>\n")
                    b.linhas.forEachIndexed { i, l ->
                        val c = if (b.cabecalho && i == 0) "th" else "td"
                        append("<tr>"); l.forEach { append("<$c>${it.joinToString("") { t -> trecho(t, false) }}</$c>") }; append("</tr>\n")
                    }
                    append("</table></div>\n")
                }
                is Figura -> append("<p><img src=\"${src(b)}\" alt=\"\" width=\"${(b.largura / 0.75f).toInt()}\"/></p>\n")
                QuebraPagina -> {}
                Regua -> append("<hr/>\n")
            }
        }
        listasAte(0)
    }

    private fun trecho(t: Trecho, emCodigo: Boolean): String {
        var s = xml(t.texto)
        if (!emCodigo) s = s.replace("\n", "<br/>")
        if (t.codigo && !emCodigo) s = "<code>$s</code>"
        if (t.cor != null && t.link == null) s = "<span style=\"color:#%06x\">$s</span>".format(t.cor and 0xFFFFFF)
        if (t.negrito) s = "<strong>$s</strong>"
        if (t.italico) s = "<em>$s</em>"
        if (t.sublinhado) s = "<u>$s</u>"
        if (t.riscado) s = "<del>$s</del>"
        if (t.link != null) s = "<a href=\"${xml(t.link)}\">$s</a>"
        return s
    }
}

object GravarTexto {
    fun markdown(d: Doc): String {
        val sb = StringBuilder()
        var antes: Bloco? = null
        val nums = IntArray(8)
        for (b in d.blocos) {
            if (b == QuebraPagina) continue
            val seguida = b is Paragrafo && b.lista != null && (antes as? Paragrafo)?.lista != null && !b.iniciaLista
            if (sb.isNotEmpty() && !seguida) sb.append('\n')
            when (b) {
                is Paragrafo -> when {
                    b.codigo -> sb.append("```\n${b.texto}\n```\n")
                    b.lista != null -> {
                        if (b.iniciaLista || !seguida) nums.fill(0)
                        for (k in b.recuo + 1..7) nums[k] = 0
                        val m = if (b.lista == Lista.NUMERO) "${++nums[b.recuo]}. " else "- "
                        sb.append("   ".repeat(b.recuo)).append(m).append(linha(b.trechos).replace("\n", " ")).append('\n')
                    }
                    b.nivel > 0 -> sb.append("#".repeat(b.nivel)).append(' ').append(linha(b.trechos).replace("\n", " ")).append('\n')
                    b.citacao -> sb.append("> ").append(linha(b.trechos).replace("\n", "  \n> ")).append('\n')
                    // Texto que começa como título ou item não pode virar um sem querer
                    else -> sb.append(linha(b.trechos).replace(Regex("^(#{1,6} |[-+] |> )"), "\\\\$1").replace(Regex("^(\\d+)\\. "), "$1\\\\. ").replace("\n", "  \n")).append('\n')
                }
                is Tabela -> {
                    val n = b.colunas
                    fun l(c: List<List<Trecho>>) = "| " + (0 until n).joinToString(" | ") { linha(c.getOrElse(it) { emptyList() }).replace("|", "\\|").replace("\n", "<br>") } + " |\n"
                    b.linhas.forEachIndexed { i, x -> sb.append(l(x)); if (i == 0) sb.append("|").append(" --- |".repeat(n)).append('\n') }
                }
                is Figura -> { sb.append("*[imagem]*\n") }
                Regua -> sb.append("---\n")
                QuebraPagina -> {}
            }
            antes = b
        }
        return sb.toString()
    }

    private fun linha(l: List<Trecho>) = l.joinToString("") { t ->
        if (t.texto.isBlank()) return@joinToString t.texto
        val a = t.texto.takeWhile { it.isWhitespace() }; val f = t.texto.takeLastWhile { it.isWhitespace() }
        var s = t.texto.trim()
        if (t.codigo) s = "`$s`" else {
            s = s.replace("\\", "\\\\").replace("*", "\\*").replace("`", "\\`").replace(Regex("(?<![\\p{L}\\p{N}])_|_(?![\\p{L}\\p{N}])"), "\\\\_")
            if (t.riscado) s = "~~$s~~"
            if (t.negrito && t.italico) s = "***$s***" else if (t.negrito) s = "**$s**" else if (t.italico) s = "*$s*"
        }
        if (t.link != null) s = if (t.texto.trim() == t.link) "<${t.link}>" else "[$s](${t.link})"
        a + s + f
    }

    fun puro(d: Doc): String {
        val sb = StringBuilder()
        val nums = IntArray(8)
        var antes: Bloco? = null
        for (b in d.blocos) {
            val seguida = b is Paragrafo && b.lista != null && (antes as? Paragrafo)?.lista != null
            if (sb.isNotEmpty() && !seguida && b != QuebraPagina) sb.append('\n')
            when (b) {
                is Paragrafo -> {
                    if (b.lista != null) {
                        if (b.iniciaLista || !seguida) nums.fill(0)
                        for (k in b.recuo + 1..7) nums[k] = 0
                        sb.append("  ".repeat(b.recuo)).append(if (b.lista == Lista.NUMERO) "${++nums[b.recuo]}. " else "• ")
                    }
                    sb.append(b.texto).append('\n')
                }
                is Tabela -> b.textos().forEach { l -> sb.append(l.joinToString("\t") { it.replace('\n', ' ') }).append('\n') }
                else -> {}
            }
            antes = b
        }
        return sb.toString()
    }
}

/** Grava um EPUB 3 com um capítulo por título principal e sumário. */
object GravarEpub {
    fun gravar(d: Doc, destino: File) {
        // Corta nos títulos do nível mais alto que aparece mais de uma vez
        val niveis = d.blocos.filterIsInstance<Paragrafo>().filter { it.nivel > 0 }.groupingBy { it.nivel }.eachCount()
        val corte = niveis.keys.sorted().firstOrNull { (niveis[it] ?: 0) > 1 } ?: niveis.keys.minOrNull() ?: 1
        val caps = mutableListOf(mutableListOf<Bloco>())
        d.blocos.forEach { b ->
            if (b is Paragrafo && b.nivel in 1..corte && caps.last().any { it !is Paragrafo || it.nivel == 0 }) caps += mutableListOf<Bloco>()
            caps.last() += b
        }
        val titulo = d.titulo.ifEmpty { "Documento" }
        val figs = mutableListOf<Figura>()
        val nomes = caps.mapIndexed { i, c -> (c.firstOrNull { it is Paragrafo && it.nivel > 0 } as? Paragrafo)?.texto?.trim()?.replace('\n', ' ') ?: if (i == 0) titulo else "Parte ${i + 1}" }
        ZipOutputStream(destino.outputStream().buffered()).use { z ->
            z.por("mimetype", "application/epub+zip".toByteArray(), semCompressao = true)
            z.por("META-INF/container.xml", "<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"OEBPS/livro.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>")
            fun pagina(t: String, c: String, extra: String = "") = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<!DOCTYPE html>\n<html xmlns=\"http://www.w3.org/1999/xhtml\"$extra xml:lang=\"pt-BR\"><head><title>${xml(t)}</title><link rel=\"stylesheet\" href=\"estilo.css\"/></head><body>\n$c</body></html>"
            z.por("OEBPS/estilo.css", "body{line-height:1.5}img{max-width:100%}table{border-collapse:collapse}td,th{border:1px solid #aaa;padding:.3em .5em}pre{white-space:pre-wrap}blockquote{margin:1em;font-style:italic}")
            caps.forEachIndexed { i, c -> z.por("OEBPS/c${i + 1}.xhtml", pagina(nomes[i], GravarHtml.corpo(c) { figs += it; "img${figs.size}.${it.ext}" })) }
            figs.forEachIndexed { i, f -> z.por("OEBPS/img${i + 1}.${f.ext}", f.bytes) }
            z.por("OEBPS/nav.xhtml", pagina("Sumário", "<nav epub:type=\"toc\"><h1>Sumário</h1><ol>" + nomes.indices.joinToString("") { "<li><a href=\"c${it + 1}.xhtml\">${xml(nomes[it])}</a></li>" } + "</ol></nav>", " xmlns:epub=\"http://www.idpf.org/2007/ops\""))
            z.por("OEBPS/toc.ncx", "<?xml version=\"1.0\" encoding=\"utf-8\"?><ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\"><head/><docTitle><text>${xml(titulo)}</text></docTitle><navMap>" +
                nomes.indices.joinToString("") { "<navPoint id=\"n${it + 1}\" playOrder=\"${it + 1}\"><navLabel><text>${xml(nomes[it])}</text></navLabel><content src=\"c${it + 1}.xhtml\"/></navPoint>" } + "</navMap></ncx>")
            z.por("OEBPS/livro.opf", "<?xml version=\"1.0\" encoding=\"utf-8\"?><package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"id\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"id\">urn:uuid:${UUID.randomUUID()}</dc:identifier><dc:title>${xml(titulo)}</dc:title><dc:language>pt-BR</dc:language><meta property=\"dcterms:modified\">${java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)}</meta></metadata><manifest>" +
                "<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/><item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/><item id=\"css\" href=\"estilo.css\" media-type=\"text/css\"/>" +
                caps.indices.joinToString("") { "<item id=\"c${it + 1}\" href=\"c${it + 1}.xhtml\" media-type=\"application/xhtml+xml\"/>" } +
                figs.indices.joinToString("") { "<item id=\"i${it + 1}\" href=\"img${it + 1}.${figs[it].ext}\" media-type=\"image/${if (figs[it].ext == "jpg") "jpeg" else figs[it].ext}\"/>" } +
                "</manifest><spine toc=\"ncx\">" + caps.indices.joinToString("") { "<itemref idref=\"c${it + 1}\"/>" } + "</spine></package>")
        }
    }
}
