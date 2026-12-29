// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.scan.Ajuste
import com.docs.yrrc.scan.Disparo
import com.docs.yrrc.scan.Filtro
import com.docs.yrrc.scan.Filtros
import com.docs.yrrc.scan.Folha
import com.docs.yrrc.scan.Imagem
import com.docs.yrrc.scan.Pt
import com.docs.yrrc.scan.Quadro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ScannerTest {
    private fun cinza(v: Int) = v.coerceIn(0, 255).let { (255 shl 24) or (it shl 16) or (it shl 8) or it }
    private fun luz(p: Int) = p and 255

    /** Mesa com grão e uma folha clara em [q], com linhas de "texto" que dependem de [semente]. */
    private fun mesa(q: Quadro, semente: Int = 1, w: Int = 480, h: Int = 640): Imagem {
        val r = Random(7); val linhas = Random(semente).let { s -> List(26) { 0.2f + 0.7f * s.nextFloat() } }
        fun dentro(x: Float, y: Float): Boolean = q.cantos.indices.all { i -> val a = q.cantos[i]; val b = q.cantos[(i + 1) % 4]; (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x) >= 0 }
        return Imagem(w, h, IntArray(w * h) { i ->
            val x = (i % w + 0.5f) / w; val y = (i / w + 0.5f) / h
            if (!dentro(x, y)) cinza(95 + r.nextInt(-6, 7))
            else {
                val u = (x - q.a.x) / (q.b.x - q.a.x); val v = (y - q.a.y) / (q.d.y - q.a.y)
                val l = (v * 30).toInt() - 2
                val tinta = l in linhas.indices && v * 30 % 1 < 0.4f && u > 0.1f && u < 0.1f + 0.8f * linhas[l]
                cinza((if (tinta) 60 else 215) + r.nextInt(-4, 5))
            }
        })
    }

    private val folha = Quadro(Pt(0.18f, 0.14f), Pt(0.80f, 0.16f), Pt(0.84f, 0.84f), Pt(0.15f, 0.82f))

    @Test fun achaAFolhaNaMesa() {
        val a = Folha.achar(mesa(folha))
        assertNotNull(a)
        assertTrue("erro ${a!!.quadro.distancia(folha)}", a.quadro.distancia(folha) < 0.015f)
        assertTrue("nota ${a.nota}", a.nota >= Disparo.NOTA)
    }

    @Test fun mesaVaziaNaoTemFolha() {
        val r = Random(3)
        val a = Folha.achar(Imagem(480, 640, IntArray(480 * 640) { cinza(110 + r.nextInt(-8, 9)) }))
        assertTrue(a == null || a.nota < Disparo.NOTA)
    }

    @Test fun folhaA4EmPerspectivaSaiComProporcaoDeA4() {
        assertEquals(0.707f, Folha.proporcao(Quadro(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f)), 2100, 2970), 0.01f)
    }

    @Test fun automaticoTiraASombraEMantemATinta() {
        val w = 600; val h = 800
        // Sombra forte descendo pela página: o papel vai de 220 a 100
        val px = IntArray(w * h) { i -> val x = i % w; val y = i / w; val papel = 220 - 120 * y / h
            cinza(if (y % 40 in 10..16 && x in 60..540 && x % 9 < 5) papel / 4 else papel) }
        for (f in listOf(Filtro.AUTO, Filtro.CINZA, Filtro.PRETO)) {
            val p = px.clone(); Filtros.aplicar(p, w, h, Ajuste(f))
            for (y in listOf(30, 390, 750)) assertTrue("$f papel em $y: ${luz(p[y * w + 300])}", luz(p[y * w + 300]) >= 245)
            for (y in listOf(53, 413, 773)) assertTrue("$f tinta em $y: ${luz(p[y * w + 299])}", luz(p[y * w + 299]) < 90)
        }
    }

    @Test fun pretoEBrancoSoTemDuasCores() {
        val m = mesa(folha); Filtros.aplicar(m.px, m.w, m.h, Ajuste(Filtro.PRETO))
        assertEquals(setOf(-1, 255 shl 24), m.px.toSet())
    }

    @Test fun originalSemAjusteNaoMudaNada() {
        val m = mesa(folha); val antes = m.px.clone(); Filtros.aplicar(m.px, m.w, m.h, Ajuste(Filtro.ORIGINAL))
        assertTrue(antes.contentEquals(m.px))
    }

    @Test fun imagemMinusculaNaoQuebra() {
        for ((w, h) in listOf(1 to 1, 2 to 9, 9 to 2)) for (f in Filtro.entries) Filtros.aplicar(IntArray(w * h) { cinza(120) }, w, h, Ajuste(f, 0.3f, -0.4f))
    }

    @Test fun disparaSoComAFolhaParadaENaoRepeteAMesma() {
        val d = Disparo(); val a = Folha.Achado(folha, 0.9f)
        val um = Disparo.assinatura(mesa(folha, 1), folha); val dois = Disparo.assinatura(mesa(folha, 2), folha)
        var t = 1000L
        assertEquals(Disparo.Fase.FIRMANDO, d.ver(a, um, t))
        // Mexeu: a contagem recomeça
        t += 700; assertEquals(Disparo.Fase.FIRMANDO, d.ver(Folha.Achado(folha.trocar(0, Pt(0.25f, 0.2f)), 0.9f), um, t))
        t += 200; assertEquals(Disparo.Fase.FIRMANDO, d.ver(a, um, t))
        t += 900; assertEquals(Disparo.Fase.DISPARAR, d.ver(a, um, t))
        d.fotografou(um)
        repeat(20) { t += 100; assertEquals(Disparo.Fase.JA_TIRADA, d.ver(a, um, t)) }
        // Outra folha no mesmo lugar rearma e dispara
        val fases = (1..14).map { t += 100; d.ver(a, dois, t) }
        assertTrue(fases.toString(), Disparo.Fase.DISPARAR in fases)
    }

    @Test fun naoDisparaComNotaBaixaNemDeLonge() {
        val d = Disparo(); var t = 0L
        repeat(20) { t += 100; assertEquals(Disparo.Fase.PROCURANDO, d.ver(Folha.Achado(folha, 0.6f), null, t)) }
        val longe = Quadro(Pt(0.4f, 0.4f), Pt(0.6f, 0.4f), Pt(0.6f, 0.6f), Pt(0.4f, 0.6f))
        assertEquals(Disparo.Fase.LONGE, d.ver(Folha.Achado(longe, 0.9f), null, t + 100))
    }
}
