// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.data.Letras
import com.docs.yrrc.data.Mover
import com.docs.yrrc.data.Nomear
import com.docs.yrrc.data.ParaRenomear
import com.docs.yrrc.data.Passo
import com.docs.yrrc.data.Proposta
import com.docs.yrrc.data.Regras
import com.docs.yrrc.data.Renomear
import com.docs.yrrc.data.Separar
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenomearTest {
    private val z = ZoneOffset.UTC
    private fun dia(a: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) = LocalDateTime.of(a, m, d, h, min).toInstant(z).toEpochMilli()
    private fun nomes(r: Regras, vararg n: String) = Renomear.propor(n.map { ParaRenomear(it) }, r, fuso = z).map { it.nome }

    @Test fun prefixoSufixoENumero() {
        assertEquals(listOf("Obra 02 - b.pdf", "Obra 01 - a.pdf"), nomes(Regras(antes = "Obra {n} - "), "b.pdf", "a.pdf"))
        assertEquals(listOf("a rev B.pdf"), nomes(Regras(depois = " rev B"), "a.pdf"))
        // 2 antes de 10, e a contagem começa onde a pessoa quiser
        assertEquals(listOf("012.jpg", "010.jpg", "011.jpg"), nomes(Regras(novo = "{n}", inicio = 10, casas = 3), "foto 10.jpg", "foto 1.jpg", "foto 2.jpg"))
        // Sem extensão e com ponto no começo, o nome inteiro é o nome
        assertEquals(listOf("x LEIAME", "x .oculto"), nomes(Regras(antes = "x "), "LEIAME", ".oculto"))
    }

    @Test fun trocarTexto() {
        assertEquals(listOf("relatorio final.pdf"), nomes(Regras(procurar = "CÓPIA DE ", trocar = ""), "Cópia de relatorio final.pdf"))
        assertEquals(listOf("Cópia de x.pdf"), nomes(Regras(procurar = "CÓPIA DE ", maiusculas = true), "Cópia de x.pdf"))
        // Sem a chave da expressão, os sinais valem por eles mesmos
        assertEquals(listOf("a$1b.pdf"), nomes(Regras(procurar = "(1)", trocar = "$1"), "a(1)b.pdf"))
        // A extensão nunca muda
        assertEquals(listOf("x.pdf"), nomes(Regras(procurar = "pdf", trocar = "x"), "pdf.pdf"))
    }

    @Test fun expressaoRegular() {
        assertEquals(listOf("2024-05-12 planta.pdf"), nomes(Regras(procurar = "^(\\d\\d)-(\\d\\d)-(\\d{4})", trocar = "$3-$2-$1", regex = true), "12-05-2024 planta.pdf"))
        // Um título com sinais de expressão entra como texto
        assertEquals("a R$ 1 b.pdf", Renomear.propor(listOf(ParaRenomear("a X b.pdf", titulo = "R$ 1")), Regras(procurar = "X", trocar = "{titulo}", regex = true))[0].nome)
        // Um campo escrito no nome do arquivo não é trocado
        assertEquals(listOf("p {n}.pdf"), nomes(Regras(antes = "p "), "{n}.pdf"))
        assertNotNull(Renomear.erroRegex(Regras(procurar = "(", regex = true)))
        assertNotNull(Renomear.erroRegex(Regras(procurar = "(a)", trocar = "$2", regex = true)))
        assertNull(Renomear.erroRegex(Regras(procurar = "(a)(b)", trocar = "$2", regex = true)))
        assertNull(Renomear.erroRegex(Regras(procurar = "(")))
        assertEquals(listOf("(.pdf"), nomes(Regras(procurar = "(", trocar = "x", regex = true), "(.pdf"))
    }

    @Test fun dataEMetadados() {
        val a = ParaRenomear("x.pdf", dia(2024, 5, 12, 14, 30), "Laudo: bloco A/B", "Ana")
        fun p(r: Regras) = Renomear.propor(listOf(a), r, fuso = z)[0]
        assertEquals("2024-05-12 14-30.pdf", p(Regras(novo = "{data} {hora}")).nome)
        assertEquals("Ana - Laudo-bloco A-B.pdf", p(Regras(novo = "{autor} - {titulo}")).nome)
        assertEquals(Proposta("x.pdf", "2024-05"), p(Regras(separar = Separar.MES)))
        assertEquals(Proposta("x.pdf", "PDF"), p(Regras(separar = Separar.TIPO)))
        val sem = Renomear.propor(listOf(ParaRenomear("y.pdf")), Regras(novo = "{titulo}"))[0]
        assertEquals("y.pdf", sem.nome); assertTrue(sem.problema!!.contains("título"))
        // Números pela data, e não pelo nome
        val l = listOf(ParaRenomear("a.jpg", dia(2024, 2, 1)), ParaRenomear("b.jpg", dia(2024, 1, 1)))
        assertEquals(listOf("2.jpg", "1.jpg"), Renomear.propor(l, Regras(novo = "{n}", casas = 1, porData = true), fuso = z).map { it.nome })
    }

    @Test fun letrasENomesRuins() {
        assertEquals(listOf("Planta D'água Do Térreo.PDF"), nomes(Regras(letras = Letras.INICIAIS), "PLANTA D'ÁGUA DO TÉRREO.PDF"))
        assertEquals("O nome ficaria vazio", Renomear.propor(listOf(ParaRenomear("abc.pdf")), Regras(procurar = "abc"))[0].problema)
        val longo = nomes(Regras(novo = "ç".repeat(300)), "a.pdf")[0]
        assertTrue(longo.endsWith(".pdf") && longo.toByteArray().size <= 240)
    }

    @Test fun nomesRepetidos() {
        fun p(l: List<String>, r: Regras, o: Set<String> = emptySet()) = Renomear.propor(l.map { ParaRenomear(it) }, r, o)
        assertEquals(listOf(true, true), p(listOf("a.pdf", "b.pdf"), Regras(novo = "x")).map { it.problema != null })
        assertNotNull(p(listOf("a.pdf"), Regras(novo = "X"), setOf("x.pdf"))[0].problema)
        // "a 1" vira "a", que já é de um arquivo da lista que não muda
        val q = p(listOf("a.pdf", "a 1.pdf"), Regras(procurar = " 1")); assertNull(q[0].problema); assertNotNull(q[1].problema)
        // O segundo não pode tomar o nome do primeiro, porque o primeiro foi recusado e ficou
        val s = p(listOf("b.pdf", "ab.pdf"), Regras(procurar = "^a?b$", trocar = "b", regex = true)); assertNull(s[0].problema); assertNotNull(s[1].problema)
        // Na subpasta só conta quem está nela
        assertNull(p(listOf("a.pdf"), Regras(novo = "x", separar = Separar.TIPO), setOf("x.pdf"))[0].problema)
        assertNotNull(p(listOf("a.pdf"), Regras(novo = "x", separar = Separar.TIPO), setOf("pdf/x.pdf"))[0].problema)
    }

    /** Faz os passos numa pasta de mentira, que recusa nome ocupado como o Android. */
    private fun fazer(nomes: List<String>, p: List<Proposta>, ocupados: Set<String> = emptySet()): List<String> {
        val onde = nomes.toMutableList(); val cheios = (nomes.map { it.lowercase() } + ocupados).toHashSet()
        for (s: Passo in Renomear.passos(nomes, p, ocupados)) {
            val velho = onde[s.i]; val pasta = velho.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            val novo = when (s) { is Nomear -> pasta + s.nome; is Mover -> "${s.pasta}/$velho" }
            assertTrue("$velho -> $novo", novo.lowercase() !in cheios)
            cheios -= velho.lowercase(); cheios += novo.lowercase(); onde[s.i] = novo
        }
        return onde
    }

    @Test fun ordemDosPassos() {
        fun p(vararg n: String) = n.map { Proposta(it) }
        assertEquals(listOf("2", "3", "4"), fazer(listOf("1", "2", "3"), p("2", "3", "4")))
        assertEquals(listOf("b", "a"), fazer(listOf("a", "b"), p("b", "a")))
        assertEquals(listOf("b", "c", "a", "D"), fazer(listOf("a", "b", "c", "d"), p("b", "c", "a", "D")))
        assertEquals(listOf("x/n", "y/n", "m"), fazer(listOf("a", "b", "n"), listOf(Proposta("n", "x"), Proposta("n", "y"), Proposta("m"))))
        assertEquals(listOf("x/a", "b"), fazer(listOf("a", "b"), listOf(Proposta("a", "x"), Proposta("b"))))
        assertEquals(1, Renomear.passos(listOf("a", "b"), listOf(Proposta("c"), Proposta("z", null, "não"))).size)
    }

    @Test fun dataNoNome() {
        assertEquals(dia(2024, 5, 12, 10, 15), Renomear.dataNoNome("IMG_20240512_101500.jpg", z))
        assertEquals(dia(2024, 5, 12), Renomear.dataNoNome("IMG-20240512-WA0001.jpg", z))
        assertEquals(dia(2024, 5, 12), Renomear.dataNoNome("Captura 2024-05-12.png", z))
        assertNull(Renomear.dataNoNome("NBR 6118-2026.pdf", z)); assertNull(Renomear.dataNoNome("20241399.pdf", z)); assertNull(Renomear.dataNoNome("20240231.pdf", z))
    }
}
