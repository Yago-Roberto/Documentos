// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.doc.Comparar
import com.docs.yrrc.doc.Letra
import com.docs.yrrc.doc.LinhaTexto
import com.docs.yrrc.doc.Medida
import com.docs.yrrc.doc.Medidor
import com.docs.yrrc.doc.Mudou
import com.docs.yrrc.doc.TextoDaPagina
import com.docs.yrrc.doc.TipoMedida
import com.docs.yrrc.doc.VersaoLida
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Comparação de versões e contas das medidas, sem aparelho. */
class CompararTest {
    /** Uma página com uma linha de texto a cada 20 pontos; "@y texto" escolhe a altura. Cada letra tem 6 pontos. */
    private fun pagina(vararg l: String): TextoDaPagina {
        val letras = ArrayList<Letra>(); val linhas = ArrayList<LinhaTexto>()
        l.forEachIndexed { n, cru ->
            val y = if (cru[0] == '@') cru.drop(1).substringBefore(' ').toFloat() else 120f + n * 20
            val t = if (cru[0] == '@') cru.substringAfter(' ') else cru
            val ini = letras.size
            t.forEachIndexed { i, c -> val x = 50f + i * 6; letras += Letra(c.code, floatArrayOf(x, y, x + 6, y, x, y + 10, x + 6, y + 10)) }
            linhas += LinhaTexto(ini, letras.size, 1f, 0f, n)
        }
        return TextoDaPagina(letras, linhas)
    }

    private fun versao(vararg p: TextoDaPagina) = VersaoLida(p.toList(), p.map { 595f to 842f })
    private fun Comparar.Resultado.lista() = mudancas.map { Triple(it.tipo, it.antes, it.agora) }

    @Test fun achaAsMudancas() {
        val a = versao(pagina("O prazo de entrega é de 30 dias corridos", "O valor total da obra é fixo", "Sem multa por atraso na entrega"))
        assertTrue(Comparar.texto(a, a).mudancas.isEmpty())
        val b = versao(pagina("O prazo de entrega é de 45 dias corridos", "O valor total da obra é fixo e irreajustável", "Sem multa na entrega"))
        val r = Comparar.texto(a, b)
        assertEquals(listOf(Triple(Mudou.TROCADO, "30", "45"), Triple(Mudou.ACRESCENTADO, "", "e irreajustável"), Triple(Mudou.REMOVIDO, "por atraso", "")), r.lista())
        // A troca está em cima do "45", e o que saiu tem uma faixa sem largura depois de "multa"
        assertEquals(50f + 24 * 6, r.mudancas[0].faixas[0].second[0], 0.1f)
        val f = r.mudancas[2].faixas[0].second
        assertEquals(50f + 9 * 6, f[0], 0.1f); assertEquals(f[0], f[2], 0f)
    }

    @Test fun trocaNaoSaiEmPedacos() {
        val a = versao(pagina("Fica eleito o foro de Campinas"))
        val b = versao(pagina("Fica eleito o tribunal de Santos"))
        assertEquals(listOf(Triple(Mudou.TROCADO, "foro de Campinas", "tribunal de Santos")), Comparar.texto(a, b).lista())
    }

    @Test fun numeroDaPaginaNaoEhMudanca() {
        fun v(total: Int, extra: String?) = versao(*(1..total).map { k -> pagina("@20 Contrato 12", "Cláusula $k trata do assunto x$k" + (if (k == 2 && extra != null) " $extra" else ""), "@810 Página $k") }.toTypedArray())
        assertEquals(listOf(Triple(Mudou.ACRESCENTADO, "", "novo")), Comparar.texto(v(4, null), v(4, "novo")).lista())
        // O texto que passa para a página seguinte não é mudança, e a página é dada como corrida
        val a = versao(pagina("um dois três", "quatro cinco seis", "sete oito nove"), pagina("dez onze doze"))
        val b = versao(pagina("um dois três", "quatro cinco seis"), pagina("sete oito nove", "dez onze doze"))
        val r = Comparar.texto(a, b)
        assertTrue(r.mudancas.isEmpty()); assertEquals(listOf(1), r.correram)
    }

    @Test fun palavraCortadaNoFimDaLinha() {
        val a = versao(pagina("A armadura do pilar", "fica no centro"))
        val b = versao(pagina("A arma-", "dura do pilar fica no centro"))
        assertTrue(Comparar.texto(a, b).mudancas.isEmpty())
    }

    @Test fun desenhos() {
        val w = 200; val h = 100
        val a = IntArray(w * h) { -1 }; val b = a.copyOf()
        for (y in 40 until 50) for (x in 80 until 100) b[y * w + x] = 0xFF000000.toInt()
        val r = Comparar.diferentes(a, b, w, h, emptyList())
        assertEquals(1, r.size)
        assertTrue(r[0].toList().toString(), r[0][0] <= 80 && r[0][1] <= 40 && r[0][2] >= 100 && r[0][3] >= 50 && r[0][2] < 120)
        assertTrue(Comparar.diferentes(a, b, w, h, listOf(floatArrayOf(70f, 30f, 110f, 60f))).isEmpty())
    }

    @Test fun contasDaMedida() {
        // 72 pontos são uma polegada: 25,4 mm no papel e 1,27 m em 1:50
        val d = Medida(TipoMedida.DISTANCIA, listOf(0f to 0f, 72f to 0f), 50f)
        assertEquals("1,27 m", d.valor)
        assertEquals("2,5 cm", d.copy(escala = 1f).valor)
        val q = Medida(TipoMedida.AREA, listOf(500f to 500f, 572f to 500f, 572f to 572f, 500f to 572f), 50f)
        assertEquals("1,61 m²", q.valor)
        assertEquals(5.08, q.comprimento, 0.001)
        assertEquals(536f to 536f, q.lugarDoValor)
        assertEquals("1:50", Medida.escalaEscrita(50f)); assertEquals("1:47,3", Medida.escalaEscrita(47.3f)); assertEquals("1:100", Medida.escalaEscrita(100f))
        assertEquals(47.3f, Medida.lerNumero("1:47,3")!!, 0f); assertNull(Medida.lerNumero("0")); assertNull(Medida.lerNumero("abc"))
        val linhas = listOf(floatArrayOf(0f, 0f, 100f, 0f), floatArrayOf(100f, 0f, 100f, 80f))
        assertEquals(100f to 0f, Medidor.prender(linhas, 97f, 4f, 10f))
        assertEquals(50f to 0f, Medidor.prender(linhas, 50f, 6f, 10f))
        assertNull(Medidor.prender(linhas, 50f, 40f, 10f))
    }
}
