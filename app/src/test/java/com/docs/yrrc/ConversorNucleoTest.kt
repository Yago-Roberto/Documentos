// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.conv.Alinhar
import com.docs.yrrc.conv.Dados
import com.docs.yrrc.conv.Doc
import com.docs.yrrc.conv.Folha
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.conv.GravarDocx
import com.docs.yrrc.conv.GravarEpub
import com.docs.yrrc.conv.GravarHtml
import com.docs.yrrc.conv.GravarTexto
import com.docs.yrrc.conv.Legendas
import com.docs.yrrc.conv.LerDocx
import com.docs.yrrc.conv.LerEpub
import com.docs.yrrc.conv.LerHtml
import com.docs.yrrc.conv.LerMarkdown
import com.docs.yrrc.conv.Letra
import com.docs.yrrc.conv.LinhaPag
import com.docs.yrrc.conv.Lista
import com.docs.yrrc.conv.PaginaLida
import com.docs.yrrc.conv.PaginasParaDoc
import com.docs.yrrc.conv.Paragrafo
import com.docs.yrrc.conv.Tabela
import com.docs.yrrc.conv.decodificarTexto
import com.docs.yrrc.data.quandoFoi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar

/** Núcleo do conversor: leitura, escrita e reconstrução de páginas, sem depender do Android. */
class ConversorNucleoTest {
    private val md = """
        # Memorial

        Texto com **negrito**, *itálico*, ~~riscado~~, `código` e [link](https://exemplo.com/a_b).

        - Um
        - Dois
          - Dentro

        1. Primeiro
        2. Segundo

        | Item | Peso (kg) |
        |---|---|
        | Aço | 1.234,56 |
        | Cimento | 50 |

        > Citação

        ```
        a < b && c
        ```
    """.trimIndent()

    private fun temp(n: String) = File.createTempFile("conv", n).apply { deleteOnExit() }
    private fun Doc.pars() = blocos.filterIsInstance<Paragrafo>()

    private fun conferir(d: Doc, onde: String) {
        val p = d.pars()
        assertEquals(onde, 1, p.first { it.texto == "Memorial" }.nivel)
        val t = p.first { it.texto.startsWith("Texto com") }.trechos
        assertTrue(onde, t.any { it.negrito && it.texto == "negrito" })
        assertTrue(onde, t.any { it.italico && it.texto == "itálico" })
        assertTrue(onde, t.any { it.riscado && it.texto == "riscado" })
        assertEquals(onde, "https://exemplo.com/a_b", t.first { it.texto == "link" }.link)
        assertEquals(onde, Lista.MARCADOR, p.first { it.texto == "Um" }.lista)
        assertEquals(onde, 1, p.first { it.texto == "Dentro" }.recuo)
        assertEquals(onde, Lista.NUMERO, p.first { it.texto == "Segundo" }.lista)
        assertEquals(onde, listOf(listOf("Item", "Peso (kg)"), listOf("Aço", "1.234,56"), listOf("Cimento", "50")), d.blocos.filterIsInstance<Tabela>().single().textos())
        assertTrue(onde, p.any { it.texto.trim() == "a < b && c" })
    }

    @Test fun markdownPassaPorTodosOsFormatosSemPerder() {
        val d = LerMarkdown.ler(md)
        conferir(d, "md")
        val docx = temp(".docx"); GravarDocx.gravar(d, docx); conferir(LerDocx.ler(docx), "docx")
        val html = temp(".html"); GravarHtml.gravar(d, html); conferir(LerHtml.ler(html.readText()), "html")
        val epub = temp(".epub"); GravarEpub.gravar(d, epub); conferir(LerEpub.ler(epub), "epub")
        conferir(LerMarkdown.ler(GravarTexto.markdown(d)), "md de novo")
    }

    @Test fun htmlComEntidadesEScript() {
        val d = LerHtml.ler("<p>Fun&ccedil;&atilde;o &lt;b&gt; &#8364; &amp;amp;</p><script>var a = '<p>não</p>';</script><p style='text-align:center'>Meio</p>")
        assertEquals("Função <b> € &amp;", d.pars()[0].texto)
        assertEquals(Alinhar.CENTRO, d.pars()[1].alinhar)
        assertEquals(2, d.blocos.size)
    }

    @Test fun csvEscolheSeparadorEVoltaIgual() {
        val t = "Elemento;Seção;Nota\nV1;15x40;\"3 ø10; com \"\"gancho\"\"\"\nV2;12,5;\n"
        assertEquals(';', Dados.separador(t))
        val l = Dados.lerCsv(t)
        assertEquals("3 ø10; com \"gancho\"", l[1][2])
        assertEquals(l, Dados.lerCsv(Dados.gravarCsv(l, ','), ','))
    }

    @Test fun jsonParaTabelaEVolta() {
        val l = Dados.lerJson("""{"total":1,"itens":[{"nome":"Aço \"CA-50\"","peso":0.617,"dim":{"d":10}},{"nome":"Fio","ok":true}]}""")
        assertEquals(listOf("nome", "peso", "dim.d", "ok"), l[0])
        assertEquals(listOf("Aço \"CA-50\"", "0.617", "10", ""), l[1])
        assertEquals(l, Dados.lerJson(Dados.gravarJson(l)))
        assertThrows(IllegalArgumentException::class.java) { Dados.lerJson("{\"a\": }") }
    }

    @Test fun numerosEmPortuguesSemEstragarCodigos() {
        assertEquals("1234.56", Dados.numero("1.234,56"))
        assertEquals("1234.56", Dados.numero("1,234.56"))
        assertEquals("-0.5", Dados.numero("-0,5"))
        for (s in listOf("007", "01310-100", "12/03/2024", "11 99999-0000", "1.2.3", "12345678901234567", "")) assertNull(s, Dados.numero(s))
    }

    @Test fun xlsxTemNomesDePlanilhaValidos() {
        val f = temp(".xlsx")
        Dados.gravarXlsx(listOf(Folha("a/b", listOf(listOf("x"), listOf("1,5"))), Folha("a b", listOf(listOf("<&>")))), f)
        java.util.zip.ZipFile(f).use { z ->
            fun t(n: String) = z.getInputStream(z.getEntry(n)).reader().readText()
            assertTrue(t("xl/workbook.xml").contains("name=\"a b\"") && t("xl/workbook.xml").contains("name=\"a b 2\""))
            assertTrue(t("xl/worksheets/sheet1.xml").contains("<v>1.5</v>"))
            assertTrue(t("xl/worksheets/sheet2.xml").contains("&lt;&amp;&gt;"))
        }
        assertEquals("AA", Dados.coluna(26))
    }

    @Test fun legendas() {
        val srt = "1\n00:00:01,500 --> 00:00:03,000\nOlá\n\n2\n00:01:00,000 --> 00:01:02,000\n<i>Fim</i>\n"
        val vtt = Legendas.paraVtt(srt)
        assertTrue(vtt.startsWith("WEBVTT\n\n00:00:01.500 --> 00:00:03.000\nOlá"))
        assertEquals(srt, Legendas.paraSrt(vtt))
        assertEquals("Olá\nFim\n", Legendas.paraTexto(srt))
    }

    // ---------- Páginas de PDF ----------

    private fun linha(t: String, x: Float, y: Float, tam: Float = 11f, negrito: Boolean = false): LinhaPag {
        val w = tam * 0.5f
        return LinhaPag(t.mapIndexed { i, c -> Letra(c.code, x + i * w, y, x + (i + 1) * w, y + tam * 1.2f, tam, negrito, false, false, 0) })
    }

    @Test fun pdfViraTituloParagrafoListaETabela() {
        val cheia = "Esta linha ocupa toda a largura do texto da página para continuar em constru-"
        val p = PaginaLida(595f, 842f, listOf(
            linha("Boletim de sondagem", 60f, 60f, 20f, true),
            linha(cheia, 60f, 110f), linha("ção na linha de baixo.", 60f, 124f),
            linha("• Primeiro item", 60f, 160f), linha("• Segundo item", 60f, 176f),
            linha("Prof.", 60f, 220f, negrito = true), linha("SPT", 200f, 220f, negrito = true), linha("Solo", 300f, 220f, negrito = true),
            linha("1,00", 60f, 236f), linha("4", 200f, 236f), linha("Argila", 300f, 236f),
            linha("2,00", 60f, 252f), linha("9", 200f, 252f), linha("Areia", 300f, 252f),
        ), emptyList())
        val d = PaginasParaDoc.montar(listOf(p))
        assertEquals(1, d.pars()[0].nivel)
        assertTrue(d.pars()[1].texto, d.pars()[1].texto.endsWith("construção na linha de baixo."))
        assertEquals(listOf("Primeiro item", "Segundo item"), d.pars().filter { it.lista == Lista.MARCADOR }.map { it.texto })
        val t = d.blocos.filterIsInstance<Tabela>().single()
        assertTrue(t.cabecalho)
        assertEquals(listOf("2,00", "9", "Areia"), t.textos()[2])
    }

    @Test fun cabecalhoRepetidoSai() {
        val ps = (1..5).map { n -> PaginaLida(595f, 842f, listOf(linha("Empresa X", 60f, 30f), linha("Conteúdo único $n da página.", 60f, 300f), linha("Página $n", 500f, 800f)), emptyList()) }
        val t = GravarTexto.puro(PaginasParaDoc.montar(ps))
        assertFalse(t.contains("Empresa X")); assertFalse(t.contains("Página 1"))
        assertTrue(t.contains("Conteúdo único 5"))
    }

    @Test fun tituloDeCadaPaginaFica() {
        val ps = (1..4).map { n -> PaginaLida(595f, 842f, listOf(linha("Boletim SP-0$n", 60f, 30f, 18f, true), linha("Conteúdo único $n da página.", 60f, 300f)), emptyList()) }
        val d = PaginasParaDoc.montar(ps)
        assertEquals(listOf("Boletim SP-01", "Boletim SP-02", "Boletim SP-03", "Boletim SP-04"), d.pars().filter { it.nivel == 1 }.map { it.texto })
        val iguais = ps.map { PaginaLida(595f, 842f, listOf(linha("Memorial", 60f, 30f, 18f, true)) + it.linhas.drop(1), emptyList()) }
        assertEquals(1, PaginasParaDoc.montar(iguais).pars().count { it.texto == "Memorial" })
    }

    // ---------- Outros ----------

    @Test fun todoAlvoExisteENuncaEhOProprioFormato() {
        for (n in listOf("a.pdf", "a.docx", "a.doc", "a.xlsx", "a.pptx", "a.jpeg", "a.HEIC", "a.md", "a.htm", "a.csv", "a.json", "a.epub", "a.cbz", "a.dwg", "a.dxf", "a.srt", "a.svg")) {
            val l = Formatos.alvos(n)
            assertTrue(n, l.isNotEmpty())
            assertFalse(n, l.any { it.id == Formatos.extensao(n) })
        }
        assertTrue(Formatos.alvos("a.jpeg").none { it.id == "jpg" })
        assertEquals(listOf("pdf"), Formatos.alvosComuns(listOf("a.pptx", "a.md")).map { it.id })
        assertTrue(Formatos.alvos("a.xyz").isEmpty())
    }

    @Test fun cadaFormatoTemUmIconeSoSeu() {
        val icones = Formatos.todos.map { com.docs.yrrc.ui.conversor.iconeDo(it.id) }
        assertEquals(icones.size, icones.toSet().size)
    }

    @Test fun siglaJuntaAsVariacoes() {
        assertEquals(listOf("jpg", "html", "md", "tif", "pdf", ""), listOf("a.JPEG", "a.htm", "a.markdown", "a.tiff", "a.b.PDF", "sem").map(Formatos::sigla))
    }

    @Test fun textoAntigoDoWindows() = assertEquals("ação", decodificarTexto("ação".toByteArray(charset("windows-1252"))))

    @Test fun datasEmPortugues() {
        val agora = Calendar.getInstance().apply { set(2026, 5, 15, 14, 0, 0) }.timeInMillis
        assertEquals("Agora", quandoFoi(agora - 5_000, agora))
        assertEquals("Há 5 min", quandoFoi(agora - 300_000, agora))
        assertEquals("Hoje, 12:00", quandoFoi(agora - 7_200_000, agora))
        assertEquals("Ontem, 14:00", quandoFoi(agora - 86_400_000, agora))
        assertEquals("", quandoFoi(0, agora))
    }
}
