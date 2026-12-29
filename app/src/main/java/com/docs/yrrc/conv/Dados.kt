// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

import java.io.File
import java.util.zip.ZipOutputStream

/** Uma planilha simples: nome e células em texto. */
class Folha(val nome: String, val linhas: List<List<String>>)

/** Lê e grava dados em tabela: CSV, TSV, JSON e XLSX. */
object Dados {
    /** Separador mais provável: o que aparece o mesmo número de vezes (fora de aspas) nas primeiras linhas. */
    fun separador(t: String): Char {
        val amostra = t.lineSequence().filter { it.isNotBlank() }.take(20).toList()
        if (amostra.isEmpty()) return ','
        Regex("^sep=(.)$").find(amostra[0].trim())?.let { return it.groupValues[1][0] }
        fun conta(l: String, c: Char): Int { var a = false; var n = 0; for (x in l) { if (x == '"') a = !a else if (x == c && !a) n++ }; return n }
        return listOf(';', '\t', ',', '|').maxByOrNull { c ->
            val n = amostra.map { conta(it, c) }
            val moda = n.groupingBy { it }.eachCount().filterKeys { it > 0 }.maxByOrNull { it.value }
            if (moda == null) 0.0 else moda.value.toDouble() / n.size * 100 + minOf(moda.key, 50) * 0.1
        } ?: ','
    }

    fun lerCsv(texto: String, sep: Char = separador(texto)): List<List<String>> {
        val t = texto.replace("\r\n", "\n").replace('\r', '\n').let { if (Regex("^sep=.\n").containsMatchIn(it)) it.substringAfter('\n') else it }
        val r = mutableListOf<List<String>>(); var linha = mutableListOf<String>(); val sb = StringBuilder(); var aspas = false
        var i = 0
        while (i < t.length) {
            val c = t[i]
            when {
                aspas && c == '"' && t.getOrNull(i + 1) == '"' -> { sb.append('"'); i++ }
                aspas && c == '"' -> aspas = false
                aspas -> sb.append(c)
                c == '"' && sb.isBlank() -> { sb.clear(); aspas = true }
                c == sep -> { linha += sb.toString(); sb.clear() }
                c == '\n' -> { linha += sb.toString(); sb.clear(); if (linha.size > 1 || linha[0].isNotEmpty()) r += linha; linha = mutableListOf() }
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty() || linha.isNotEmpty()) { linha += sb.toString(); r += linha }
        return r
    }

    fun gravarCsv(l: List<List<String>>, sep: Char = ';'): String = l.joinToString("\r\n", postfix = "\r\n") { x ->
        x.joinToString(sep.toString()) { c -> if (c.any { it == sep || it == '"' || it == '\n' || it == '\r' }) "\"" + c.replace("\"", "\"\"") + "\"" else c }
    }

    // ---------- JSON, sem depender de biblioteca ----------

    private class LeitorJson(val s: String) {
        var i = 0
        fun erro(): Nothing = throw IllegalArgumentException("Este JSON tem um erro perto do caractere ${i + 1}.")
        fun pula() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun valor(nivel: Int = 0): Any? {
            if (nivel > 200) erro()
            pula(); if (i >= s.length) erro()
            return when (s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); pula()
                    if (s.getOrNull(i) == '}') { i++; return m }
                    while (true) { pula(); if (s.getOrNull(i) != '"') erro(); val k = texto(); pula(); if (s.getOrNull(i) != ':') erro(); i++; m[k] = valor(nivel + 1); pula()
                        when (s.getOrNull(i)) { ',' -> i++; '}' -> { i++; return m }; else -> erro() } } }
                '[' -> { i++; val l = mutableListOf<Any?>(); pula()
                    if (s.getOrNull(i) == ']') { i++; return l }
                    while (true) { l += valor(nivel + 1); pula(); when (s.getOrNull(i)) { ',' -> i++; ']' -> { i++; return l }; else -> erro() } } }
                '"' -> texto()
                else -> { val a = i; while (i < s.length && s[i] !in ",]}" && !s[i].isWhitespace()) i++
                    when (val t = s.substring(a, i)) { "true" -> true; "false" -> false; "null" -> null; else -> if (Regex("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?").matches(t)) Numero(t) else { i = a; erro() } } }
            }
        }
        fun texto(): String { i++; val sb = StringBuilder()
            while (true) { if (i >= s.length) erro(); val c = s[i++]
                if (c == '"') return sb.toString()
                if (c != '\\') { sb.append(c); continue }
                when (val e = s.getOrNull(i++)) { 'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                    'u' -> { sb.append((s.substring(i, minOf(i + 4, s.length)).toIntOrNull(16) ?: erro()).toChar()); i += 4 }; '"', '\\', '/' -> sb.append(e); else -> erro() } } }
    }
    /** Número guardado como veio, para não perder casas decimais. */
    private class Numero(val t: String) { override fun toString() = t }

    fun lerJson(t: String): List<List<String>> {
        val p = LeitorJson(t.removePrefix("\uFEFF"))
        val raiz = p.valor(); p.pula(); if (p.i < t.removePrefix("\uFEFF").length) p.erro()
        // Um objeto com uma lista de objetos dentro ({"dados":[...]}) também é uma tabela
        val lista = when (raiz) {
            is List<*> -> raiz
            is Map<*, *> -> raiz.values.filterIsInstance<List<*>>().singleOrNull { l -> l.isNotEmpty() && l.all { it is Map<*, *> } } ?: listOf(raiz)
            else -> listOf(raiz)
        }
        if (lista.isNotEmpty() && lista.all { it is List<*> }) return lista.map { l -> (l as List<*>).map { txt(it) } }
        val linhas = lista.map { x -> LinkedHashMap<String, String>().also { achatar("", x, it) } }
        val cols = LinkedHashSet<String>().apply { linhas.forEach { addAll(it.keys) } }.toList()
        return listOf(cols.map { it.ifEmpty { "valor" } }) + linhas.map { l -> cols.map { l[it] ?: "" } }
    }
    private fun achatar(pre: String, v: Any?, r: MutableMap<String, String>) {
        if (v is Map<*, *> && v.isNotEmpty()) v.forEach { (k, x) -> achatar(if (pre.isEmpty()) "$k" else "$pre.$k", x, r) } else r[pre] = txt(v)
    }
    private fun txt(v: Any?): String = when (v) { null -> ""; is List<*> -> if (v.none { it is Map<*, *> || it is List<*> }) v.joinToString(", ") { txt(it) } else json(v); is Map<*, *> -> json(v); else -> v.toString() }
    private fun aspas(s: String) = buildString { append('"'); s.forEach { c -> when { c == '"' -> append("\\\""); c == '\\' -> append("\\\\"); c == '\n' -> append("\\n"); c == '\r' -> append("\\r"); c == '\t' -> append("\\t"); c < ' ' -> append("\\u%04x".format(c.code)); else -> append(c) } }; append('"') }
    private fun json(v: Any?): String = when (v) { null -> "null"; is String -> aspas(v); is List<*> -> v.joinToString(",", "[", "]") { json(it) }; is Map<*, *> -> v.entries.joinToString(",", "{", "}") { aspas("${it.key}") + ":" + json(it.value) }; else -> v.toString() }

    /** Lista de objetos, com a primeira linha como nomes dos campos. */
    fun gravarJson(l: List<List<String>>): String {
        if (l.isEmpty()) return "[]\n"
        val usados = mutableMapOf<String, Int>()
        val cab = (0 until l.maxOf { it.size }).map { i ->
            val n = l[0].getOrElse(i) { "" }.trim().ifEmpty { "coluna${i + 1}" }
            val k = usados.merge(n, 1, Int::plus)!!
            if (k > 1) "${n}_$k" else n
        }
        return l.drop(1).joinToString(",\n", "[\n", "\n]\n") { x ->
            cab.indices.joinToString(", ", "  {", "}") { i ->
                val v = x.getOrElse(i) { "" }
                aspas(cab[i]) + ": " + (numero(v) ?: when { v.isEmpty() -> "null"; v == "true" || v == "false" -> v; else -> aspas(v) })
            }
        }
    }

    /**
     * Número escrito em português (1.234,56) ou em inglês (1234.56), no formato 1234.56.
     * Devolve null para o que deve continuar texto: códigos com zero à esquerda, telefones, datas.
     */
    fun numero(s: String): String? {
        val t = s.trim()
        if (t.isEmpty() || t.length > 18) return null
        if (Regex("-?(0|[1-9]\\d*)").matches(t)) return if (t.trimStart('-').length <= 15) t else null
        if (Regex("-?(0|[1-9]\\d*),\\d+").matches(t)) return t.replace(',', '.')
        if (Regex("-?[1-9]\\d{0,2}(\\.\\d{3})+,\\d+").matches(t)) return t.replace(".", "").replace(',', '.')
        if (Regex("-?[1-9]\\d{0,2}(,\\d{3})+\\.\\d+").matches(t)) return t.replace(",", "")
        if (Regex("-?(0|[1-9]\\d*)\\.\\d+").matches(t)) return t
        return null
    }

    // ---------- XLSX ----------

    fun coluna(i: Int): String { var n = i + 1; val sb = StringBuilder(); while (n > 0) { val r = (n - 1) % 26; sb.insert(0, 'A' + r); n = (n - 1) / 26 }; return sb.toString() }

    fun gravarXlsx(folhas: List<Folha>, destino: File) {
        val cab = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
        val ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val nomes = mutableListOf<String>()
        folhas.forEachIndexed { i, f ->
            val base = f.nome.replace(Regex("[\\\\/?*\\[\\]:]"), " ").trim().trim('\'').take(28).ifEmpty { "Planilha${i + 1}" }
            var n = base; var k = 2
            while (nomes.any { it.equals(n, true) }) n = "$base ${k++}".takeLast(31)
            nomes += n
        }
        ZipOutputStream(destino.outputStream().buffered()).use { z ->
            z.por("[Content_Types].xml", cab + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
                folhas.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } + "</Types>")
            z.por("_rels/.rels", cab + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            z.por("xl/workbook.xml", cab + "<workbook xmlns=\"$ns\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>" + nomes.indices.joinToString("") { "<sheet name=\"${xml(nomes[it])}\" sheetId=\"${it + 1}\" r:id=\"rId${it + 1}\"/>" } + "</sheets></workbook>")
            z.por("xl/_rels/workbook.xml.rels", cab + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + folhas.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
                "<Relationship Id=\"rIdE\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>")
            z.por("xl/styles.xml", cab + "<styleSheet xmlns=\"$ns\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/></cellXfs></styleSheet>")
            folhas.forEachIndexed { fi, f ->
                val n = f.linhas.maxOfOrNull { it.size } ?: 0
                val sb = StringBuilder(cab).append("<worksheet xmlns=\"$ns\">")
                if (f.linhas.size > 1) sb.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
                if (n > 0) { sb.append("<cols>"); for (c in 0 until n) { val w = (f.linhas.take(500).maxOf { it.getOrElse(c) { "" }.length } + 2).coerceIn(9, 60); sb.append("<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"$w\" customWidth=\"1\"/>") }; sb.append("</cols>") }
                sb.append("<sheetData>")
                f.linhas.take(1_048_576).forEachIndexed { r, l ->
                    sb.append("<row r=\"${r + 1}\">")
                    l.take(16_384).forEachIndexed { c, v ->
                        if (v.isEmpty()) return@forEachIndexed
                        val ref = coluna(c) + (r + 1); val est = if (r == 0) " s=\"1\"" else ""
                        val num = numero(v)
                        if (num != null) sb.append("<c r=\"$ref\"$est><v>$num</v></c>")
                        else sb.append("<c r=\"$ref\"$est t=\"inlineStr\"><is><t xml:space=\"preserve\">${xml(v.take(32767))}</t></is></c>")
                    }
                    sb.append("</row>")
                }
                z.por("xl/worksheets/sheet${fi + 1}.xml", sb.append("</sheetData></worksheet>").toString())
            }
        }
    }

    fun paraDoc(l: List<List<String>>, titulo: String): Doc {
        val n = l.maxOfOrNull { it.size } ?: 0
        return Doc(if (n == 0) emptyList() else listOf(Tabela(l.map { x -> (0 until n).map { listOf(Trecho(x.getOrElse(it) { "" })) } }, cabecalho = l.size > 1)), titulo)
    }

    /** Tabelas de um documento, uma por planilha. */
    fun tabelasDe(d: Doc): List<Folha> = d.blocos.filterIsInstance<Tabela>().mapIndexed { i, t -> Folha("Tabela ${i + 1}", t.textos()) }
}

/** Legendas SRT e WebVTT. */
object Legendas {
    private val tempo = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})")
    private class Fala(val de: String, val ate: String, val texto: List<String>)
    private fun norm(s: String, sep: Char): String { val m = tempo.find(s)!!.groupValues; return "%02d:%s:%s%c%s".format(m[1].ifEmpty { "0" }.toInt(), m[2].padStart(2, '0'), m[3], sep, m[4].padEnd(3, '0')) }
    private fun ler(t: String): List<Fala> = t.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n[ \t]*\n+")).mapNotNull { b ->
        val l = b.lines(); val i = l.indexOfFirst { "-->" in it }
        if (i < 0 || tempo.findAll(l[i]).count() < 2) return@mapNotNull null
        val (a, z) = tempo.findAll(l[i]).map { it.value }.take(2).toList()
        Fala(a, z, l.drop(i + 1).filter { it.isNotBlank() })
    }.ifEmpty { throw IllegalArgumentException("Não há legendas neste arquivo.") }
    fun paraSrt(t: String) = ler(t).mapIndexed { i, f -> "${i + 1}\n${norm(f.de, ',')} --> ${norm(f.ate, ',')}\n${f.texto.joinToString("\n") { it.replace(Regex("</?(c|v|lang|ruby|rt)[^>]*>|<\\d[^>]*>"), "") }}\n" }.joinToString("\n")
    fun paraVtt(t: String) = "WEBVTT\n\n" + ler(t).joinToString("\n") { f -> "${norm(f.de, '.')} --> ${norm(f.ate, '.')}\n${f.texto.joinToString("\n") { it.replace(Regex("</?font[^>]*>|\\{\\\\[^}]*\\}"), "") }}\n" }
    fun paraTexto(t: String) = ler(t).joinToString("\n") { f -> f.texto.joinToString(" ") { it.replace(Regex("<[^>]+>|\\{\\\\[^}]*\\}"), "") } } + "\n"
}
