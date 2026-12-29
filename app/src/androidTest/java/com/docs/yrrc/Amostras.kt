// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Arquivos de exemplo criados na hora, para os testes não dependerem de nada de fora. */
object Amostras {
    fun pdf(destino: File, paginas: Int, titulo: String = "Boletim de sondagem"): File {
        val doc = PdfDocument()
        val p = Paint().apply { color = Color.BLACK; textSize = 14f; isAntiAlias = true }
        val t = Paint(p).apply { textSize = 20f; isFakeBoldText = true }
        val linha = Paint().apply { color = Color.rgb(200, 205, 212); strokeWidth = 1f }
        val barra = Paint().apply { color = Color.rgb(150, 170, 210) }
        for (k in 1..paginas) {
            val pg = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, k).create())
            val c = pg.canvas
            c.drawText("$titulo · SP-0$k", 48f, 70f, t)
            c.drawText("Página $k de $paginas", 48f, 96f, p)
            c.drawText("Concreto armado: fck 30 MPa, cobrimento 3 cm.", 48f, 124f, p)
            for (r in 0..14) {
                val y = 160f + r * 26f
                c.drawLine(48f, y, 547f, y, linha)
                if (r < 14) {
                    c.drawText("%d,00".format(r + 1), 60f, y + 18f, p)
                    c.drawText("${3 + r * 2}", 150f, y + 18f, p)
                    c.drawRect(220f, y + 8f, 220f + (3 + r * 2) * 7f, y + 18f, barra)
                }
            }
            c.drawText("Nível d'água não encontrado até o fim do furo.", 48f, 560f, p)
            doc.finishPage(pg)
        }
        destino.outputStream().use { doc.writeTo(it) }
        doc.close()
        return destino
    }

    fun jpg(destino: File, w: Int, h: Int, cor: Int): File {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(b).apply {
            drawColor(cor)
            drawCircle(w / 2f, h / 2f, minOf(w, h) / 4f, Paint().apply { color = Color.WHITE })
        }
        destino.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return destino
    }

    fun texto(destino: File): File {
        destino.writeText(
            "# Notas da obra\n\nConcreto lançado no pilar P3 às 10h.\nRetirar escoras da laje L2 depois de 21 dias.\n\n" +
                "Ação: conferir o cobrimento das armaduras antes da concretagem.\n"
        )
        return destino
    }

    fun csv(destino: File): File {
        destino.writeText("Elemento;Seção;Armadura\nV1;15x40;3 ø10\nV2;15x50;4 ø12,5\nP1;20x40;6 ø16\n")
        return destino
    }

    /** EPUB mínimo com dois capítulos. */
    fun epub(destino: File): File {
        ZipOutputStream(destino.outputStream()).use { z ->
            fun put(n: String, s: String, guardado: Boolean = false) {
                val e = ZipEntry(n)
                if (guardado) {
                    val b = s.toByteArray()
                    e.method = ZipEntry.STORED; e.size = b.size.toLong(); e.compressedSize = b.size.toLong()
                    e.crc = java.util.zip.CRC32().apply { update(b) }.value
                }
                z.putNextEntry(e); z.write(s.toByteArray()); z.closeEntry()
            }
            put("mimetype", "application/epub+zip", guardado = true)
            put("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            put("OEBPS/content.opf", """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Manual de obra</dc:title><dc:identifier id="id">teste</dc:identifier><dc:language>pt</dc:language></metadata><manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/><item id="c2" href="c2.xhtml" media-type="application/xhtml+xml"/><item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/></manifest><spine toc="ncx"><itemref idref="c1"/><itemref idref="c2"/></spine></package>""")
            put("OEBPS/toc.ncx", """<?xml version="1.0"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head/><docTitle><text>Manual</text></docTitle><navMap><navPoint id="n1" playOrder="1"><navLabel><text>Fundações</text></navLabel><content src="c1.xhtml"/></navPoint><navPoint id="n2" playOrder="2"><navLabel><text>Estruturas</text></navLabel><content src="c2.xhtml"/></navPoint></navMap></ncx>""")
            val par = (1..40).joinToString("") { "<p>Parágrafo $it sobre concreto, formas e armaduras da obra.</p>" }
            put("OEBPS/c1.xhtml", """<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>Fundações</title></head><body><h1>Fundações</h1>$par</body></html>""")
            put("OEBPS/c2.xhtml", """<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>Estruturas</title></head><body><h1>Estruturas</h1>$par</body></html>""")
        }
        return destino
    }

    /** Documento RTF pequeno, em português. */
    fun rtf(destino: File): File {
        destino.writeText("{\\rtf1\\ansi\\ansicpg1252\\deff0{\\fonttbl{\\f0 Arial;}}\\f0\\fs28 Relat\\'f3rio de vistoria\\par " +
            "\\fs22 Laje do pavimento tipo com fissuras de retra\\'e7\\'e3o.\\par }", Charsets.US_ASCII)
        return destino
    }

    /** DOCX mínimo, feito à mão: só o necessário para o Word e o LibreOffice abrirem. */
    fun docx(destino: File): File {
        java.util.zip.ZipOutputStream(destino.outputStream()).use { z ->
            fun put(n: String, t: String) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""")
            put("word/document.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>
<w:p><w:r><w:rPr><w:b/><w:sz w:val="36"/></w:rPr><w:t>Memorial descritivo</w:t></w:r></w:p>
<w:p><w:r><w:t>Estrutura em concreto armado, fck 30 MPa, cobrimento de 3 cm.</w:t></w:r></w:p>
<w:p><w:r><w:t>Fundações em estacas hélice contínua com 40 cm de diâmetro.</w:t></w:r></w:p>
</w:body></w:document>""")
        }
        return destino
    }

    /** Planilha FODS (OpenDocument em XML puro), feita à mão. */
    fun fods(destino: File): File {
        destino.writeText("""<?xml version="1.0" encoding="UTF-8"?>
<office:document xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
 xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0"
 xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"
 office:version="1.3" office:mimetype="application/vnd.oasis.opendocument.spreadsheet">
<office:body><office:spreadsheet><table:table table:name="Armaduras">
<table:table-row><table:table-cell office:value-type="string"><text:p>Bitola</text:p></table:table-cell>
<table:table-cell office:value-type="string"><text:p>Peso (kg/m)</text:p></table:table-cell></table:table-row>
<table:table-row><table:table-cell office:value-type="float" office:value="10"><text:p>10</text:p></table:table-cell>
<table:table-cell office:value-type="float" office:value="0.617"><text:p>0,617</text:p></table:table-cell></table:table-row>
<table:table-row><table:table-cell office:value-type="float" office:value="12.5"><text:p>12,5</text:p></table:table-cell>
<table:table-cell office:value-type="float" office:value="0.963"><text:p>0,963</text:p></table:table-cell></table:table-row>
</table:table></office:spreadsheet></office:body></office:document>""")
        return destino
    }
}
