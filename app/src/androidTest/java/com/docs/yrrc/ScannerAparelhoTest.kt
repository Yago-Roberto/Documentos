// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.artifex.mupdf.fitz.Document
import com.docs.yrrc.scan.Ajuste
import com.docs.yrrc.scan.EstadoScanner
import com.docs.yrrc.scan.Filtro
import com.docs.yrrc.scan.Pt
import com.docs.yrrc.scan.Quadro
import com.docs.yrrc.scan.Saida
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Da foto ao PDF: recorte, giro, filtro, gravação em disco e saída. */
class ScannerAparelhoTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val folha = Quadro(Pt(0.16f, 0.12f), Pt(0.82f, 0.15f), Pt(0.86f, 0.86f), Pt(0.12f, 0.83f))

    /** Foto deitada no arquivo com a marca de girar, como sai da câmera, de uma folha com texto e um canto vermelho. */
    private fun foto(destino: File, texto: String, linhas: Int = 23, w: Int = 1500) {
        val p = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 64f; color = Color.BLACK }
        Canvas(p).apply {
            drawColor(Color.rgb(225, 222, 215)); drawText(texto, 160f, 300f, t)
            t.textSize = 40f; for (i in 0 until linhas) drawText("Linha $i do documento de teste do scanner", 160f, 440f + 52 * i, t)
            drawRect(60f, 60f, 140f, 140f, Paint().apply { color = Color.RED })
        }
        val h = w * 4 / 3
        val f = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, 1240f, 0f, 1240f, 1754f, 0f, 1754f), 0, folha.cantos.flatMap { listOf(it.x * w, it.y * h) }.toFloatArray(), 0, 4) }
        Canvas(f).apply { drawColor(Color.rgb(92, 74, 60)); drawBitmap(p, m, Paint(Paint.FILTER_BITMAP_FLAG)) }
        val deitada = Bitmap.createBitmap(f, 0, 0, w, h, Matrix().apply { postRotate(-90f) }, true)
        destino.outputStream().use { deitada.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(destino.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "${ExifInterface.ORIENTATION_ROTATE_90}"); saveAttributes() }
    }

    private fun vermelho(b: Bitmap, x: Float, y: Float) = b.getPixel((x * b.width).toInt(), (y * b.height).toInt()).let { Color.red(it) > 170 && Color.green(it) < 110 }

    @Test fun daFotoAoPdf() = runBlocking {
        val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val e = EstadoScanner(app, escopo)
        suspend fun esperar(f: () -> Boolean) = withTimeout(240_000) { while (!withContext(Dispatchers.Main) { f() }) delay(100) }
        esperar { e.carregado }
        withContext(Dispatchers.Main) { e.limpar() }; delay(500)
        for (t in listOf("PRIMEIRA PAGINA", "SEGUNDA PAGINA")) { val f = e.novaFoto(); foto(f, t); withContext(Dispatchers.Main) { e.adicionar(f, null) } }
        esperar { e.paginas.size == 2 && e.tratando == 0 }
        val p = e.paginas[0]
        assertEquals("a foto fica em pé", 1500 to 2000, p.w to p.h)
        assertTrue("cantos: erro ${p.quadro.distancia(folha)}", p.quadro.distancia(folha) < 0.015f)

        val b = e.desenhar(p, 1200)!!
        assertEquals("proporção de A4", 0.707f, b.width.toFloat() / b.height, 0.02f)
        assertTrue("canto vermelho no alto à esquerda", vermelho(b, 0.08f, 0.057f))
        assertTrue("papel branco", Color.green(b.getPixel(b.width / 2, (b.height * 0.93f).toInt())) > 245)
        val g = e.desenhar(p.copy(giro = 1), 1200)!!
        assertTrue("girada, fica deitada", g.width > g.height)
        assertTrue("girada para a direita, o vermelho vai para o alto à direita", vermelho(g, 1 - 0.057f, 0.08f))

        withContext(Dispatchers.Main) { e.mudar(e.paginas[1].id) { it.copy(ajuste = Ajuste(Filtro.PRETO)) }; e.mover(1, 0); e.gravar() }
        val pdf = e.gerar(Saida.PDF, "Teste", pesquisavel = false, a4 = true) {}.single()
        val d = Document.openDocument(pdf.path)
        assertEquals(2, d.countPages())
        val r = d.loadPage(0).bounds; assertEquals(595f, r.x1 - r.x0, 1f); assertEquals(842f, r.y1 - r.y0, 1f)
        val jpg = e.gerar(Saida.JPEG, "Teste", pesquisavel = false, a4 = false) {}
        assertEquals(listOf("Teste 1.jpg", "Teste 2.jpg"), jpg.map { it.name })
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(jpg[0].path, o)
        assertTrue("resolução cheia: ${o.outWidth}x${o.outHeight}", o.outHeight > 1350)

        // Outra sessão encontra as mesmas páginas, na mesma ordem
        delay(800); val antes = e.paginas.toList()
        val e2 = EstadoScanner(app, escopo); esperar { e2.carregado }
        assertTrue(e2.deAntes); assertEquals(antes, e2.paginas.toList())
        withContext(Dispatchers.Main) { e2.limpar() }; delay(500)
        assertEquals(0, File(app.filesDir, "scanner").listFiles().orEmpty().size)
        escopo.cancel()
    }

    @Test fun pdfPesquisavel() = runBlocking {
        val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val e = EstadoScanner(app, escopo)
        while (!e.carregado) delay(100)
        withContext(Dispatchers.Main) { e.limpar() }; delay(500)
        val f = e.novaFoto(); foto(f, "CONTRATO", linhas = 2, w = 960); withContext(Dispatchers.Main) { e.adicionar(f, null) }
        withTimeout(240_000) { while (e.paginas.isEmpty()) delay(100) }
        val pdf = e.gerar(Saida.PDF, "Teste", pesquisavel = true, a4 = false) {}.single()
        val t = Document.openDocument(pdf.path).loadPage(0).toStructuredText().asText()
        assertTrue(t, "CONTRATO" in t && "documento de teste" in t)
        withContext(Dispatchers.Main) { e.limpar() }; delay(300); escopo.cancel()
    }
}
