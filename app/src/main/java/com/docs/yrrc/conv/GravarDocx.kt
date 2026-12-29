// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun ZipOutputStream.por(nome: String, b: ByteArray, semCompressao: Boolean = false) {
    val e = ZipEntry(nome)
    if (semCompressao) { e.method = ZipEntry.STORED; e.size = b.size.toLong(); e.compressedSize = e.size; e.crc = CRC32().apply { update(b) }.value }
    putNextEntry(e); write(b); closeEntry()
}
internal fun ZipOutputStream.por(nome: String, t: String) = por(nome, t.toByteArray())

/** Grava um DOCX com estilos de verdade: títulos, listas e tabelas que a pessoa consegue editar no Word. */
object GravarDocx {
    private const val W = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
    private const val CAB = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

    fun gravar(d: Doc, destino: File) {
        val rels = LinkedHashMap<String, String>()   // link -> id
        val figuras = mutableListOf<Figura>()
        var listasNum = 0
        val margem = 1134 // 2 cm
        val larguraUtil = (d.larguraPt * 20).toInt() - 2 * margem

        fun rPr(t: Trecho, emTitulo: Boolean) = buildString {
            if (t.codigo) append("<w:rFonts w:ascii=\"Courier New\" w:hAnsi=\"Courier New\" w:cs=\"Courier New\"/>")
            if (t.negrito) append("<w:b/>")
            if (t.italico) append("<w:i/>")
            if (t.riscado) append("<w:strike/>")
            when {
                t.link != null -> append("<w:color w:val=\"0563C1\"/>")
                t.cor != null -> append("<w:color w:val=\"%06X\"/>".format(t.cor and 0xFFFFFF))
            }
            if (t.tamanho != null && !emTitulo) { val s = (t.tamanho * 2).toInt().coerceIn(8, 400); append("<w:sz w:val=\"$s\"/><w:szCs w:val=\"$s\"/>") }
            if (t.sublinhado || t.link != null) append("<w:u w:val=\"single\"/>")
        }.let { if (it.isEmpty()) "" else "<w:rPr>$it</w:rPr>" }

        fun texto(t: Trecho, emTitulo: Boolean = false): String {
            val pr = rPr(t, emTitulo)
            val sb = StringBuilder("<w:r>$pr")
            var k = 0
            t.texto.split('\n').forEach { l ->
                if (k++ > 0) sb.append("<w:br/>")
                l.split('\t').forEachIndexed { j, p ->
                    if (j > 0) sb.append("<w:tab/>")
                    if (p.isNotEmpty()) sb.append("<w:t xml:space=\"preserve\">${xml(p)}</w:t>")
                }
            }
            sb.append("</w:r>")
            val l = t.link ?: return sb.toString()
            val id = rels.getOrPut(l) { "lnk${rels.size + 1}" }
            return "<w:hyperlink r:id=\"$id\">$sb</w:hyperlink>"
        }
        fun figura(f: Figura): String {
            figuras += f
            val n = figuras.size
            val max = larguraUtil / 20f
            val k = minOf(1f, max / f.largura, (d.alturaPt - 120f) / f.altura)
            val cx = (f.largura * k * 12700).toLong(); val cy = (f.altura * k * 12700).toLong()
            return "<w:p><w:r><w:drawing><wp:inline xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">" +
                "<wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"$n\" name=\"Imagem $n\"/><a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">" +
                "<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                "<pic:nvPicPr><pic:cNvPr id=\"$n\" name=\"Imagem $n\"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed=\"img$n\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
                "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"
        }
        val corpo = StringBuilder()
        for (b in d.blocos) when (b) {
            is Paragrafo -> {
                if (b.lista == Lista.NUMERO && (b.iniciaLista || listasNum == 0)) listasNum++
                corpo.append("<w:p>")
                val pr = buildString {
                    when {
                        b.nivel > 0 -> append("<w:pStyle w:val=\"Heading${b.nivel.coerceAtMost(6)}\"/>")
                        b.codigo -> append("<w:pStyle w:val=\"Codigo\"/>")
                        b.citacao -> append("<w:pStyle w:val=\"Citacao\"/>")
                        b.lista != null -> append("<w:pStyle w:val=\"ItemLista\"/>")
                    }
                    if (b.lista != null && b.nivel == 0) append("<w:numPr><w:ilvl w:val=\"${b.recuo}\"/><w:numId w:val=\"${if (b.lista == Lista.MARCADOR) 1 else listasNum + 1}\"/></w:numPr>")
                    when (b.alinhar) { Alinhar.CENTRO -> append("<w:jc w:val=\"center\"/>"); Alinhar.DIREITA -> append("<w:jc w:val=\"right\"/>"); else -> {} }
                }
                if (pr.isNotEmpty()) corpo.append("<w:pPr>$pr</w:pPr>")
                b.trechos.forEach { corpo.append(texto(it, b.nivel > 0)) }
                corpo.append("</w:p>")
            }
            is Tabela -> {
                val n = b.colunas.coerceAtLeast(1)
                // Colunas com mais texto ficam mais largas, dentro de um limite
                val pesos = (0 until n).map { c -> b.linhas.maxOf { l -> l.getOrNull(c)?.sumOf { it.texto.length } ?: 0 }.coerceIn(4, 40).toFloat() }
                val larg = pesos.map { (larguraUtil * it / pesos.sum()).toInt() }
                corpo.append("<w:tbl><w:tblPr><w:tblStyle w:val=\"Grade\"/><w:tblW w:w=\"${larg.sum()}\" w:type=\"dxa\"/><w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>")
                larg.forEach { corpo.append("<w:gridCol w:w=\"$it\"/>") }
                corpo.append("</w:tblGrid>")
                b.linhas.forEachIndexed { i, l ->
                    val cab = b.cabecalho && i == 0
                    corpo.append("<w:tr>").append(if (cab) "<w:trPr><w:tblHeader/></w:trPr>" else "")
                    for (c in 0 until n) {
                        corpo.append("<w:tc><w:tcPr><w:tcW w:w=\"${larg[c]}\" w:type=\"dxa\"/>")
                        if (cab) corpo.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"EDEFF3\"/>")
                        corpo.append("</w:tcPr><w:p><w:pPr><w:spacing w:before=\"40\" w:after=\"40\"/></w:pPr>")
                        l.getOrNull(c)?.forEach { corpo.append(texto(if (cab) it.copy(negrito = true) else it)) }
                        corpo.append("</w:p></w:tc>")
                    }
                    corpo.append("</w:tr>")
                }
                corpo.append("</w:tbl><w:p><w:pPr><w:spacing w:after=\"0\"/></w:pPr></w:p>")
            }
            is Figura -> corpo.append(figura(b))
            QuebraPagina -> corpo.append("<w:p><w:pPr><w:spacing w:after=\"0\"/></w:pPr><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            Regua -> corpo.append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"B5B9C0\"/></w:pBdr></w:pPr></w:p>")
        }
        val pw = (d.larguraPt * 20).toInt(); val ph = (d.alturaPt * 20).toInt()
        corpo.append("<w:sectPr><w:pgSz w:w=\"$pw\" w:h=\"$ph\"${if (pw > ph) " w:orient=\"landscape\"" else ""}/><w:pgMar w:top=\"$margem\" w:right=\"$margem\" w:bottom=\"$margem\" w:left=\"$margem\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/></w:sectPr>")

        ZipOutputStream(destino.outputStream().buffered()).use { z ->
            z.por("[Content_Types].xml", CAB + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"png\" ContentType=\"image/png\"/><Default Extension=\"jpg\" ContentType=\"image/jpeg\"/><Default Extension=\"gif\" ContentType=\"image/gif\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/><Override PartName=\"/word/numbering.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml\"/><Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/></Types>")
            z.por("_rels/.rels", CAB + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/></Relationships>")
            z.por("docProps/core.xml", CAB + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>${xml(d.titulo)}</dc:title></cp:coreProperties>")
            z.por("word/document.xml", CAB + "<w:document $W><w:body>$corpo</w:body></w:document>")
            z.por("word/styles.xml", CAB + estilos())
            z.por("word/numbering.xml", CAB + numeracao(listasNum))
            z.por("word/_rels/document.xml.rels", CAB + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"est\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/><Relationship Id=\"num\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering\" Target=\"numbering.xml\"/>" +
                rels.entries.joinToString("") { (l, id) -> "<Relationship Id=\"$id\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink\" Target=\"${xml(l.replace(" ", "%20"))}\" TargetMode=\"External\"/>" } +
                figuras.indices.joinToString("") { "<Relationship Id=\"img${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/img${it + 1}.${figuras[it].ext}\"/>" } + "</Relationships>")
            figuras.forEachIndexed { i, f -> z.por("word/media/img${i + 1}.${f.ext}", f.bytes) }
        }
    }

    private fun estilos() = buildString {
        append("<w:styles $W><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/><w:lang w:val=\"pt-BR\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"264\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>")
        append("<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>")
        listOf(36, 28, 25, 23, 22, 22).forEachIndexed { i, s ->
            append("<w:style w:type=\"paragraph\" w:styleId=\"Heading${i + 1}\"><w:name w:val=\"heading ${i + 1}\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"${if (i == 0) 320 else 240}\" w:after=\"80\"/><w:outlineLvl w:val=\"$i\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"$s\"/><w:szCs w:val=\"$s\"/></w:rPr></w:style>")
        }
        append("<w:style w:type=\"paragraph\" w:styleId=\"ItemLista\"><w:name w:val=\"List Paragraph\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:spacing w:after=\"60\"/></w:pPr></w:style>")
        append("<w:style w:type=\"paragraph\" w:styleId=\"Citacao\"><w:name w:val=\"Quote\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:pBdr><w:left w:val=\"single\" w:sz=\"18\" w:space=\"10\" w:color=\"C3C8D0\"/></w:pBdr><w:ind w:left=\"360\"/></w:pPr><w:rPr><w:color w:val=\"555B66\"/></w:rPr></w:style>")
        append("<w:style w:type=\"paragraph\" w:styleId=\"Codigo\"><w:name w:val=\"HTML Preformatted\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F3F4F6\"/><w:spacing w:line=\"240\" w:lineRule=\"auto\"/></w:pPr><w:rPr><w:sz w:val=\"18\"/></w:rPr></w:style>")
        append("<w:style w:type=\"table\" w:styleId=\"Grade\"><w:name w:val=\"Table Grid\"/><w:tblPr><w:tblBorders>")
        listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { append("<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"B5B9C0\"/>") }
        append("</w:tblBorders><w:tblCellMar><w:left w:w=\"90\" w:type=\"dxa\"/><w:right w:w=\"90\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr></w:style></w:styles>")
    }

    private fun numeracao(n: Int) = buildString {
        append("<w:numbering $W>")
        val marcas = listOf("•", "◦", "▪")
        for (a in 0..1) {
            append("<w:abstractNum w:abstractNumId=\"$a\"><w:multiLevelType w:val=\"hybridMultilevel\"/>")
            for (l in 0..5) append("<w:lvl w:ilvl=\"$l\"><w:start w:val=\"1\"/><w:numFmt w:val=\"${if (a == 0) "bullet" else listOf("decimal", "lowerLetter", "lowerRoman")[l % 3]}\"/><w:lvlText w:val=\"${if (a == 0) marcas[l % 3] else "%${l + 1}."}\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"${(l + 1) * 420}\" w:hanging=\"320\"/></w:pPr></w:lvl>")
            append("</w:abstractNum>")
        }
        append("<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>")
        for (k in 1..n) append("<w:num w:numId=\"${k + 1}\"><w:abstractNumId w:val=\"1\"/><w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"1\"/></w:lvlOverride></w:num>")
        append("</w:numbering>")
    }
}
