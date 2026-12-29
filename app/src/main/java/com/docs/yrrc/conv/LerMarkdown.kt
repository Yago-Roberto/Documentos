// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

/** Lê Markdown (o básico do CommonMark, mais tabelas e texto riscado do GitHub). */
object LerMarkdown {
    private val titulo = Regex("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
    private val item = Regex("^(\\s*)([-*+]|\\d{1,9}[.)])\\s+(.*)$")
    private val regua = Regex("^ {0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val divisoria = Regex("^\\s*\\|?\\s*:?-{1,}:?\\s*(\\|\\s*:?-{1,}:?\\s*)*\\|?\\s*$")
    private val cerca = Regex("^\\s*(```+|~~~+).*$")

    fun ler(t: String, imagem: (String) -> ByteArray? = { null }): Doc {
        val l = t.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val b = mutableListOf<Bloco>()
        val par = mutableListOf<String>()
        var emNumerada = false
        fun fechar() {
            if (par.isEmpty()) return
            val junto = StringBuilder()
            par.forEachIndexed { i, s ->
                val quebra = s.endsWith("  ") || s.endsWith("\\")
                junto.append(s.trim().removeSuffix("\\"))
                if (i < par.lastIndex) junto.append(if (quebra) "\n" else " ")
            }
            par.clear()
            val texto = junto.toString()
            // Uma imagem sozinha no parágrafo vira figura
            Regex("^!\\[([^]]*)]\\((\\S+?)(?:\\s+\"[^\"]*\")?\\)$").find(texto)?.let { m ->
                val f = imagem(m.groupValues[2])?.let { figuraDe(it) }
                if (f != null) { b += f; return }
            }
            b += Paragrafo(linha(texto))
        }
        var i = 0
        // Cabeçalho YAML no começo do arquivo não é conteúdo
        if (l.firstOrNull()?.trim() == "---") {
            val fim = (1 until l.size).firstOrNull { l[it].trim() == "---" || l[it].trim() == "..." }
            if (fim != null && (1 until fim).any { ':' in l[it] }) i = fim + 1
        }
        while (i < l.size) {
            val s = l[i]
            val mc = cerca.find(s)
            if (mc != null) {
                fechar()
                val marca = mc.groupValues[1]
                val cod = mutableListOf<String>()
                i++
                while (i < l.size && !l[i].trim().startsWith(marca)) cod += l[i++]
                i++
                b += Paragrafo(listOf(Trecho(cod.joinToString("\n"), codigo = true)), codigo = true)
                continue
            }
            if (s.isBlank()) { fechar(); i++; if (i < l.size && item.find(l[i]) == null && !l[i].startsWith("  ")) emNumerada = false; continue }
            val mt = titulo.find(s)
            if (mt != null) { fechar(); emNumerada = false; b += Paragrafo(linha(mt.groupValues[2]), nivel = mt.groupValues[1].length); i++; continue }
            // Título sublinhado com === ou ---
            if (par.isEmpty() && i + 1 < l.size && Regex("^(=+|-{2,})\\s*$").matches(l[i + 1]) && item.find(s) == null && '|' !in s) {
                b += Paragrafo(linha(s.trim()), nivel = if (l[i + 1][0] == '=') 1 else 2); i += 2; continue
            }
            if (regua.matches(s)) { fechar(); b += Regua; i++; continue }
            if ('|' in s && i + 1 < l.size && '-' in l[i + 1] && '|' in l[i + 1] && divisoria.matches(l[i + 1])) {
                fechar()
                val linhas = mutableListOf(celulas(s))
                i += 2
                while (i < l.size && '|' in l[i] && l[i].isNotBlank()) linhas += celulas(l[i++])
                val n = linhas[0].size
                b += Tabela(linhas.map { c -> (0 until n).map { k -> linha(c.getOrElse(k) { "" }) } }, cabecalho = true)
                continue
            }
            if (s.trimStart().startsWith(">")) {
                fechar()
                val q = mutableListOf<String>()
                while (i < l.size && l[i].trimStart().startsWith(">")) q += l[i++].trimStart().drop(1).removePrefix(" ")
                ler(q.joinToString("\n"), imagem).blocos.forEach { x -> b += if (x is Paragrafo) x.copy(citacao = true) else x }
                continue
            }
            val mi = item.find(s)
            if (mi != null) {
                fechar()
                val num = mi.groupValues[2][0].isDigit()
                val recuo = (mi.groupValues[1].replace("\t", "    ").length / 2).coerceAtMost(5)
                val partes = mutableListOf(mi.groupValues[3])
                i++
                while (i < l.size && l[i].isNotBlank() && item.find(l[i]) == null && titulo.find(l[i]) == null && cerca.find(l[i]) == null) partes += l[i++].trim()
                var tx = partes.joinToString(" ")
                tx = tx.replace(Regex("^\\[ ]\\s+"), "☐ ").replace(Regex("^\\[[xX]]\\s+"), "☑ ")
                b += Paragrafo(linha(tx), lista = if (num) Lista.NUMERO else Lista.MARCADOR, recuo = recuo,
                    iniciaLista = num && recuo == 0 && !emNumerada)
                if (num) emNumerada = true else if (recuo == 0) emNumerada = false
                continue
            }
            if (par.isEmpty() && (s.startsWith("    ") || s.startsWith("\t"))) {
                val cod = mutableListOf<String>()
                while (i < l.size && (l[i].startsWith("    ") || l[i].startsWith("\t") || l[i].isBlank())) cod += l[i++].removePrefix("\t").removePrefix("    ")
                b += Paragrafo(listOf(Trecho(cod.joinToString("\n").trimEnd(), codigo = true)), codigo = true)
                continue
            }
            emNumerada = false
            par += s
            i++
        }
        fechar()
        val tit = b.filterIsInstance<Paragrafo>().firstOrNull { it.nivel == 1 }?.texto ?: ""
        return Doc(b, tit)
    }

    private fun celulas(s: String): List<String> {
        val t = s.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
        val r = mutableListOf<String>(); val sb = StringBuilder()
        var i = 0
        while (i < t.length) {
            if (t[i] == '\\' && i + 1 < t.length && t[i + 1] == '|') { sb.append('|'); i += 2; continue }
            if (t[i] == '|') { r += sb.toString().trim(); sb.clear() } else sb.append(t[i])
            i++
        }
        r += sb.toString().trim()
        return r
    }

    /** Formatação dentro de uma linha: negrito, itálico, riscado, código e links. */
    fun linha(s: String, base: Trecho = Trecho("")): List<Trecho> {
        val r = mutableListOf<Trecho>()
        val sb = StringBuilder()
        fun solta() { if (sb.isNotEmpty()) { r += base.copy(texto = sb.toString()); sb.clear() } }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length && !s[i + 1].isLetterOrDigit() && s[i + 1] != ' ') { sb.append(s[i + 1]); i += 2; continue }
            if (c == '`') {
                var n = 1
                while (i + n < s.length && s[i + n] == '`') n++
                val m = "`".repeat(n)
                val f = s.indexOf(m, i + n)
                if (f > 0) { solta(); r += base.copy(texto = s.substring(i + n, f).trim(), codigo = true); i = f + n; continue }
            }
            if (c == '!' && s.startsWith("![", i)) {
                val f = s.indexOf("](", i); val g = if (f > 0) s.indexOf(')', f) else -1
                if (g > 0) { sb.append(s.substring(i + 2, f)); i = g + 1; continue }
            }
            if (c == '[') {
                val f = fecha(s, i, '[', ']')
                if (f > 0 && f + 1 < s.length && s[f + 1] == '(') {
                    val g = fecha(s, f + 1, '(', ')')
                    if (g > 0) {
                        solta()
                        val alvo = s.substring(f + 2, g).trim().substringBefore(" \"").trim('<', '>')
                        r += linha(s.substring(i + 1, f), base.copy(link = alvo)); i = g + 1; continue
                    }
                }
            }
            if (c == '<') {
                val g = s.indexOf('>', i)
                if (g > 0) {
                    val d = s.substring(i + 1, g)
                    if (d.startsWith("http://") || d.startsWith("https://") || Regex("^[^\\s@<>]+@[^\\s@<>]+$").matches(d)) {
                        solta(); r += base.copy(texto = d, link = if ('@' in d && !d.startsWith("http")) "mailto:$d" else d); i = g + 1; continue
                    }
                    if (d.lowercase().trimEnd('/', ' ') == "br") { sb.append('\n'); i = g + 1; continue }
                }
            }
            if (c == '~' && s.startsWith("~~", i)) {
                val f = s.indexOf("~~", i + 2)
                if (f > i + 2) { solta(); r += linha(s.substring(i + 2, f), base.copy(riscado = true)); i = f + 2; continue }
            }
            if (c == '*' || c == '_') {
                var n = 1
                while (n < 3 && i + n < s.length && s[i + n] == c) n++
                val antes = s.getOrNull(i - 1)
                val depois = s.getOrNull(i + n)
                val abre = depois != null && !depois.isWhitespace() && !(c == '_' && antes != null && antes.isLetterOrDigit())
                if (abre) {
                    val m = c.toString().repeat(n)
                    var f = s.indexOf(m, i + n)
                    // O fecho não pode vir depois de espaço nem, com um só asterisco, ser parte de dois
                    while (f > 0 && (s[f - 1].isWhitespace() || (n == 1 && (s.getOrNull(f + 1) == c || s[f - 1] == c)) ||
                            (c == '_' && s.getOrNull(f + n)?.isLetterOrDigit() == true))) f = s.indexOf(m, f + 1)
                    if (f > i + n) {
                        solta()
                        r += linha(s.substring(i + n, f), base.copy(negrito = base.negrito || n >= 2, italico = base.italico || n != 2))
                        i = f + n; continue
                    }
                }
                sb.append(s, i, i + n); i += n; continue
            }
            if (c == 'h' && (s.startsWith("http://", i) || s.startsWith("https://", i)) && base.link == null &&
                (i == 0 || !s[i - 1].isLetterOrDigit())) {
                var f = i
                while (f < s.length && !s[f].isWhitespace() && s[f] != '<') f++
                while (f > i && s[f - 1] in ".,;:!?)") f--
                solta(); val u = s.substring(i, f); r += base.copy(texto = u, link = u); i = f; continue
            }
            sb.append(c); i++
        }
        solta()
        return compactar(r)
    }

    private fun fecha(s: String, i: Int, a: Char, f: Char): Int {
        var n = 0
        for (k in i until s.length) {
            if (s[k] == '\\') continue
            if (s[k] == a) n++ else if (s[k] == f && --n == 0) return k
        }
        return -1
    }
}

/** Texto puro: linhas em branco separam parágrafos e as outras quebras ficam como estão. */
object LerTexto {
    fun ler(t: String): Doc {
        val s = t.replace("\r\n", "\n").replace('\r', '\n').replace("\u000C", "\n\n")
        return Doc(s.split(Regex("\n[ \t]*\n+")).map { it.trim('\n').trimEnd() }.filter { it.isNotBlank() }
            .map { Paragrafo(listOf(Trecho(it))) })
    }
}
