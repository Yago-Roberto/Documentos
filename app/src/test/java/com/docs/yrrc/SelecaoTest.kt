// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.doc.Assinatura
import com.docs.yrrc.doc.Letra
import com.docs.yrrc.doc.LinhaTexto
import com.docs.yrrc.doc.Selecao
import com.docs.yrrc.doc.TextoDaPagina
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelecaoTest {
    /** Letras de 10 x 12 pontos, linhas a cada 20, começando em (100, 100). */
    private fun pagina(vararg linhas: String): TextoDaPagina {
        val l = ArrayList<Letra>(); val r = ArrayList<LinhaTexto>()
        linhas.forEachIndexed { n, t ->
            val ini = l.size
            t.forEachIndexed { k, c ->
                val x = 100f + 10 * k; val y = 100f + 20 * n
                l += Letra(c.code, floatArrayOf(x, y, x + 10, y, x, y + 12, x + 10, y + 12))
            }
            r += LinhaTexto(ini, l.size, 1f, 0f)
        }
        return TextoDaPagina(l, r)
    }

    private fun TextoDaPagina.palavraEm(x: Float, y: Float) = palavra(x, y)?.let { texto(it.first, it.last + 1) }

    @Test fun palavras() {
        val p = pagina("O guarda-corpo tem 3,50 m.", "fck: 30 MPa; ver nome@obra.com, ok")
        assertEquals("O", p.palavraEm(103f, 105f))
        assertEquals("guarda-corpo", p.palavraEm(155f, 105f))
        assertEquals("3,50", p.palavraEm(305f, 105f))
        assertEquals("m", p.palavraEm(343f, 105f)) // o ponto final não entra
        assertEquals("fck", p.palavraEm(112f, 125f))
        assertEquals("nome@obra.com", p.palavraEm(300f, 125f))
        // Um pouco fora ainda vale, para o dedo; longe do texto, não
        assertEquals("O", p.palavraEm(96f, 97f))
        assertNull(p.palavra(100f, 300f))
        assertNull(TextoDaPagina(emptyList(), emptyList()).palavra(1f, 1f))
        assertEquals(-1, TextoDaPagina(emptyList(), emptyList()).posicao(1f, 1f))
    }

    @Test fun posicoesEPontas() {
        val p = pagina("abcd", "efgh")
        assertEquals(0, p.posicao(90f, 105f)); assertEquals(1, p.posicao(108f, 105f)); assertEquals(4, p.posicao(300f, 105f))
        assertEquals(6, p.posicao(121f, 126f))
        val s = Selecao(0, p, 1, 3)
        assertEquals("bc", s.conteudo)
        assertEquals("bcd ef", s.comPonta(1, 6).conteudo)
        // A ponta passa da outra e as duas trocam de lugar; em cima da outra, nada muda
        assertEquals("a", s.comPonta(1, 0).conteudo)
        assertEquals(s, s.comPonta(1, 1)); assertEquals(s, s.comPonta(1, -1))
    }

    @Test fun copiaComoParagrafo() {
        fun copia(vararg l: String) = pagina(*l).let { it.texto(0, it.letras.size) }
        // Quebra porque a folha acabou: some. Quebra porque a pessoa quis: fica
        assertEquals("O concreto da viga tem trinta megapascal de fck.\nOutra coisa aqui", copia("O concreto da viga tem", "trinta megapascal de", "fck.", "Outra coisa aqui"))
        assertEquals("Rua A\nCidade B\nPais C de nome bem longo", copia("Rua A", "Cidade B", "Pais C de nome bem longo"))
        // Hífen de fim de linha
        assertEquals("a armadura fica", copia("a arma-", "dura fica"))
        assertEquals("o guarda-corpo e o guarda-corpo", copia("o guarda-corpo e o guarda-", "corpo"))
        assertEquals("para fazê-lo", copia("para fazê-", "lo"))
        assertEquals("a soft", copia("a so\u00AD", "ft"))
        assertEquals("• um\n• dois itens", copia("• um", "• dois itens"))
    }

    @Test fun juntaLinhasQueVieramSoltas() {
        // Entrelinha larga: cada linha vem num bloco. O passo maior separa os parágrafos
        val l = ArrayList<Letra>(); val r = ArrayList<LinhaTexto>()
        listOf("primeira linha do" to 100f, "paragrafo termina" to 120f, "aqui neste ponto." to 140f, "Outro paragrafo o" to 164f, "segue." to 184f).forEachIndexed { b, (t, y) ->
            val i = l.size; t.forEachIndexed { k, c -> val x = 50f + 10 * k; l += Letra(c.code, floatArrayOf(x, y, x + 10, y, x, y + 12, x + 10, y + 12)) }; r += LinhaTexto(i, l.size, 1f, 0f, b)
        }
        val p = TextoDaPagina(l, r)
        assertEquals("primeira linha do paragrafo termina aqui neste ponto.\nOutro paragrafo o segue.", p.texto(0, l.size))
        // Três cliques: o parágrafo inteiro, de qualquer letra dele
        for (k in listOf(0, 20, 40)) p.paragrafo(k).let { assertEquals("primeira linha do paragrafo termina aqui neste ponto.", p.texto(it.first, it.last + 1)) }
        p.paragrafo(l.size - 1).let { assertEquals("Outro paragrafo o segue.", p.texto(it.first, it.last + 1)) }
    }

    @Test fun naoPulaDeColuna() {
        // Duas colunas: a da esquerda tem um vão entre dois parágrafos na altura de uma linha da direita
        val l = ArrayList<Letra>(); val r = ArrayList<LinhaTexto>()
        fun linha(t: String, x0: Float, y: Float, b: Int) { val i = l.size; t.forEachIndexed { k, c -> val x = x0 + 10 * k; l += Letra(c.code, floatArrayOf(x, y, x + 10, y, x, y + 12, x + 10, y + 12)) }; r += LinhaTexto(i, l.size, 1f, 0f, b) }
        linha("esquerda de cima", 100f, 100f, 0); linha("curta", 100f, 114f, 0); linha("embaixo depois do vao", 100f, 140f, 1)
        linha("direita um", 340f, 100f, 2); linha("direita dois", 340f, 126f, 2)
        val p = TextoDaPagina(l, r)
        assertEquals("ao lado da linha curta", r[1].fim, p.posicao(250f, 120f))
        assertTrue("no vão, continua na esquerda", p.posicao(200f, 132f) <= r[2].fim)
        assertTrue("na direita", p.posicao(350f, 130f) >= r[4].inicio)
    }

    @Test fun faixasPorLinha() {
        val f = pagina("abcd", "efgh").faixas(2, 6)
        assertEquals(2, f.size)
        assertArrayEquals(floatArrayOf(120f, 100f, 140f, 100f, 120f, 112f, 140f, 112f), f[0], 0f)
        assertArrayEquals(floatArrayOf(100f, 120f, 120f, 120f, 100f, 132f, 120f, 132f), f[1], 0f)
    }

    @Test fun textoDeLado() {
        // Lido de baixo para cima, como a legenda na lateral de uma prancha
        val l = "PLANTA A".mapIndexed { k, c -> val y = 500f - 10 * k; Letra(c.code, floatArrayOf(50f, y, 50f, y - 10, 62f, y, 62f, y - 10)) }
        val p = TextoDaPagina(l, listOf(LinhaTexto(0, l.size, 0f, -1f)))
        assertEquals("PLANTA", p.palavraEm(56f, 470f))
        assertEquals(1, p.posicao(56f, 491f))
        assertArrayEquals(floatArrayOf(50f, 500f, 50f, 480f, 62f, 500f, 62f, 480f), p.faixas(0, 2)[0], 0f)
    }

    @Test fun assinaturaSemPapel() {
        // Papel com sombra de um lado e um traço azul no meio
        val w = 400; val h = 160
        val px = IntArray(w * h) { i -> val v = 150 + 90 * (i % w) / w; (255 shl 24) or (v shl 16) or (v shl 8) or (v - 8) }
        for (x in 120 until 300) for (y in 70 until 78) px[y * w + x] = 0xFF1C2E8A.toInt()
        assertFalse(Assinatura.transparente(px))
        Assinatura.tirarPapel(px, w, h)
        assertEquals("sobrou papel", 0, listOf(10 to 10, 390 to 10, 10 to 150, 390 to 150, 200 to 30).count { (x, y) -> px[y * w + x] ushr 24 > 20 })
        val t = px[74 * w + 200]
        assertTrue("o traço sumiu", t ushr 24 > 200)
        assertTrue("a cor mudou", (t and 255) > (t shr 16 and 255) + 40)
        val c = Assinatura.sobra(px, w, h)!!
        assertTrue(c.joinToString(), c[0] in 110..120 && c[2] in 300..310 && c[1] in 60..70 && c[3] in 78..88)
        assertNull(Assinatura.sobra(IntArray(100), 10, 10))
        assertTrue(Assinatura.transparente(px))
    }
}
