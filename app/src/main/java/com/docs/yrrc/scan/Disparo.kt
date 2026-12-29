// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.scan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Decide a hora da foto automática. Recebe cada quadro da câmera com a folha encontrada e só dispara
 * quando ela está certa, parada por [ESPERA] ms e ainda não foi fotografada.
 */
class Disparo {
    enum class Fase { PROCURANDO, LONGE, FIRMANDO, DISPARAR, JA_TIRADA }

    var fase = Fase.PROCURANDO; private set
    /** Quanto falta para a foto, de 0 a 1. */
    var avanco = 0f; private set

    private var ancora: Quadro? = null
    private var desde = 0L
    private var vistaEm = 0L
    private var tirada: FloatArray? = null
    private var diferentes = 0

    @Synchronized
    fun ver(a: Folha.Achado?, assinatura: FloatArray?, agora: Long): Fase {
        fase = decidir(a, assinatura, agora)
        if (fase != Fase.FIRMANDO && fase != Fase.DISPARAR) avanco = 0f
        return fase
    }

    private fun decidir(a: Folha.Achado?, ass: FloatArray?, agora: Long): Fase {
        if (a == null || a.nota < NOTA) {
            // Um quadro ruim no meio não zera a contagem
            if (agora - vistaEm > 350) ancora = null
            return if (ancora != null) fase.takeIf { it != Fase.DISPARAR } ?: Fase.PROCURANDO else Fase.PROCURANDO
        }
        vistaEm = agora
        if (a.quadro.area() < AREA) { ancora = null; return Fase.LONGE }
        val t = tirada
        if (t != null && ass != null) {
            // Só rearma quando o que está na folha é outra coisa, por alguns quadros seguidos
            if (diferenca(t, ass) > OUTRA) diferentes++ else diferentes = 0
            if (diferentes < 3) { ancora = null; return Fase.JA_TIRADA }
        }
        val o = ancora
        if (o == null || o.distancia(a.quadro) > TREMOR) { ancora = a.quadro; desde = agora; avanco = 0f; return Fase.FIRMANDO }
        avanco = ((agora - desde).toFloat() / ESPERA).coerceIn(0f, 1f)
        return if (avanco >= 1f) Fase.DISPARAR else Fase.FIRMANDO
    }

    /** Avisa que a folha com esta [assinatura] acabou de ser fotografada, pelo automático ou pelo botão. */
    @Synchronized
    fun fotografou(assinatura: FloatArray?) { tirada = assinatura; diferentes = 0; ancora = null; avanco = 0f }

    /** Esquece a última folha: a próxima que aparecer pode ser fotografada. */
    @Synchronized
    fun rearmar() { tirada = null; diferentes = 0; ancora = null; avanco = 0f }

    companion object {
        const val NOTA = 0.75f
        const val AREA = 0.10f
        const val TREMOR = 0.022f
        const val ESPERA = 800L
        const val OUTRA = 0.55f
        private const val N = 36

        /**
         * Resumo do que está escrito dentro da folha, já sem a perspectiva: serve para saber se ainda é a
         * mesma folha mesmo que o celular tenha mudado de lugar.
         */
        fun assinatura(m: Imagem, q: Quadro): FloatArray {
            val v = FloatArray(N * N)
            for (j in 0 until N) for (i in 0 until N) {
                var s = 0f
                // Nove pontos por casa, longe da beirada, que varia com o contorno
                for (sy in 0..2) for (sx in 0..2) {
                    val p = ponto(q, 0.05f + 0.9f * (i + (sx + 0.5f) / 3) / N, 0.05f + 0.9f * (j + (sy + 0.5f) / 3) / N)
                    val c = m.px[(p.y * m.h).toInt().coerceIn(0, m.h - 1) * m.w + (p.x * m.w).toInt().coerceIn(0, m.w - 1)]
                    s += ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) / 256f
                }
                v[j * N + i] = s / 9
            }
            // Tira a iluminação: cada casa contra a média das vizinhas, tudo na mesma escala
            val o = FloatArray(N * N) { k ->
                val x = k % N; val y = k / N; var s = 0f; var n = 0
                for (b in max(0, y - 4)..minOf(N - 1, y + 4)) for (a in max(0, x - 4)..minOf(N - 1, x + 4)) { s += v[b * N + a]; n++ }
                v[k] - s / n
            }
            val norma = sqrt(o.sumOf { (it * it).toDouble() }).toFloat()
            return if (norma < N * 1.2f) FloatArray(N * N) else FloatArray(N * N) { o[it] / norma }
        }

        /** 0 para folhas iguais, perto de 1 quando uma não tem nada a ver com a outra. */
        fun diferenca(a: FloatArray, b: FloatArray): Float {
            val vaziaA = a.all { it == 0f }; val vaziaB = b.all { it == 0f }
            if (vaziaA || vaziaB) return if (vaziaA && vaziaB) 0f else 1f
            var s = 0f
            for (i in a.indices) s += a[i] * b[i]
            return abs(1 - s).coerceAtMost(1f)
        }

        /** Ponto (u,v) da folha no quadro da câmera, respeitando a perspectiva. */
        private fun ponto(q: Quadro, u: Float, v: Float): Pt {
            val sx = q.a.x - q.b.x + q.c.x - q.d.x; val sy = q.a.y - q.b.y + q.c.y - q.d.y
            val dx1 = q.b.x - q.c.x; val dx2 = q.d.x - q.c.x; val dy1 = q.b.y - q.c.y; val dy2 = q.d.y - q.c.y
            val de = dx1 * dy2 - dx2 * dy1
            if (abs(de) < 1e-9f) return q.a
            val g = (sx * dy2 - dx2 * sy) / de; val h = (dx1 * sy - sx * dy1) / de
            val z = g * u + h * v + 1
            return Pt(((q.b.x - q.a.x + g * q.b.x) * u + (q.d.x - q.a.x + h * q.d.x) * v + q.a.x) / z,
                ((q.b.y - q.a.y + g * q.b.y) * u + (q.d.y - q.a.y + h * q.d.y) * v + q.a.y) / z)
        }
    }
}
