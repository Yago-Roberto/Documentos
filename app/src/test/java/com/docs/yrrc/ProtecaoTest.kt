// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.Tarja
import com.docs.yrrc.ui.tools.lerIntervalos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Partes da senha e da tarja que rodam sem aparelho. */
class ProtecaoTest {
    @Test fun tiraTextoAlternativo() {
        assertEquals("/Span<<>>BDC EMC", Tarja.semTextoAlternativo("/Span<</ActualText(SEGREDO atual)>>BDC EMC"))
        assertEquals("/P<</MCID 3>>BDC", Tarja.semTextoAlternativo("/P<</MCID 3/Alt (um \\) dois \\\\)>>BDC"))
        assertEquals("/Span<<>>BDC", Tarja.semTextoAlternativo("/Span<</ActualText<FEFF00 41>>>BDC"))
        val normal = "BT /F1 12 Tf (Alt e ActualText) Tj ET /ExtGState gs /E1 Do"
        assertEquals(normal, Tarja.semTextoAlternativo(normal))
        // Texto muito longo não pode estourar a pilha
        assertEquals("<<>>", Tarja.semTextoAlternativo("<</Alt(" + "a\\)".repeat(200_000) + ")>>"))
    }

    @Test fun senhaNasOpcoes() {
        assertEquals("\"a,b=c\"", Ferramentas.entreAspas("a,b=c"))
        assertEquals("\"diz \"\"oi\"\"\"", Ferramentas.entreAspas("diz \"oi\""))
        assertNull(Ferramentas.problemaDaSenha("ação ç€ 123"))
        for (s in listOf("", "a\nb", "😀", "x".repeat(121))) assertNotNull(s, Ferramentas.problemaDaSenha(s))
    }

    @Test fun intervaloComNumeroEnorme() {
        assertNull(lerIntervalos("99999999999-2", 5))
        assertNull(lerIntervalos("1-99999999999", 5))
        assertEquals(listOf(0, 1, 2, 4), lerIntervalos("1-3, 5", 5))
    }

    @Test fun nomesESomas() {
        assertEquals("a_b_c.pdf", Arquivos.nomeLimpo("a/b\\c.pdf"))
        assertEquals("documento", Arquivos.nomeLimpo(".."))
        val a = File.createTempFile("soma", null); val b = File.createTempFile("soma", null)
        try {
            a.writeText("viga 20x50"); b.writeText("viga 20x60")
            assertEquals(a.length(), b.length())
            assertNotEquals(Arquivos.soma(a), Arquivos.soma(b))
        } finally { a.delete(); b.delete() }
    }
}
