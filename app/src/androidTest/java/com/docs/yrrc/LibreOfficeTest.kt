// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.docs.yrrc.doc.DocAberto
import com.docs.yrrc.doc.Familia
import com.docs.yrrc.doc.LibreOffice
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Motor do LibreOffice: abre arquivos do Office e converte para PDF e outros formatos. */
@RunWith(AndroidJUnit4::class)
class LibreOfficeTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val pasta = File(ctx.cacheDir, "teste-lo").apply { deleteRecursively(); mkdirs() }

    private suspend fun textoDoPdf(f: File): String {
        val d = DocAberto.abrir(f)
        val n = d.preparar()
        assertTrue("PDF sem páginas", n >= 1)
        val t = d.textoPagina(0)
        d.fechar()
        return t
    }

    @Test fun docxParaPdfEOdt() = runBlocking {
        val docx = Amostras.docx(File(pasta, "Memorial.docx"))
        val pdf = File(pasta, "Memorial.pdf")
        val fam = LibreOffice.converter(ctx, docx, pdf)
        assertEquals(Familia.TEXTO, fam)
        assertTrue(textoDoPdf(pdf).contains("Memorial descritivo"))
        val odt = File(pasta, "Memorial.odt")
        LibreOffice.converter(ctx, docx, odt)
        assertTrue(odt.length() > 1000)
    }

    @Test fun rtfParaPdfELeitura() = runBlocking {
        val rtf = Amostras.rtf(File(pasta, "Vistoria.rtf"))
        val pdf = LibreOffice.pdfParaLeitura(ctx, rtf)
        assertTrue(textoDoPdf(pdf).contains("vistoria", ignoreCase = true))
    }

    @Test fun planilhaParaXlsxEPdf() = runBlocking {
        val fods = Amostras.fods(File(pasta, "Armaduras.fods"))
        val xlsx = File(pasta, "Armaduras.xlsx")
        assertEquals(Familia.PLANILHA,
            LibreOffice.converter(ctx, fods, xlsx))
        assertTrue(xlsx.length() > 1000)
        val pdf = File(pasta, "Armaduras.pdf")
        assertEquals(Familia.PLANILHA, LibreOffice.converter(ctx, xlsx, pdf))
        assertTrue(pdf.length() > 500)
    }

    private fun processoDoMotor(): Int? =
        (ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
            .runningAppProcesses.orEmpty().firstOrNull { it.processName.endsWith(":libreoffice") }?.pid

    /** O motor roda em outro processo e, se esse processo cair, a conversão seguinte funciona. */
    @Test fun quedaDoMotorNaoFechaOApp() = runBlocking {
        val docx = Amostras.docx(File(pasta, "Queda.docx"))
        LibreOffice.converter(ctx, docx, File(pasta, "antes.pdf"))
        val pid = processoDoMotor()
        assertTrue("o motor não está em outro processo", pid != null && pid != android.os.Process.myPid())
        android.os.Process.killProcess(pid!!)
        val depois = File(pasta, "depois.pdf")
        assertEquals(Familia.TEXTO, LibreOffice.converter(ctx, docx, depois))
        assertTrue(textoDoPdf(depois).contains("Memorial descritivo"))
        assertTrue("o motor não voltou", processoDoMotor().let { it != null && it != pid })
    }

    /** DWG de exemplo da LibreDWG: vira DXF e depois PDF pelo LibreOffice. */
    @Test fun dwgParaDxfEPdf() = runBlocking {
        val teste = InstrumentationRegistry.getInstrumentation().context
        val nome = teste.assets.list("")?.firstOrNull { it.endsWith(".dwg") } ?: return@runBlocking
        val dwg = File(pasta, nome).apply { teste.assets.open(nome).use { i -> outputStream().use { i.copyTo(it) } } }
        val dxf = File(pasta, "desenho.dxf")
        com.docs.yrrc.doc.Dwg.paraDxf(dwg, dxf)
        assertTrue(dxf.readText().contains("SECTION"))
        val pdf = com.docs.yrrc.doc.Dwg.pdfParaLeitura(ctx, dwg)
        val d = DocAberto.abrir(pdf)
        assertTrue(d.preparar() >= 1)
        d.fechar()
    }
}
