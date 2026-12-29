// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Point
import com.docs.yrrc.doc.DocAberto
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.Mu
import com.docs.yrrc.ui.tools.lerIntervalos
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Testa o motor (MuPDF) e as ferramentas num aparelho de verdade. */
@RunWith(AndroidJUnit4::class)
class MotorTest {
    private lateinit var pasta: File

    @Before fun preparar() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        pasta = File(ctx.cacheDir, "testes/${System.nanoTime()}").apply { mkdirs() }
    }

    private fun paginas(f: File) = Mu.runBlockingCount(f)
    private fun anotacoes(f: File, pagina: Int): Int = runBlocking {
        Mu.run {
            val d = Document.openDocument(f.absolutePath) as PDFDocument
            try { (d.loadPage(pagina) as PDFPage).annotations?.size ?: 0 } finally { d.destroy() }
        }
    }

    @Test fun abreDesenhaEBusca() = runBlocking {
        val f = Amostras.pdf(File(pasta, "a.pdf"), 3)
        val d = DocAberto.abrir(f)
        assertFalse(d.precisaSenha())
        assertEquals(3, d.preparar())
        assertTrue(d.ehPdf)
        assertEquals(595f, d.paginas[0].largura, 1f)
        val b = d.desenhar(0, 600, 0)
        assertTrue("largura ${b.width}", kotlin.math.abs(b.width - 600) <= 2)
        // Sem diferenciar maiúsculas nem acentos
        assertEquals(3, d.buscar("pagina").size)
        assertEquals(3, d.buscar("CONCRETO").size)
        assertTrue(d.textoPagina(1).contains("Página 2 de 3"))
        d.fechar()
    }

    @Test fun anotaDesfazESalva() = runBlocking {
        val f = Amostras.pdf(File(pasta, "b.pdf"), 2)
        val d = DocAberto.abrir(f)
        d.preparar()
        // Marca-texto sobre a linha "Concreto armado" (y = 124 na página)
        assertTrue(d.marcar(0, Point(50f, 120f), Point(300f, 120f), floatArrayOf(1f, 0.84f, 0.29f)))
        d.tinta(0, listOf(listOf(Point(100f, 600f), Point(150f, 620f), Point(200f, 600f))), floatArrayOf(0.2f, 0.4f, 0.9f), 2.5f)
        d.texto(1, 60f, 650f, "Conferir NA", floatArrayOf(0.1f, 0.1f, 0.1f))
        assertTrue(d.alterado())
        assertTrue(d.podeDesfazer())
        d.desfazer() // tira o texto da página 2
        val salvo = File(pasta, "b_salvo.pdf")
        d.salvarEm(salvo)
        d.fechar()
        assertEquals(2, anotacoes(salvo, 0))
        assertEquals(0, anotacoes(salvo, 1))
        // Apagar
        val d2 = DocAberto.abrir(salvo); d2.preparar()
        val i = d2.anotacaoEm(0, 150f, 612f)
        assertTrue(i >= 0)
        d2.apagarAnotacao(0, i)
        val salvo2 = File(pasta, "b_salvo2.pdf")
        d2.salvarEm(salvo2); d2.fechar()
        assertEquals(1, anotacoes(salvo2, 0))
    }

    @Test fun ferramentasDePdf() = runBlocking {
        val a = Amostras.pdf(File(pasta, "a.pdf"), 3)
        val b = Amostras.pdf(File(pasta, "b.pdf"), 2, "Memorial")
        val img = Amostras.jpg(File(pasta, "foto.jpg"), 1200, 800, Color.rgb(59, 91, 169))

        val junto = File(pasta, "junto.pdf")
        Mu.run { Ferramentas.juntar(listOf(a, b, img), junto, pasta) }
        assertEquals(6, paginas(junto))

        val ext = File(pasta, "ext.pdf")
        Mu.run { Ferramentas.extrair(junto, lerIntervalos("5, 1-2", 6)!!, ext, pasta) }
        assertEquals(3, paginas(ext))
        assertTrue(Mu.run { Ferramentas.paraTexto(ext) }.trimStart().startsWith("Memorial"))

        val partes = Mu.run { Ferramentas.separar(a, File(pasta, "sep").apply { mkdirs() }, "a", pasta) }
        assertEquals(3, partes.size)
        partes.forEach { assertEquals(1, paginas(it)) }

        val org = File(pasta, "org.pdf")
        Mu.run { Ferramentas.organizar(a, listOf(2, 0), mapOf(0 to 90), org, pasta) }
        assertEquals(2, paginas(org))
        val rot = Mu.run {
            val d = Document.openDocument(org.absolutePath) as PDFDocument
            try { d.findPage(1).get("Rotate").asInteger() } finally { d.destroy() }
        }
        assertEquals(90, rot)
        assertTrue(Mu.run { Ferramentas.paraTexto(org) }.contains("Página 3 de 3"))

        val comp = File(pasta, "comp.pdf")
        Mu.run { Ferramentas.comprimir(junto, comp, pasta) }
        assertEquals(6, paginas(comp))
        assertTrue(comp.length() > 0)

        val img2 = Amostras.jpg(File(pasta, "foto2.jpg"), 600, 900, Color.rgb(140, 74, 116))
        val fotos = File(pasta, "fotos.pdf")
        Mu.run { Ferramentas.imagensParaPdf(listOf(img, img2), fotos, a4 = true) }
        assertEquals(2, paginas(fotos))

        assertNotNull(Mu.run { Ferramentas.miniatura(a, 200) })
    }

    /** Textos e fluxos do arquivo inteiro, abertos, para procurar o que não deveria mais estar lá. */
    private fun tudo(f: File): String = runBlocking {
        Mu.run {
            val limpo = File(pasta, "aberto_${System.nanoTime()}.pdf")
            val d = Document.openDocument(f.absolutePath) as PDFDocument
            try { d.save(limpo.absolutePath, "decompress,ascii") } finally { d.destroy() }
            limpo.readText(Charsets.ISO_8859_1) + Ferramentas.paraTexto(f)
        }
    }

    @Test fun tarjaApagaTudo() = runBlocking {
        val f = Amostras.pdf(File(pasta, "t.pdf"), 2)
        // Segredo também num comentário, num dado de outro programa, no texto alternativo e no título
        val cheio = File(pasta, "t_cheio.pdf")
        Mu.run {
            val x = Document.openDocument(f.absolutePath) as PDFDocument
            try {
                val p = x.loadPage(0) as PDFPage
                p.createAnnotation(com.artifex.mupdf.fitz.PDFAnnotation.TYPE_HIGHLIGHT).apply {
                    setQuadPoints(arrayOf(com.artifex.mupdf.fitz.Quad(com.artifex.mupdf.fitz.Rect(50f, 112f, 200f, 128f))))
                    setContents("SEGREDO comentario"); update()
                }
                p.update(); p.destroy()
                x.findPage(0).put("PieceInfo", x.newDictionary().apply { put("X", x.newString("SEGREDO programa")) })
                x.trailer.get("Root").put("StructTreeRoot", x.addObject(x.newDictionary().apply { put("Alt", x.newString("SEGREDO alt")) }))
                x.trailer.put("Info", x.addObject(x.newDictionary().apply { put("Title", x.newString("SEGREDO titulo")) }))
                x.save(cheio.absolutePath, "garbage=compact")
            } finally { x.destroy() }
        }
        assertTrue(tudo(cheio).contains("SEGREDO"))
        val d = DocAberto.abrir(cheio); d.preparar()
        assertTrue(d.textoPagina(0).contains("cobrimento"))
        d.tarjar(0, com.artifex.mupdf.fitz.Rect(40f, 108f, 400f, 130f))
        assertFalse(d.textoPagina(0).contains("cobrimento"))
        // O resto da página e as outras páginas ficam
        assertTrue(d.textoPagina(0).contains("Página 1 de 2"))
        assertTrue(d.textoPagina(1).contains("cobrimento"))
        val b = d.desenhar(0, 595, 1)
        assertEquals(Color.BLACK, b.getPixel(200 * b.width / 595, 120 * b.width / 595))
        d.desfazer()
        assertTrue(d.textoPagina(0).contains("cobrimento"))
        d.tarjar(0, com.artifex.mupdf.fitz.Rect(40f, 108f, 400f, 130f))
        val s = File(pasta, "t_tarjado.pdf")
        d.salvarEm(s); d.fechar()
        val t = tudo(s)
        assertFalse("sobrou cópia do segredo", t.contains("SEGREDO"))
        assertEquals("só a página 2 guarda a linha", 1, Regex("cobrimento").findAll(Mu.run { Ferramentas.paraTexto(s) }).count())
        assertEquals(0, anotacoes(s, 0))
    }

    /** Uma cópia de [f] com a primeira página girada. */
    private suspend fun girada(f: File, giro: Int): File = Mu.run {
        val s = File(pasta, "g_$giro.pdf")
        val x = Document.openDocument(f.absolutePath) as PDFDocument
        try { x.findPage(0).put("Rotate", x.newInteger(giro)); x.save(s.absolutePath, "garbage=compact") } finally { x.destroy() }
        s
    }

    @Test fun selecionaEMarcaTexto() = runBlocking {
        val f = Amostras.pdf(File(pasta, "sel.pdf"), 1)
        for (giro in listOf(0, 90)) {
            val d = DocAberto.abrir(girada(f, giro)); d.preparar()
            val t = d.letras(0)
            val tudo = t.texto(0, t.letras.size)
            assertTrue(tudo, "cobrimento" in tudo)
            // Segurar no meio da palavra pega a palavra inteira, também com a página de lado
            val i = tudo.indexOf("cobrimento")
            val pos = t.letras.indices.first { k -> t.texto(k, minOf(k + 10, t.letras.size)) == "cobrimento" }
            assertTrue(i >= 0)
            val q = t.letras[pos + 5].cantos
            val r = t.palavra((q[0] + q[6]) / 2, (q[1] + q[7]) / 2)!!
            assertEquals("cobrimento", t.texto(r.first, r.last + 1))
            val faixas = t.faixas(r.first, r.last + 1)
            assertEquals(1, faixas.size)
            d.marcarFaixas(0, faixas, floatArrayOf(1f, 0.85f, 0f))
            val m = d.anotacaoEm(0, (q[0] + q[6]) / 2, (q[1] + q[7]) / 2)
            assertTrue("giro $giro", m >= 0 && d.ehMarcacao(0, m))
            d.desfazer()
            assertEquals(-1, d.anotacaoEm(0, (q[0] + q[6]) / 2, (q[1] + q[7]) / 2))
            d.fechar()
        }
    }

    @Test fun assinaturaETextoEmPaginaGirada() = runBlocking {
        val f = Amostras.pdf(File(pasta, "ass.pdf"), 1)
        // Metade esquerda vermelha e metade direita azul; o alto é transparente
        val img = android.graphics.Bitmap.createBitmap(80, 40, android.graphics.Bitmap.Config.ARGB_8888)
        for (y in 20 until 40) for (x in 0 until 80) img.setPixel(x, y, if (x < 40) Color.RED else Color.BLUE)
        for (giro in listOf(0, 90, 180, 270)) {
            val d = DocAberto.abrir(girada(f, giro)); d.preparar()
            val w = d.paginas[0].largura; val h = d.paginas[0].altura
            val x = w / 2 - 80; val y = h / 2
            val antes = d.desenhar(0, w.toInt(), 0)
            d.imagem(0, img, com.artifex.mupdf.fitz.Rect(x, y, x + 160, y + 80))
            val b = d.desenhar(0, w.toInt(), 1); val e = b.width / w
            fun cor(px: Float, py: Float) = b.getPixel((px * e).toInt(), (py * e).toInt())
            assertEquals("esquerda, giro $giro", Color.RED, cor(x + 40, y + 60))
            assertEquals("direita, giro $giro", Color.BLUE, cor(x + 120, y + 60))
            assertEquals("alto, giro $giro", antes.getPixel(((x + 40) * e).toInt(), ((y + 20) * e).toInt()), cor(x + 40, y + 20))
            d.desfazer()
            // O texto escrito na página também tem de sair em pé: mais largo do que alto
            d.texto(0, x, y, "HHHHHHHHHHHH", floatArrayOf(1f, 0f, 0f))
            val t = d.desenhar(0, w.toInt(), 2)
            var x0 = t.width; var x1 = 0; var y0 = t.height; var y1 = 0
            for (py in 0 until t.height) for (px in 0 until t.width) {
                val c = t.getPixel(px, py)
                if (Color.red(c) > 180 && Color.green(c) < 90 && Color.blue(c) < 90) { x0 = minOf(x0, px); x1 = maxOf(x1, px); y0 = minOf(y0, py); y1 = maxOf(y1, py) }
            }
            assertTrue("texto de lado, giro $giro: ${x1 - x0} x ${y1 - y0}", x1 - x0 > 3 * (y1 - y0) && y1 > y0)
            d.fechar()
        }
    }

    @Test fun senhaPoeETira() = runBlocking {
        val f = Amostras.pdf(File(pasta, "s.pdf"), 2)
        for (senha in listOf("simples", "com,vírgula=e \"aspas\"", "ação ç€")) {
            val p = File(pasta, "s_p.pdf"); val l = File(pasta, "s_l.pdf")
            Mu.run { Ferramentas.porSenha(f, senha, p) }
            assertTrue(Mu.run { Ferramentas.temSenha(p) })
            assertFalse(Mu.run { Ferramentas.tirarSenha(p, "errada", l) })
            assertTrue(Mu.run { Ferramentas.tirarSenha(p, senha, l) })
            assertFalse(Mu.run { Ferramentas.temSenha(l) })
            assertTrue(Mu.run { Ferramentas.paraTexto(l) }.contains("cobrimento"))
        }
        // Editar e salvar um arquivo com senha mantém a senha
        val p = File(pasta, "s_p2.pdf"); Mu.run { Ferramentas.porSenha(f, "abc", p) }
        val d = DocAberto.abrir(p); assertTrue(d.precisaSenha()); assertFalse(d.senha("x")); assertTrue(d.senha("abc")); d.preparar()
        d.texto(0, 60f, 650f, "Nota", floatArrayOf(0f, 0f, 0f))
        val s = File(pasta, "s_e.pdf"); d.salvarEm(s)
        assertTrue(Mu.run { Ferramentas.temSenha(s) })
        // Para imprimir sai uma cópia sem senha, com o que foi escrito, e o documento aberto continua protegido
        val i = File(pasta, "s_i.pdf"); d.salvarEm(i, semSenha = true)
        assertFalse(Mu.run { Ferramentas.temSenha(i) }); assertTrue(Mu.run { Ferramentas.paraTexto(i) }.contains("cobrimento"))
        d.salvarEm(s); d.fechar(); assertTrue(Mu.run { Ferramentas.temSenha(s) })
        // As outras ferramentas explicam o que fazer
        val e = runCatching { Mu.run { Ferramentas.contarPaginas(p) } }.exceptionOrNull()
        assertTrue("$e", e?.message.orEmpty().contains("senha"))
    }

    @Test fun livroEpub() = runBlocking {
        val f = Amostras.epub(File(pasta, "livro.epub"))
        val d = DocAberto.abrir(f)
        val n = d.preparar()
        assertTrue("páginas: $n", n >= 2)
        assertFalse(d.ehPdf)
        assertTrue(d.sumario().any { it.titulo == "Estruturas" })
        val pdf = File(pasta, "livro.pdf")
        d.converterParaPdf(pdf)
        d.fechar()
        assertEquals(n, paginas(pdf))
    }

    @Test fun intervalos() {
        assertEquals(listOf(0, 1, 2, 4), lerIntervalos("1-3, 5", 5))
        assertEquals(listOf(4, 3), lerIntervalos("5-4", 5))
        assertEquals(null, lerIntervalos("0", 5))
        assertEquals(null, lerIntervalos("7", 5))
        assertEquals(null, lerIntervalos("abc", 5))
    }
}

private fun Mu.runBlockingCount(f: File): Int = runBlocking { run { Ferramentas.contarPaginas(f) } }
