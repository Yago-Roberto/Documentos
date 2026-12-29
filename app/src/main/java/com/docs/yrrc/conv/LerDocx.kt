// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/** Lê o conteúdo de um DOCX: títulos, listas, tabelas, formatação, links e imagens. */
object LerDocx {
    private fun Element.filhos(): Sequence<Element> = sequence {
        var n: Node? = firstChild
        while (n != null) { if (n is Element) yield(n); n = n.nextSibling }
    }
    private val Element.nome get() = tagName.substringAfter(':')
    private fun Element.filho(n: String) = filhos().firstOrNull { it.nome == n }
    private fun Element.a(n: String): String? = getAttribute("w:$n").ifEmpty { getAttribute(n) }.ifEmpty { null }
    private fun Element.ligado(n: String): Boolean? = filho(n)?.let { (it.a("val") ?: "1") !in setOf("0", "false", "none", "off") }
    private fun Element.todos(n: String): Sequence<Element> = sequence { for (f in filhos()) { if (f.nome == n) yield(f); yieldAll(f.todos(n)) } }

    fun ler(f: File): Doc = ZipFile(f).use { z ->
        val dbf = DocumentBuilderFactory.newInstance()
        fun bytes(n: String) = z.getEntry(n)?.let { e -> z.getInputStream(e).use { it.readBytes() } }
        fun dom(n: String): Element? = bytes(n)?.let { b ->
            // Um DOCX não tem DOCTYPE; recusar evita entidades externas
            require("<!DOCTYPE" !in String(b, 0, minOf(b.size, 2048), Charsets.UTF_8)) { "DOCX inválido" }
            dbf.newDocumentBuilder().parse(b.inputStream()).documentElement
        }
        val doc = dom("word/document.xml") ?: error("Este arquivo do Word está incompleto.")
        val rels = dom("word/_rels/document.xml.rels")?.filhos()?.associate { it.getAttribute("Id") to it.getAttribute("Target") } ?: emptyMap()
        // Nível de título de cada estilo, pelo nome ou pelo nível de tópico
        val niveis = dom("word/styles.xml")?.filhos()?.filter { it.nome == "style" }?.mapNotNull { s ->
            val id = s.a("styleId") ?: return@mapNotNull null
            val nome = s.filho("name")?.a("val")?.lowercase() ?: ""
            val n = Regex("^(?:heading|título|titulo) (\\d)").find(nome)?.groupValues?.get(1)?.toInt()
                ?: if (nome == "title") 1 else s.filho("pPr")?.filho("outlineLvl")?.a("val")?.toIntOrNull()?.takeIf { it in 0..5 }?.plus(1)
            n?.let { id to it.coerceIn(1, 6) }
        }?.toMap() ?: emptyMap()
        // Quais listas são numeradas
        val num = dom("word/numbering.xml")
        val abstratos = num?.filhos()?.filter { it.nome == "abstractNum" }?.associate { a ->
            a.a("abstractNumId") to a.filhos().filter { it.nome == "lvl" }.associate { (it.a("ilvl") ?: "0") to (it.filho("numFmt")?.a("val") ?: "bullet") }
        } ?: emptyMap()
        val listas = num?.filhos()?.filter { it.nome == "num" }?.associate { it.a("numId") to abstratos[it.filho("abstractNumId")?.a("val")] } ?: emptyMap()
        val vistas = mutableSetOf<String>()

        fun imagem(e: Element): Figura? {
            val blip = e.todos("blip").firstOrNull() ?: e.todos("imagedata").firstOrNull() ?: return null
            val id = blip.getAttribute("r:embed").ifEmpty { blip.getAttribute("r:id") }
            val alvo = rels[id] ?: return null
            val b = bytes(if (alvo.startsWith("/")) alvo.drop(1) else LerEpub.resolver("word/document.xml", alvo)) ?: return null
            val ext = extImagem(b) ?: return null
            val tam = e.todos("extent").firstOrNull()
            val w = tam?.getAttribute("cx")?.toFloatOrNull()?.div(12700f); val h = tam?.getAttribute("cy")?.toFloatOrNull()?.div(12700f)
            return if (w != null && h != null && w > 0 && h > 0) Figura(b, ext, w, h) else figuraDe(b)
        }

        fun trechos(p: Element, link: String?, figs: MutableList<Bloco>): List<Trecho> {
            val r = mutableListOf<Trecho>()
            for (e in p.filhos()) when (e.nome) {
                "r" -> {
                    val pr = e.filho("rPr")
                    val base = Trecho("",
                        negrito = pr?.ligado("b") == true, italico = pr?.ligado("i") == true,
                        sublinhado = pr?.ligado("u") == true && link == null, riscado = pr?.ligado("strike") == true, link = link,
                        cor = if (link != null) null else pr?.filho("color")?.a("val")?.toIntOrNull(16)?.takeIf { it != 0 })
                    for (c in e.filhos()) when (c.nome) {
                        "t" -> r += base.copy(texto = c.textContent)
                        "tab" -> r += base.copy(texto = "\t")
                        "br" -> if (c.a("type") == "page") figs += QuebraPagina else r += base.copy(texto = "\n")
                        "cr" -> r += base.copy(texto = "\n")
                        "noBreakHyphen" -> r += base.copy(texto = "-")
                        "drawing", "pict", "object" -> imagem(c)?.let { figs += it }
                        "AlternateContent" -> c.filho("Choice")?.let { k -> imagem(k)?.let { figs += it } }
                    }
                }
                "hyperlink" -> r += trechos(e, rels[e.getAttribute("r:id")] ?: link, figs)
                "ins", "smartTag", "fldSimple", "sdt", "sdtContent", "dir", "bdo" -> r += trechos(e, link, figs)
            }
            return compactar(r)
        }

        fun corpo(raiz: Element): List<Bloco> {
            val b = mutableListOf<Bloco>()
            for (e in raiz.filhos()) when (e.nome) {
                "p" -> {
                    val pr = e.filho("pPr")
                    val figs = mutableListOf<Bloco>()
                    val t = trechos(e, null, figs)
                    val nivel = niveis[pr?.filho("pStyle")?.a("val")] ?: 0
                    val np = pr?.filho("numPr")
                    val id = np?.filho("numId")?.a("val")
                    val lv = np?.filho("ilvl")?.a("val") ?: "0"
                    val tipo = if (nivel > 0 || id == null || id == "0") null
                        else if ((listas[id]?.get(lv) ?: "bullet") in setOf("bullet", "none")) Lista.MARCADOR else Lista.NUMERO
                    if (figs.firstOrNull() == QuebraPagina) { b += QuebraPagina; figs.removeAt(0) }
                    if (t.any { it.texto.isNotBlank() }) b += Paragrafo(
                        if (nivel > 0) t.map { it.copy(negrito = false, cor = null) } else t, nivel, tipo, lv.toIntOrNull()?.coerceIn(0, 5) ?: 0,
                        when (pr?.filho("jc")?.a("val")) { "center" -> Alinhar.CENTRO; "right", "end" -> Alinhar.DIREITA; else -> Alinhar.ESQUERDA },
                        iniciaLista = tipo == Lista.NUMERO && vistas.add(id ?: ""))
                    b += figs
                }
                "tbl" -> {
                    val ls = e.filhos().filter { it.nome == "tr" }.map { tr ->
                        tr.filhos().filter { it.nome == "tc" }.flatMap { tc ->
                            val c = corpo(tc).flatMapIndexed { k, x ->
                                val s = when (x) { is Paragrafo -> x.trechos; is Tabela -> listOf(Trecho(x.textos().joinToString("\n") { it.joinToString(" ") })); else -> emptyList() }
                                if (k > 0 && s.isNotEmpty()) listOf(Trecho("\n")) + s else s
                            }
                            val vao = tc.filho("tcPr")?.filho("gridSpan")?.a("val")?.toIntOrNull()?.coerceIn(1, 60) ?: 1
                            listOf(compactar(c)) + List(vao - 1) { emptyList() }
                        }.toList()
                    }.filter { it.isNotEmpty() }.toList()
                    val n = ls.maxOfOrNull { it.size } ?: 0
                    if (n > 0) b += Tabela(ls.map { l -> l + List(n - l.size) { emptyList() } }, cabecalho = ls.size > 1)
                }
                "sdt" -> e.filho("sdtContent")?.let { b += corpo(it) }
            }
            return b
        }
        val blocos = corpo(doc.filho("body") ?: error("Este arquivo do Word está incompleto."))
        val tit = dom("docProps/core.xml")?.filho("title")?.textContent?.trim().orEmpty()
        Doc(blocos, tit.ifEmpty { blocos.filterIsInstance<Paragrafo>().firstOrNull { it.nivel == 1 }?.texto ?: "" })
    }
}
