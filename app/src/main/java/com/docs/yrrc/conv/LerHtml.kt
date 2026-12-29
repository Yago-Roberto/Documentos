// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

import java.io.File
import java.util.Base64
import java.util.zip.ZipFile

/** Lê HTML e XHTML sem depender de navegador: guarda a estrutura e a formatação do texto e ignora o resto. */
object LerHtml {
    private class Estilo(val tag: String, val t: Trecho)

    private val entidades = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0", "copy" to "©", "reg" to "®",
        "trade" to "™", "hellip" to "…", "mdash" to "—", "ndash" to "–", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“",
        "rdquo" to "”", "laquo" to "«", "raquo" to "»", "bull" to "•", "middot" to "·", "deg" to "°", "plusmn" to "±",
        "times" to "×", "divide" to "÷", "frac12" to "½", "frac14" to "¼", "frac34" to "¾", "sup1" to "¹", "sup2" to "²",
        "sup3" to "³", "ordm" to "º", "ordf" to "ª", "sect" to "§", "para" to "¶", "euro" to "€", "pound" to "£", "yen" to "¥",
        "cent" to "¢", "micro" to "µ", "iquest" to "¿", "iexcl" to "¡", "szlig" to "ß", "aelig" to "æ", "AElig" to "Æ",
        "oslash" to "ø", "Oslash" to "Ø", "aring" to "å", "Aring" to "Å", "larr" to "←", "rarr" to "→", "uarr" to "↑",
        "darr" to "↓", "le" to "≤", "ge" to "≥", "ne" to "≠", "infin" to "∞", "asymp" to "≈", "sum" to "∑", "radic" to "√",
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "Delta" to "Δ", "pi" to "π", "sigma" to "σ",
        "phi" to "φ", "theta" to "θ", "lambda" to "λ", "mu" to "μ", "omega" to "ω", "Omega" to "Ω", "shy" to "", "zwnj" to "",
        "ensp" to " ", "emsp" to " ", "thinsp" to " ",
    )
    private val acentos = mapOf("acute" to '\u0301', "grave" to '\u0300', "circ" to '\u0302', "tilde" to '\u0303', "uml" to '\u0308', "cedil" to '\u0327')

    fun decodificar(s: String): String {
        if ('&' !in s) return s
        return Regex("&(#[xX]?[0-9a-fA-F]+|[A-Za-z][A-Za-z0-9]*);").replace(s) { m ->
            val e = m.groupValues[1]
            if (e[0] == '#') {
                val n = if (e[1] == 'x' || e[1] == 'X') e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
                if (n != null && Character.isValidCodePoint(n) && n > 0) String(Character.toChars(n)) else m.value
            } else entidades[e] ?: acentos.entries.firstOrNull { e.length == it.key.length + 1 && e.endsWith(it.key) }
                ?.let { java.text.Normalizer.normalize("${e[0]}${it.value}", java.text.Normalizer.Form.NFC) } ?: m.value
        }
    }

    private val atributo = Regex("([^\\s=\"'<>/]+)\\s*(?:=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+)))?")

    fun ler(html: String, imagem: (String) -> ByteArray? = { null }): Doc {
        val b = mutableListOf<Bloco>()
        val pilha = ArrayDeque<Estilo>()
        var linha = mutableListOf<Trecho>()
        var titulo = ""
        var nivel = 0
        var alinhar = Alinhar.ESQUERDA
        var citacao = 0
        var pre = 0
        val listas = ArrayDeque<Lista>()
        var novoItem = false
        var iniciaLista = false
        // Tabelas: só a de fora vira tabela; as de dentro entram como texto da célula
        class Tab { val linhas = mutableListOf<MutableList<List<Trecho>>>(); var cab = false; var vao = 0; var guardada = mutableListOf<Trecho>() }
        val tabelas = ArrayDeque<Tab>()

        fun estilo() = pilha.lastOrNull()?.t ?: Trecho("")
        fun fechar() {
            if (tabelas.isNotEmpty()) {
                if (linha.isNotEmpty() && !linha.last().texto.endsWith("\n")) linha += Trecho("\n")
                return
            }
            val t = if (pre > 0) compactar(linha) else aparar(linha)
            linha = mutableListOf()
            if (t.isEmpty() || t.all { it.texto.isBlank() }) return
            val li = listas.lastOrNull()
            b += Paragrafo(
                if (nivel > 0) t.map { it.copy(negrito = false) } else t, nivel, if (nivel == 0 && novoItem) li else null,
                (listas.size - 1).coerceIn(0, 5), alinhar, citacao > 0, pre > 0, iniciaLista = novoItem && iniciaLista,
            )
            if (novoItem) iniciaLista = false
            novoItem = false
        }
        fun texto(s: String) {
            val d = decodificar(s)
            if (pre > 0) { linha += estilo().copy(texto = d, codigo = true); return }
            var t = d.replace(Regex("[ \\t\\n\\r\\u000C]+"), " ")
            val ult = linha.lastOrNull()?.texto
            if (ult == null || ult.endsWith(" ") || ult.endsWith("\n")) t = t.trimStart(' ')
            if (t.isNotEmpty()) linha += estilo().copy(texto = t)
        }
        var i = 0
        while (i < html.length) {
            val m = html.indexOf('<', i)
            if (m < 0) { texto(html.substring(i)); break }
            if (m > i) texto(html.substring(i, m))
            if (html.startsWith("<!--", m)) { val f = html.indexOf("-->", m); i = if (f < 0) html.length else f + 3; continue }
            if (html.startsWith("<![CDATA[", m)) { val f = html.indexOf("]]>", m); val e = if (f < 0) html.length else f; texto(html.substring(m + 9, e)); i = minOf(html.length, e + 3); continue }
            if (m + 1 >= html.length || !(html[m + 1].isLetter() || html[m + 1] in "/!?")) { texto("<"); i = m + 1; continue }
            // O fim da marca, pulando > dentro de aspas
            var f = m + 1; var aspas = ' '
            while (f < html.length) {
                val c = html[f]
                if (aspas != ' ') { if (c == aspas) aspas = ' ' } else if ((c == '"' || c == '\'') && html[m + 1] != '!') aspas = c else if (c == '>') break
                f++
            }
            if (f >= html.length) break
            val dentro = html.substring(m + 1, f)
            i = f + 1
            if (dentro.startsWith("!") || dentro.startsWith("?")) continue
            val fecha = dentro.startsWith("/")
            val corpo = dentro.removePrefix("/")
            val tag = corpo.takeWhile { it.isLetterOrDigit() || it == ':' || it == '-' }.lowercase().substringAfter(':')
            val attrs by lazy {
                atributo.findAll(corpo.drop(tag.length)).associate { a ->
                    a.groupValues[1].lowercase() to decodificar(a.groupValues.drop(2).firstOrNull { it.isNotEmpty() } ?: "")
                }
            }
            if (!fecha && tag in setOf("script", "style", "svg", "noscript", "template", "head", "title")) {
                if (tag == "head") continue
                if (dentro.endsWith("/")) continue
                val e = html.indexOf("</$tag", i, ignoreCase = true)
                if (tag == "title" && titulo.isEmpty()) titulo = decodificar(html.substring(i, if (e < 0) html.length else e)).trim().replace(Regex("\\s+"), " ")
                i = if (e < 0) html.length else html.indexOf('>', e).let { if (it < 0) html.length else it + 1 }
                continue
            }
            fun abre(t: Trecho) { if (!dentro.endsWith("/")) pilha.addLast(Estilo(tag, t)) }
            when (tag) {
                "b", "strong", "i", "em", "cite", "var", "dfn", "u", "ins", "s", "strike", "del", "code", "kbd", "samp", "tt", "span", "font", "a", "mark", "small", "sub", "sup" -> {
                    if (fecha) { val k = pilha.indexOfLast { it.tag == tag }; if (k >= 0) pilha.removeAt(k) }
                    else {
                        val e = estilo(); val css = (attrs["style"] ?: "").lowercase().replace(" ", "")
                        var n = when (tag) {
                            "b", "strong" -> e.copy(negrito = true)
                            "i", "em", "cite", "var", "dfn" -> e.copy(italico = true)
                            "u", "ins" -> e.copy(sublinhado = true)
                            "s", "strike", "del" -> e.copy(riscado = true)
                            "code", "kbd", "samp", "tt" -> e.copy(codigo = true)
                            "a" -> attrs["href"]?.takeIf { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("javascript", true) }?.let { e.copy(link = it) } ?: e
                            else -> e
                        }
                        if (Regex("font-weight:(bold|[6-9]00)").containsMatchIn(css)) n = n.copy(negrito = true)
                        if ("font-style:italic" in css) n = n.copy(italico = true)
                        if ("line-through" in css) n = n.copy(riscado = true) else if ("text-decoration:underline" in css) n = n.copy(sublinhado = true)
                        (Regex("(?:^|;)color:#([0-9a-f]{6})").find(css)?.groupValues?.get(1) ?: attrs["color"]?.removePrefix("#")?.takeIf { it.length == 6 })
                            ?.toIntOrNull(16)?.let { if (it != 0) n = n.copy(cor = it) }
                        abre(n)
                    }
                }
                "br" -> { if (linha.isEmpty()) linha += Trecho("") ; linha += estilo().copy(texto = "\n") }
                "hr" -> { fechar(); if (tabelas.isEmpty()) b += Regua }
                "h1", "h2", "h3", "h4", "h5", "h6" -> { fechar(); nivel = if (fecha) 0 else tag[1] - '0'; if (!fecha) alinhar = alinhamento(attrs, Alinhar.ESQUERDA) else alinhar = Alinhar.ESQUERDA }
                "p", "div", "section", "article", "header", "footer", "main", "nav", "aside", "address", "figure", "figcaption", "body", "html", "center", "fieldset", "form", "dl", "dt", "dd" -> {
                    fechar()
                    alinhar = if (fecha) Alinhar.ESQUERDA else if (tag == "center") Alinhar.CENTRO else alinhamento(attrs, if (tag == "p") alinhar else Alinhar.ESQUERDA)
                }
                "blockquote" -> { fechar(); citacao = (citacao + if (fecha) -1 else 1).coerceAtLeast(0) }
                "pre" -> {
                    if (fecha) { if (linha.isNotEmpty()) linha[linha.lastIndex] = linha.last().let { it.copy(texto = it.texto.trimEnd('\n')) }; fechar(); pre = (pre - 1).coerceAtLeast(0) }
                    else { fechar(); pre++; if (html.startsWith("\n", i)) i++ }
                }
                "ul", "ol" -> {
                    fechar(); novoItem = false
                    if (fecha) listas.removeLastOrNull() else { listas.addLast(if (tag == "ol") Lista.NUMERO else Lista.MARCADOR); if (tag == "ol" && listas.size == 1) iniciaLista = true }
                }
                "li" -> { fechar(); novoItem = !fecha }
                "table" -> {
                    if (!fecha) { fechar(); tabelas.addLast(Tab().also { it.guardada = linha }); linha = mutableListOf() }
                    else tabelas.removeLastOrNull()?.let { t ->
                        val ls = t.linhas.filter { l -> l.any { c -> c.isNotEmpty() } }
                        if (tabelas.isEmpty()) {
                            linha = mutableListOf()
                            val n = ls.maxOfOrNull { it.size } ?: 0
                            // Tabela de uma coluna só costuma ser moldura de página: vira parágrafos
                            if (n == 1) ls.forEach { l -> b += Paragrafo(l[0]) }
                            else if (n > 1) b += Tabela(ls.map { l -> l + List(n - l.size) { emptyList() } }, t.cab)
                        } else { linha = t.guardada; ls.forEach { l -> l.forEach { c -> linha += c; linha += Trecho(" ") }; linha += Trecho("\n") } }
                    }
                }
                "tr" -> if (!fecha) tabelas.lastOrNull()?.linhas?.add(mutableListOf())
                "td", "th" -> tabelas.lastOrNull()?.let { t ->
                    if (!fecha) {
                        linha = mutableListOf()
                        t.vao = ((attrs["colspan"]?.toIntOrNull() ?: 1) - 1).coerceIn(0, 50)
                        if (t.linhas.isEmpty()) t.linhas += mutableListOf<List<Trecho>>()
                        if (tag == "th" && t.linhas.size == 1) t.cab = true
                    } else {
                        t.linhas.lastOrNull()?.let { l ->
                            l += aparar(linha)
                            repeat(t.vao) { l += emptyList<Trecho>() }
                        }
                        linha = mutableListOf()
                    }
                }
                "img", "image" -> if (!fecha) {
                    val src = attrs["src"] ?: attrs["href"] ?: ""
                    val dados = if (src.startsWith("data:")) runCatching { Base64.getMimeDecoder().decode(src.substringAfter("base64,")) }.getOrNull()
                    else if (src.startsWith("http:") || src.startsWith("https:")) null else imagem(src)
                    val fig = dados?.let { figuraDe(it) }
                    if (fig != null && tabelas.isEmpty()) { fechar(); b += fig }
                    else attrs["alt"]?.takeIf { it.isNotBlank() }?.let { linha += estilo().copy(texto = it) }
                }
            }
        }
        while (tabelas.size > 1) tabelas.removeLast()
        tabelas.removeLastOrNull()?.let { t -> if (t.linhas.isNotEmpty()) b += Tabela(t.linhas.toList(), t.cab) }
        fechar()
        return Doc(b, titulo.ifEmpty { b.filterIsInstance<Paragrafo>().firstOrNull { it.nivel == 1 }?.texto ?: "" })
    }

    private fun alinhamento(a: Map<String, String>, atual: Alinhar): Alinhar {
        val v = (a["align"] ?: "") + (a["style"] ?: "").lowercase().replace(" ", "").let { Regex("text-align:(\\w+)").find(it)?.groupValues?.get(1) ?: "" }
        return when { "center" in v -> Alinhar.CENTRO; "right" in v -> Alinhar.DIREITA; v.isNotEmpty() -> Alinhar.ESQUERDA; else -> atual }
    }
}

/** Lê um EPUB pela ordem de leitura do próprio livro, com as imagens. */
object LerEpub {
    fun ler(f: File): Doc = ZipFile(f).use { z ->
        fun bytes(n: String) = z.getEntry(n)?.let { e -> z.getInputStream(e).use { it.readBytes() } }
        fun txt(n: String) = bytes(n)?.let { decodificarTexto(it) }
        val opf = txt("META-INF/container.xml")?.let { Regex("full-path\\s*=\\s*[\"']([^\"']+)").find(it)?.groupValues?.get(1) }
            ?: z.entries().asSequence().map { it.name }.firstOrNull { it.endsWith(".opf") } ?: error("Este EPUB está incompleto.")
        val x = txt(opf) ?: error("Este EPUB está incompleto.")
        fun attr(s: String, n: String) = Regex("\\b$n\\s*=\\s*[\"']([^\"']*)").find(s)?.groupValues?.get(1)?.let(LerHtml::decodificar)
        val itens = Regex("<(?:\\w+:)?item\\b[^>]*>").findAll(x).associate { (attr(it.value, "id") ?: "") to (attr(it.value, "href") ?: "") }
        val ordem = Regex("<(?:\\w+:)?itemref\\b[^>]*>").findAll(x).mapNotNull { itens[attr(it.value, "idref")] }.toList()
        val titulo = Regex("<(?:\\w+:)?title[^>]*>([^<]*)<").find(x)?.groupValues?.get(1)?.let(LerHtml::decodificar)?.trim() ?: ""
        val blocos = mutableListOf<Bloco>()
        ordem.forEach { h ->
            val cam = resolver(opf, h)
            val t = txt(cam) ?: return@forEach
            val d = LerHtml.ler(t) { src -> bytes(resolver(cam, src)) }
            if (d.blocos.isNotEmpty()) { if (blocos.isNotEmpty()) blocos += QuebraPagina; blocos += d.blocos }
        }
        if (blocos.isEmpty()) error("Este livro não tem texto que dê para ler. Ele pode estar protegido.")
        Doc(blocos, titulo)
    }

    /** Caminho de [alvo] a partir da pasta do arquivo [de], como num link. */
    fun resolver(de: String, alvo: String): String {
        val limpo = runCatching { java.net.URLDecoder.decode(alvo.substringBefore('#').substringBefore('?').replace("+", "%2B"), "UTF-8") }.getOrDefault(alvo)
        val partes = ArrayDeque(de.split('/').dropLast(1))
        limpo.split('/').forEach { p -> when (p) { "", "." -> {}; ".." -> partes.removeLastOrNull(); else -> partes.addLast(p) } }
        return partes.joinToString("/")
    }
}

/** Texto em UTF-8 ou UTF-16 (com marca); se não for válido, em Windows-1252, comum em arquivos antigos. */
fun decodificarTexto(b: ByteArray): String {
    if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
    if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
    return try {
        Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(b)).toString().removePrefix("\uFEFF")
    } catch (_: java.nio.charset.CharacterCodingException) { String(b, charset("windows-1252")) }
}
