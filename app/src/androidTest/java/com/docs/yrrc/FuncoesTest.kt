// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.artifex.mupdf.fitz.Buffer
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.docs.yrrc.doc.DocAberto
import com.docs.yrrc.doc.Escrita
import com.docs.yrrc.doc.Escritor
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.Limpar
import com.docs.yrrc.doc.Limpeza
import com.docs.yrrc.doc.Mu
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Marca-d'água, cabeçalho, limpeza e o que mais mexe no PDF inteiro. */
@RunWith(AndroidJUnit4::class)
class FuncoesTest {
    private lateinit var pasta: File

    @Before fun preparar() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        pasta = File(ctx.cacheDir, "testes/${System.nanoTime()}").apply { mkdirs() }
    }

    /** Abre [f], muda com [bloco] e grava em outro arquivo. */
    private fun mudar(f: File, bloco: (PDFDocument) -> Unit): File = runBlocking {
        Mu.run {
            val s = File(pasta, "m_${System.nanoTime()}.pdf")
            val d = Document.openDocument(f.absolutePath) as PDFDocument
            try { bloco(d); d.save(s.absolutePath, "garbage=compact") } finally { d.destroy() }
            s
        }
    }

    private fun texto(f: File) = runBlocking { Mu.run { Ferramentas.paraTexto(f) } }

    private fun aberto(f: File): String = runBlocking {
        Mu.run {
            val s = File(pasta, "aberto_${System.nanoTime()}.pdf")
            val d = Document.openDocument(f.absolutePath) as PDFDocument
            try { d.save(s.absolutePath, "decompress,ascii") } finally { d.destroy() }
            s.readText(Charsets.ISO_8859_1)
        }
    }

    /** O texto alternativo também mora nas propriedades e nos desenhos reaproveitados que a página usa. */
    @Test fun tarjaLimpaOsRecursos() = runBlocking {
        val f = mudar(Amostras.pdf(File(pasta, "r.pdf"), 1)) { d ->
            val pg = d.findPage(0)
            val res = pg.getInheritable("Resources")
            res.put("Properties", d.newDictionary().apply { put("P0", d.newDictionary().apply { put("ActualText", d.newString("SEGREDO propriedade")) }) })
            val dentro = d.addStream("/Span<</ActualText(SEGREDO desenho)>>BDC EMC", d.newDictionary().apply {
                put("Type", d.newName("XObject")); put("Subtype", d.newName("Form")); put("BBox", Rect(0f, 0f, 10f, 10f))
                put("PieceInfo", d.newDictionary().apply { put("X", d.newString("SEGREDO programa")) })
            })
            res.put("XObject", d.newDictionary().apply { put("Fm0", dentro) })
            val c = pg.get("Contents")
            pg.put("Contents", d.newArray().apply { if (c.isArray) for (i in 0 until c.size()) push(c.get(i)) else push(c); push(d.addStream("/Span /P0 BDC EMC /Fm0 Do")) })
        }
        assertTrue(aberto(f).contains("SEGREDO"))
        val d = DocAberto.abrir(f); d.preparar()
        d.tarjar(0, Rect(40f, 108f, 400f, 130f))
        val s = File(pasta, "r_t.pdf"); d.salvarEm(s); d.fechar()
        val sobra = Regex("SEGREDO \\w+").findAll(aberto(s)).map { it.value }.toList()
        assertEquals("sobrou cópia do segredo", emptyList<String>(), sobra)
    }

    @Test fun cabecalhoERodape() = runBlocking {
        val base = Amostras.pdf(File(pasta, "c.pdf"), 3)
        for (giro in listOf(0, 90)) {
            val o = Escrita.Cabecalho(alto = listOf("Revisão 2 – “final”", "", "{data}"), pe = listOf("{arquivo}", "", "{página} de {total}"),
                pularCapa = true, data = "31/12/2026", arquivo = "Boletim")
            val f = mudar(base) { d -> for (i in 0 until 3) d.findPage(i).put("Rotate", giro); Escritor.escrever(d, o) }
            val d = DocAberto.abrir(f); d.preparar()
            assertFalse(d.textoPagina(0).contains("Revisão"))
            val t = d.textoPagina(1)
            for (x in listOf("Revisão 2 – “final”", "31/12/2026", "Boletim", "2 de 3", "cobrimento")) assertTrue("giro $giro: falta $x em $t", x in t)
            // O número fica embaixo e à direita de como a pessoa vê a página
            val q = d.buscar("3 de 3").last { it.pagina == 2 }.quads[0]
            val p = d.paginas[2]
            assertTrue("giro $giro ${q.ul_x} ${q.ul_y}", q.ul_x > p.largura * 0.8f && q.ul_y > p.altura * 0.92f)
            d.fechar()
        }
    }

    @Test fun marcaDAgua() = runBlocking {
        val base = Amostras.pdf(File(pasta, "m.pdf"), 2)
        val f = mudar(base) { Escritor.escrever(it, Escrita.Marca("CÓPIA", cor = floatArrayOf(1f, 0f, 0f), forca = 0.5f)) }
        assertEquals(2, Regex("CÓPIA").findAll(texto(f)).count().coerceAtMost(2))
        val d = DocAberto.abrir(f); d.preparar()
        val b = d.desenhar(1, 595, 0)
        var n = 0
        for (y in 300 until 540) for (x in 150 until 445) { val c = b.getPixel(x, y); if (Color.red(c) > 200 && Color.green(c) in 90..180) n++ }
        assertTrue("a marca não aparece: $n", n > 500)
        d.fechar()
        // Com imagem
        val png = java.io.ByteArrayOutputStream().also { o -> Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }.compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
        val g = mudar(base) { Escritor.escrever(it, Escrita.Marca("", png, inclinada = false, tamanho = 0.5f, forca = 1f)) }
        val e = DocAberto.abrir(g); e.preparar()
        val c = e.desenhar(0, 595, 0)
        assertEquals(Color.BLUE, c.getPixel(c.width / 2, c.height / 2))
        assertTrue(e.textoPagina(0).contains("Página 1 de 2"))
        e.fechar()
        assertTrue(Escritor.problema("Ação €").isNullOrEmpty())
        assertTrue(Escritor.problema("日本").orEmpty().contains("日"))
    }

    @Test fun limpaDadosOcultos() = runBlocking {
        val base = Amostras.pdf(File(pasta, "l.pdf"), 2)
        val foto = File(pasta, "f.jpg").also { Amostras.jpg(it, 60, 40, Color.GREEN) }.readBytes()
        // Um trecho Exif com o lugar da foto
        val exif = "Exif\u0000\u0000SEGREDO lugar".toByteArray(Charsets.ISO_8859_1)
        val comExif = foto.copyOfRange(0, 2) + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (exif.size + 2).toByte()) + exif + foto.copyOfRange(2, foto.size)
        val f = mudar(base) { d ->
            val p = d.loadPage(0) as PDFPage
            p.createAnnotation(PDFAnnotation.TYPE_HIGHLIGHT).apply { setQuadPoints(arrayOf(Quad(Rect(50f, 112f, 200f, 128f)))); setContents("SEGREDO nota"); update() }
            p.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT).apply { setRect(Rect(50f, 600f, 250f, 630f)); setDefaultAppearance("Helv", 12f, floatArrayOf(0f)); setContents("fica na folha"); setAuthor("SEGREDO autor"); update() }
            p.update(); p.destroy()
            d.addEmbeddedFile("SEGREDO.txt", "text/plain", Buffer().apply { writeBytes("SEGREDO anexo".toByteArray()) }, 0, 0, false).let { esp ->
                d.trailer.get("Root").put("Names", d.newDictionary().apply { put("EmbeddedFiles", d.newDictionary().apply { put("Names", d.newArray().apply { push(d.newString("a")); push(esp) }) }) })
            }
            d.trailer.get("Root").put("OpenAction", d.newDictionary().apply { put("S", d.newName("JavaScript")); put("JS", d.newString("SEGREDO script")) })
            d.trailer.put("Info", d.addObject(d.newDictionary().apply { put("Title", d.newString("SEGREDO titulo")); put("Author", d.newString("SEGREDO nome")) }))
            val img = com.artifex.mupdf.fitz.Image(File(pasta, "g.jpg").apply { writeBytes(comExif) }.absolutePath)
            d.findPage(1).getInheritable("Resources").put("XObject", d.newDictionary().apply { put("Im9", d.addImage(img)) })
        }
        assertTrue(aberto(f).contains("SEGREDO"))
        var frase = ""
        val s = mudar(f) { frase = Limpeza.limpar(it, Limpar()).frase() }
        assertEquals("Saiu: título, autor, dados da câmera de 1 foto, 1 comentário, 1 anexo e 1 script", frase)
        val sobra = Regex("SEGREDO \\w+").findAll(aberto(s) + s.readText(Charsets.ISO_8859_1)).map { it.value }.toList()
        assertEquals(emptyList<String>(), sobra)
        assertTrue(texto(s).contains("cobrimento"))
        val d = DocAberto.abrir(s); d.preparar()
        assertTrue("o texto posto na página tem de ficar", d.anotacaoEm(0, 100f, 615f) >= 0)
        d.fechar()
        // Sem nada escondido, diz isso
        mudar(s) { frase = Limpeza.limpar(it, Limpar()).frase() }
        assertEquals("Não havia nada escondido", frase)
    }

    /** Duplicar, pôr folha em branco e inserir de outro arquivo, sem perder as anotações nem o que já funcionava. */
    @Test fun montaComCopiasEInsercoes() = runBlocking {
        val a = mudar(Amostras.pdf(File(pasta, "a.pdf"), 3)) { d ->
            val p = d.loadPage(0) as PDFPage
            p.createAnnotation(PDFAnnotation.TYPE_HIGHLIGHT).apply { setQuadPoints(arrayOf(Quad(Rect(50f, 112f, 200f, 128f)))); setContents("nota da página"); update() }
            p.update(); p.destroy()
        }
        val b = Amostras.pdf(File(pasta, "b.pdf"), 2, "Memorial")
        val s = File(pasta, "montado.pdf")
        fun f(arq: Int, pag: Int, giro: Int = 0) = Ferramentas.Folha(arq, pag, giro)
        Mu.run { Ferramentas.montar(listOf(a, b), listOf(f(0, 2), f(0, 0), f(0, 0, 90), f(-1, 0), f(1, 1), f(0, 1)), s, pasta) }
        val d = DocAberto.abrir(s)
        assertEquals(6, d.preparar())
        assertTrue(d.textoPagina(0).contains("Página 3 de 3"))
        for (i in 1..2) assertTrue(d.textoPagina(i).contains("Página 1 de 3"))
        assertEquals("", d.textoPagina(3).trim())
        assertTrue(d.textoPagina(4).trimStart().startsWith("Memorial"))
        assertTrue(d.textoPagina(5).contains("Página 2 de 3"))
        // A cópia girou sozinha e a folha em branco tem o tamanho da vizinha como ela é vista
        assertEquals(595f, d.paginas[1].largura, 1f)
        assertEquals(842f, d.paginas[2].largura, 1f)
        assertEquals(842f, d.paginas[3].largura, 1f)
        // A anotação está nas duas, e apagar uma não apaga a outra
        assertEquals("nota da página", d.notaEm(1, 100f, 120f)?.second)
        d.apagarAnotacao(1, 0)
        assertEquals(null, d.notaEm(1, 100f, 120f))
        assertEquals("nota da página", d.notaEm(2, 842f - 120f, 100f)?.second)
        d.fechar()
        // O PDF montado precisa servir para as outras ferramentas
        val c = File(pasta, "comprimido.pdf")
        Mu.run { Ferramentas.comprimir(s, c, pasta) }
        DocAberto.abrir(c).let { assertEquals(6, it.preparar()); it.fechar() }
    }

    @Test fun sublinhaRiscaEAnota() = runBlocking {
        val d = DocAberto.abrir(Amostras.pdf(File(pasta, "n.pdf"), 1)); d.preparar()
        val t = d.letras(0)
        val i = t.letras.indices.first { k -> t.texto(k, minOf(k + 10, t.letras.size)) == "cobrimento" }
        val faixas = t.faixas(i, i + 10); val x = (faixas[0][0] + faixas[0][2]) / 2; val y = (faixas[0][1] + faixas[0][5]) / 2
        for (traco in com.docs.yrrc.doc.Traco.entries) {
            d.marcarFaixas(0, faixas, floatArrayOf(1f, 0f, 0f), traco, "conferir $traco")
            assertTrue("$traco", d.ehMarcacao(0, d.anotacaoEm(0, x, y)))
            assertEquals("conferir $traco", d.notaEm(0, x, y)?.second)
            d.desfazer()
            assertEquals(null, d.notaEm(0, x, y))
        }
        d.nota(0, 300f, 700f, "solta", floatArrayOf(1f, 0.8f, 0f))
        val n = d.notaEm(0, 310f, 710f)!!
        d.mudarNota(0, n.first, "solta e mudada")
        val s = File(pasta, "n_s.pdf"); d.salvarEm(s); d.fechar()
        val r = DocAberto.abrir(s); r.preparar()
        assertEquals("solta e mudada", r.notaEm(0, 310f, 710f)?.second)
        r.mudarNota(0, 0, "")
        assertEquals("nota vazia sai da página", -1, r.anotacaoEm(0, 310f, 710f))
        // Texto posto na página não abre como nota
        r.texto(0, 60f, 650f, "Conferir", floatArrayOf(0f, 0f, 0f))
        assertEquals(null, r.notaEm(0, 65f, 655f))
        r.fechar()
    }

    @Test fun comparaEMarca() = runBlocking {
        val a = Amostras.pdf(File(pasta, "a.pdf"), 2)
        val b = mudar(Amostras.pdf(File(pasta, "b.pdf"), 2, "Boletim de ensaio")) { d ->
            // Um retângulo novo na segunda página, longe do texto
            val c = d.findPage(1).get("Contents")
            d.findPage(1).put("Contents", d.newArray().apply { push(d.addStream("q")); if (c.isArray) for (i in 0 until c.size()) push(c.get(i)) else push(c); push(d.addStream("Q 0 g 300 100 80 40 re f")) })
        }
        val s = File(pasta, "mudancas.pdf")
        val igual = Mu.run { Ferramentas.comparar(a, a, s, pasta) }
        assertEquals(0, igual.mudancas.size)
        val r = Mu.run { Ferramentas.comparar(a, b, s, pasta) }
        assertEquals(listOf("sondagem" to "ensaio", "sondagem" to "ensaio"), r.mudancas.filter { it.tipo == com.docs.yrrc.doc.Mudou.TROCADO }.map { it.antes to it.agora })
        val des = r.mudancas.filter { it.tipo == com.docs.yrrc.doc.Mudou.DESENHO }
        assertEquals(1, des.size); assertEquals(1, des[0].pagina)
        val f = des[0].faixas[0].second
        assertTrue("${f.toList()}", f[0] in 285f..301f && f[1] in 690f..703f && f[6] in 379f..395f && f[7] in 741f..757f)
        val d = DocAberto.abrir(s); d.preparar()
        assertTrue(d.notaEm(0, d.buscar("ensaio")[0].quads[0].let { (it.ul_x + it.lr_x) / 2 }, 66f)?.second.orEmpty().contains("sondagem"))
        d.fechar()
    }

    @Test fun medePrendendoNasLinhas() = runBlocking {
        for (giro in listOf(0, 90)) {
            val d = DocAberto.abrir(mudar(Amostras.pdf(File(pasta, "p.pdf"), 1)) { it.findPage(0).put("Rotate", giro) }); d.preparar()
            // As linhas da tabela vão de 48 a 547 pontos: 499 no papel
            val l = d.linhas(0)
            assertTrue("${l.size}", l.any { maxOf(kotlin.math.abs(it[0] - it[2]), kotlin.math.abs(it[1] - it[3])) in 498f..500f })
            val m = com.docs.yrrc.doc.Medida(com.docs.yrrc.doc.TipoMedida.AREA, listOf(200f to 200f, 400f to 200f, 400f to 400f, 200f to 400f), 100f)
            d.medir(0, m)
            val b = d.desenhar(0, d.paginas[0].largura.toInt() * 3, 7)
            val e = b.width / d.paginas[0].largura
            // O contorno é azul e a etiqueta fica no centro
            fun azul(x: Float, y: Float) = (-2..2).any { k -> (-2..2).any { j -> b.getPixel((x * e).toInt() + k, (y * e).toInt() + j).let { Color.blue(it) > 150 && Color.red(it) < 90 } } }
            assertTrue("giro $giro", azul(250f, 200f) && azul(200f, 250f) && azul(300f, 294f))
            // Tocar na medida não abre uma nota, que apagaria o desenho dela ao salvar
            assertEquals(null, d.notaEm(0, 300f, 300f))
            assertTrue(d.anotacaoEm(0, 300f, 300f) >= 0)
            val s = File(pasta, "med_$giro.pdf"); d.salvarEm(s); d.fechar()
            assertTrue(aberto(s).let { "PolygonDimension" in it && "DocEscala 100" in it })
        }
    }
}
