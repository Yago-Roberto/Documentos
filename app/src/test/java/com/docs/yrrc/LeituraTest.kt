// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.doc.Achados
import com.docs.yrrc.doc.Escritor
import com.docs.yrrc.doc.Limpeza
import com.docs.yrrc.ui.viewer.partesParaFalar
import com.docs.yrrc.ui.viewer.trechos
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Leitura em texto corrido e partes da escrita e da limpeza que rodam sem aparelho. */
class LeituraTest {
    @Test fun separaTrechos() {
        assertEquals(listOf("Título", "Um parágrafo.", "Item valor"), trechos("Título\n\n  Um parágrafo. \nItem\tvalor\n"))
        assertEquals(emptyList<String>(), trechos(" \n"))
    }

    @Test fun partesNaoPassamDoLimite() {
        assertEquals(listOf("curto"), partesParaFalar("curto", 100))
        assertEquals(listOf("Primeira frase.", "Segunda frase longa."), partesParaFalar("Primeira frase. Segunda frase longa.", 22))
        val semEspaco = "x".repeat(250)
        assertEquals(semEspaco, partesParaFalar(semEspaco, 100).joinToString(""))
        val longo = "palavra solta sem ponto ".repeat(40).trim()
        val p = partesParaFalar(longo, 100)
        assertTrue(p.all { it.length <= 100 && it.isNotEmpty() })
        assertEquals(longo, p.joinToString(" "))
    }

    @Test fun letrasDoPdf() {
        assertEquals("41E7E380", Escritor.letras("Açã€"))
        assertNull(Escritor.problema("Revisão 2 – “final”"))
        assertNotNull(Escritor.problema("日本"))
        assertNotNull(Escritor.problema("a\u0000"))
    }

    @Test fun fraseDaLimpeza() {
        assertEquals("Não havia nada escondido", Achados().frase())
        assertEquals("Saiu: 2 comentários", Achados(comentarios = 2).frase())
        assertEquals("Saiu: autor, 1 comentário e 1 anexo", Achados(listOf("autor"), comentarios = 1, anexos = 1).frase())
    }

    @Test fun jpegPerdeSoOsDados() {
        fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        val quadro = b(0xFF, 0xDB, 0, 3, 7); val imagem = b(0xFF, 0xDA, 0, 2, 1, 2, 3, 0xFF, 0xD9)
        val exif = b(0xFF, 0xE1, 0, 5, 1, 2, 3)
        assertArrayEquals(b(0xFF, 0xD8) + quadro + imagem, Limpeza.jpegSemDados(b(0xFF, 0xD8) + exif + quadro + imagem))
        assertNull(Limpeza.jpegSemDados(b(0xFF, 0xD8) + quadro + imagem))
        // Um trecho que diz ser maior que o arquivo: na dúvida, não mexe
        assertNull(Limpeza.jpegSemDados(b(0xFF, 0xD8, 0xFF, 0xE1, 0x7F, 0xFF, 1)))
    }
}
