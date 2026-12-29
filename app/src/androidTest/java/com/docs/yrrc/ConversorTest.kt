// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.doc.Conversor
import com.docs.yrrc.doc.DocAberto
import com.docs.yrrc.doc.Dwg
import com.docs.yrrc.doc.OpcoesConv
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Conversor de ponta a ponta, com o MuPDF, o LibreOffice e a LibreDWG de verdade. */
@RunWith(AndroidJUnit4::class)
class ConversorTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val pasta = File(ctx.cacheDir, "teste-conv").apply { mkdirs() }

    private suspend fun conv(e: File, alvo: String, op: OpcoesConv = OpcoesConv()): List<File> =
        Conversor(ctx, op).converter(e, alvo, File(pasta, "s_${System.nanoTime()}"))

    private suspend fun textoPdf(f: File): String {
        val d = DocAberto.abrir(f); d.preparar()
        return d.textoPagina(0).also { d.fechar() }
    }

    /** Cada formato que a tela oferece para cada tipo de arquivo precisa funcionar. */
    @Test fun todasAsCombinacoesOferecidas() = runBlocking {
        val teste = InstrumentationRegistry.getInstrumentation().context
        val dwg = teste.assets.list("")?.firstOrNull { it.endsWith(".dwg") }?.let { n ->
            File(pasta, "Planta.dwg").apply { teste.assets.open(n).use { i -> outputStream().use { i.copyTo(it) } } }
        }
        val pdfTabela = conv(Amostras.csv(File(pasta, "Tabela.csv")), "pdf").single().copyTo(File(pasta, "Com tabela.pdf"), overwrite = true)
        val entradas = listOfNotNull(
            pdfTabela, Amostras.docx(File(pasta, "Memorial.docx")), Amostras.rtf(File(pasta, "Vistoria.rtf")),
            Amostras.fods(File(pasta, "Pesos.fods")), Amostras.texto(File(pasta, "Notas.md")), Amostras.csv(File(pasta, "Armaduras.csv")),
            Amostras.epub(File(pasta, "Manual.epub")), digitalizada(0f, "Foto").let { File(pasta, "Foto.jpg") },
            File(pasta, "Dados.json").apply { writeText("[{\"a\":1,\"b\":\"x\"}]") },
            File(pasta, "Pagina.html").apply { writeText("<h1>Oi</h1><p>Texto</p>") },
            File(pasta, "Fala.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\nOlá\n") }, dwg,
        )
        val falhas = mutableListOf<String>()
        // "-e so json,dwg" roda só essas origens: no emulador, as que passam pelo OCR levam horas
        val so = InstrumentationRegistry.getArguments().getString("so")?.split(',')
        for (e in entradas) for (f in Formatos.alvos(e.name)) {
            if (so != null && e.extension !in so) continue
            // DOCX feito à mão não tem tabela: XLSX é recusado com uma mensagem
            if (f.id == "xlsx" && e.extension in setOf("docx", "rtf")) continue
            val t = System.currentTimeMillis()
            try {
                val r = conv(e, f.id)
                if (r.any { it.extension != f.id }) falhas += "${e.name} → ${f.id}: extensão ${r.map { it.name }}"
            } catch (x: Throwable) { falhas += "${e.name} → ${f.id}: $x" }
            Log.i("Documentos", "yrrc conv ${e.extension} → ${f.id}: ${System.currentTimeMillis() - t} ms")
        }
        assertTrue(falhas.joinToString("\n"), falhas.isEmpty())
    }

    @Test fun pdfParaWordGuardaOTexto() = runBlocking {
        val pdf = Amostras.pdf(File(pasta, "Boletim.pdf"), 2)
        val docx = conv(pdf, "docx").single()
        val volta = conv(docx, "pdf").single()
        assertTrue(textoPdf(volta).contains("Boletim de sondagem"))
        val md = conv(pdf, "md").single().readText()
        assertTrue(md, Regex("(?m)^#+ .*Boletim de sondagem").containsMatchIn(md))
        assertTrue(md, md.contains("Concreto armado: fck 30 MPa"))
    }

    @Test fun markdownParaPdfTemAcentos() = runBlocking {
        val pdf = conv(Amostras.texto(File(pasta, "Obra.md")), "pdf").single()
        assertTrue(textoPdf(pdf).contains("Ação: conferir o cobrimento"))
    }

    @Test fun planilhaParaCsvUsaPontoEVirgula() = runBlocking {
        val csv = conv(Amostras.fods(File(pasta, "P.fods")), "csv").single().readText()
        assertTrue(csv, csv.contains("Bitola;Peso (kg/m)"))
        val v = conv(File(pasta, "P.fods"), "csv", OpcoesConv(separador = ',')).single().readText()
        assertTrue(v, v.contains("Bitola,Peso (kg/m)"))
    }

    @Test fun figuraDoPdfVaiParaOWord() = runBlocking {
        val jpg = Amostras.jpg(File(pasta, "Azul.jpg"), 900, 500, Color.rgb(20, 40, 200))
        val docx = conv(conv(jpg, "pdf").single(), "docx").single()
        java.util.zip.ZipFile(docx).use { z ->
            val e = z.entries().asSequence().single { it.name.startsWith("word/media/") }
            val b = z.getInputStream(e).use { BitmapFactory.decodeStream(it) }
            val c = b.getPixel(5, 5)
            assertTrue("cor ${Integer.toHexString(c)}", Color.blue(c) > 170 && Color.red(c) < 60)
            assertTrue("deitada", b.width > b.height)
        }
    }

    @Test fun pngTransparenteViraJpegBranco() = runBlocking {
        val png = File(pasta, "Transp.png")
        val b = android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888)
        png.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val c = BitmapFactory.decodeFile(conv(png, "jpg").single().path).getPixel(20, 20)
        assertTrue(Color.red(c) > 245 && Color.green(c) > 245 && Color.blue(c) > 245)
    }

    @Test fun arquivoEstragadoDaMensagem() = runBlocking {
        val f = File(pasta, "Ruim.docx").apply { writeText("isto não é um docx") }
        val m = runCatching { conv(f, "md") }.exceptionOrNull()?.let(Conversor::mensagem)
        assertEquals("O arquivo está danificado.", m)
    }

    @Test fun coresClarasDoDesenhoEscurecem() {
        val a = File(pasta, "c.dxf").apply { writeText("  0\nLAYER\n 62\n    -7\n  0\nLINE\n 62\n     2\n 10\n2\n  0\nEOF\n") }
        val b = File(pasta, "d.dxf")
        Dwg.coresParaPapel(a, b)
        val t = b.readText().lines().map { it.trim() }
        assertEquals("-250", t[3]); assertEquals("54", t[7]); assertEquals("2", t[9])
        assertFalse(t.contains("-7"))
    }

    // ---------- Reconhecimento de texto ----------

    /** Folha digitalizada: o texto só existe como pixels. [giro] em graus. */
    private suspend fun digitalizada(giro: Float, nome: String): File {
        val b = android.graphics.Bitmap.createBitmap(1240, 1754, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(Color.rgb(238, 236, 230))
        if (giro > 45) { c.translate(1240f, 0f); c.rotate(90f) } else c.rotate(giro, 620f, 877f)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 34) }
        p.textSize = 52f; c.drawText("Relatório de sondagem", 130f, 190f, p)
        p.textSize = 30f
        c.drawText("A fundação será executada em estacas hélice contínua,", 130f, 290f, p)
        c.drawText("com três furos de quinze metros de profundidade média.", 130f, 334f, p)
        listOf("Furo" to "Cota", "SP-01" to "12,50", "SP-02" to "13,75").forEachIndexed { i, (x, y) -> c.drawText(x, 130f, 450f + 50 * i, p); c.drawText(y, 560f, 450f + 50 * i, p) }
        val f = File(pasta, "$nome.jpg"); f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
        return conv(f, "pdf").single().copyTo(File(pasta, "$nome.pdf"), overwrite = true)
    }

    @Test fun digitalizacaoViraWordEditavel() = runBlocking {
        val t = System.currentTimeMillis()
        val md = conv(digitalizada(1.2f, "Torta"), "md").single().readText()
        Log.i("Documentos", "yrrc ocr ${System.currentTimeMillis() - t} ms\n$md")
        assertTrue(md, Regex("(?m)^#+ Relatório de sondagem").containsMatchIn(md))
        assertTrue(md, md.contains("fundação será executada em estacas hélice contínua"))
        assertTrue(md, md.contains("| SP-02 | 13,75 |"))
        val docx = conv(File(pasta, "Torta.pdf"), "docx").single()
        java.util.zip.ZipFile(docx).use { z -> assertTrue(z.entries().asSequence().none { it.name.startsWith("word/media/") }) }
        val semOcr = conv(File(pasta, "Torta.pdf"), "docx", OpcoesConv(ocr = false)).single()
        java.util.zip.ZipFile(semOcr).use { z -> assertTrue(z.entries().asSequence().any { it.name.startsWith("word/media/") }) }
    }

    @Test fun fotoViraTexto() = runBlocking {
        digitalizada(0f, "Foto de texto")
        val t = conv(File(pasta, "Foto de texto.jpg"), "txt").single().readText()
        assertTrue(t, t.contains("profundidade média"))
    }

    /** Sem nenhuma letra na foto, o conversor avisa em vez de entregar um arquivo vazio. */
    @Test fun fotoSemTextoAvisa() = runBlocking {
        val azul = Amostras.jpg(File(pasta, "Sem texto.jpg"), 800, 600, Color.BLUE)
        for ((alvo, aviso) in listOf("txt" to "texto", "xlsx" to "tabela")) {
            val e = runCatching { conv(azul, alvo) }.exceptionOrNull()
            assertTrue("$alvo: $e", e is IllegalStateException && e.message.orEmpty().contains(aviso))
        }
    }

    /** O texto invisível precisa cair em cima do texto da imagem, também com a página girada no PDF. */
    @Test fun pdfFicaPesquisavelNoLugarCerto() = runBlocking {
        for ((nome, giro, rot) in listOf(Triple("Reta", 0f, 0), Triple("Deitada", 90f, 0), Triple("Girada", 0f, 90))) {
            var f = digitalizada(giro, nome)
            if (rot != 0) f = File(pasta, "$nome r.pdf").also { s -> com.docs.yrrc.doc.Mu.run { com.docs.yrrc.doc.Ferramentas.organizar(f, listOf(0), mapOf(0 to rot), s, pasta) } }
            val s = File(pasta, "$nome com texto.pdf")
            val r = Conversor(ctx).pdfComTexto(f, s) { _, _ -> }
            assertEquals(nome, listOf(0), r.lidas)
            val d = DocAberto.abrir(s); d.preparar()
            val txt = d.textoPagina(0)
            assertTrue("$nome: $txt", txt.contains("fundação será executada"))
            val q = d.buscar("sondagem").single().quads.first()
            val pg = d.paginas[0]
            val cx = (q.ul_x + q.lr_x) / 2 / pg.largura; val cy = (q.ul_y + q.lr_y) / 2 / pg.altura
            // Na folha reta, "sondagem" tem o centro perto de 0,43 da largura e 0,10 da altura
            val (ex, ey) = when (nome) { "Reta" -> 0.43f to 0.10f; "Deitada" -> 0.86f to 0.305f; else -> 0.90f to 0.43f }
            Log.i("Documentos", "yrrc ocr $nome centro $cx $cy")
            assertEquals("$nome x", ex, cx, 0.05f)
            assertEquals("$nome y", ey, cy, 0.05f)
            d.fechar()
            // Já tem texto: não faz de novo
            assertEquals(nome, 0, Conversor(ctx).pdfComTexto(s, File(pasta, "x.pdf")) { _, _ -> }.semTexto)
        }
    }
}
