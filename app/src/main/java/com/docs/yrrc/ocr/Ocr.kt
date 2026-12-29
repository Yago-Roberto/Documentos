// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.docs.yrrc.conv.Letra
import com.docs.yrrc.conv.LinhaPag
import com.docs.yrrc.conv.PaginaLida
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Imagem em ARGB, com fundo já opaco. */
class ImagemOcr(val w: Int, val h: Int, val px: IntArray)

/** Uma letra reconhecida: começo e fim ao longo da linha, em pixels a partir do início dela. */
class LetraOcr(val c: Int, val u0: Float, val u1: Float)

/** Linha de texto: um retângulo com centro ([cx], [cy]), girado em [ang] radianos. */
class LinhaOcr(val letras: List<LetraOcr>, val confianca: Float, val cx: Float, val cy: Float, val w: Float, val h: Float, val ang: Float) {
    val texto: String = buildString { letras.forEach { appendCodePoint(it.c) } }
}

/** Página reconhecida. [ang] é a inclinação da folha: perto de 90° ou 180° quando ela está deitada ou de ponta-cabeça. */
class PaginaOcr(val w: Int, val h: Int, val ang: Float, val linhas: List<LinhaOcr>) {
    val confianca get() = linhas.sumOf { it.confianca.toDouble() * it.letras.size }.toFloat() / max(1, linhas.sumOf { it.letras.size })

    /** Página endireitada, em pontos ([escala] pixels por ponto), para montar um documento editável. */
    fun paraPagina(escala: Float): PaginaLida {
        val quartos = ((ang / (PI / 2)).roundToInt() % 4 + 4) % 4
        val pw = if (quartos % 2 == 0) w else h; val ph = if (quartos % 2 == 0) h else w
        val c = cos(-ang); val s = sin(-ang)
        val retas = linhas.filter { abs(angulo(it.ang - ang)) < 0.2f }
        val corpo = tamanhos(retas)
        return PaginaLida(pw / escala, ph / escala, retas.mapIndexed { i, l ->
            val dx = l.cx - w / 2f; val dy = l.cy - h / 2f
            val x0 = pw / 2f + dx * c - dy * s - l.w / 2; val y0 = ph / 2f + dx * s + dy * c - l.h / 2
            val tam = Math.round(corpo[i] / escala * 2) / 2f
            LinhaPag(l.letras.map { Letra(it.c, (x0 + it.u0) / escala, y0 / escala, (x0 + it.u1) / escala, (y0 + l.h) / escala, tam, false, false, false, 0) })
        }.sortedWith(compareBy({ it.y0 }, { it.x0 })), emptyList())
    }

    /**
     * Tamanho da fonte de cada linha, em pixels. A altura medida varia com acentos e letras altas, então o tamanho
     * sai da largura do texto comparada com a da Helvetica. As linhas perto do corpo do texto ganham o tamanho dele.
     */
    private fun tamanhos(ls: List<LinhaOcr>): List<Float> {
        fun largura(l: LinhaOcr): Float? {
            val t = l.letras.dropWhile { it.c == 0x2022 || it.c == 32 }
            if (t.count { it.c != 32 } < 4) return null
            return (t.last().u1 - t.first().u0) / t.sumOf { avanco(it.c).toDouble() }.toFloat()
        }
        val med = ls.map { l -> largura(l)?.let { w -> w.coerceIn(l.h * 0.5f, l.h * 1.1f) } }
        // O corpo é o tamanho com mais letras
        val ord = ls.indices.filter { med[it] != null }.sortedBy { med[it] }
        val total = ord.sumOf { ls[it].letras.size }
        var soma = 0
        val corpo = ord.firstOrNull { soma += ls[it].letras.size; soma * 2 >= total }?.let { med[it]!! } ?: return ls.map { it.h * 0.8f }
        val alturaCorpo = ls.indices.filter { i -> med[i]?.let { it in corpo * 0.9f..corpo * 1.1f } == true }.map { ls[it].h }.sorted().let { it[it.size / 2] }
        val r = ls.mapIndexed { i, l ->
            // Precisa parecer maior na largura e também na altura, para uma fonte larga não virar título
            val m = med[i] ?: if (l.h > alturaCorpo * 1.35f) corpo * l.h / alturaCorpo else corpo
            if (m in corpo * 0.8f..corpo * 1.17f || (m > corpo && l.h < alturaCorpo * (if (l.letras.size < 10) 1.2f else 1.08f))) corpo else m
        }
        // Títulos do mesmo nível também medem um pouco diferente entre si
        val s = r.toMutableList(); val o = r.indices.sortedBy { r[it] }
        for (k in 1 until o.size) if (s[o[k]] < s[o[k - 1]] * 1.08f) s[o[k]] = s[o[k - 1]]
        return s
    }

    /** Largura das letras da Helvetica, em relação ao tamanho da fonte. */
    private fun avanco(c: Int): Float = when (c.toChar()) {
        'i', 'j', 'l', 'í', '\'', '|' -> 0.22f
        ' ', 'f', 't', 'I', '.', ',', ':', ';', '!', '/', '[', ']' -> 0.28f
        'r', '(', ')', '-', '°' -> 0.34f
        'c', 'k', 's', 'v', 'x', 'y', 'z', 'J', 'ç' -> 0.5f
        'm', 'M' -> 0.83f
        'w', 'C', 'D', 'H', 'N', 'R', 'U' -> 0.72f
        'A', 'B', 'E', 'K', 'P', 'S', 'V', 'X', 'Y', '&' -> 0.67f
        'G', 'O', 'Q', 'Ó', 'Õ' -> 0.78f
        'W' -> 0.94f
        else -> 0.56f
    }

    companion object {
        internal fun angulo(a: Float): Float { var x = a; while (x > PI) x -= (2 * PI).toFloat(); while (x <= -PI) x += (2 * PI).toFloat(); return x }
    }
}

/**
 * Reconhecimento de texto no aparelho com os modelos PP-OCRv6 (Apache-2.0) e o ONNX Runtime:
 * um acha as linhas na página, o outro lê cada linha. Não é seguro para várias threads ao mesmo tempo.
 */
class Ocr(detector: ByteArray, leitor: ByteArray, threads: Int = 4) : AutoCloseable {
    private val amb = run {
        // Precisa vir antes de a biblioteca carregar: desliga a telemetria dela por inteiro
        android.system.Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)
        OrtEnvironment.getEnvironment().also { runCatching { it.setTelemetry(false) } }
    }
    private val det: OrtSession
    private val rec: OrtSession
    /** Letras do modelo, com 0 = nada. */
    private val letras: IntArray
    /** Só o alfabeto latino, o grego e os sinais: sem isso, uma mancha vira ideograma. */
    private val aceitas: IntArray

    init {
        OrtSession.SessionOptions().use { o ->
            o.setIntraOpNumThreads(threads)
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            // Sem isto as threads giram à toa entre uma linha e outra, gastando bateria
            o.addConfigEntry("session.intra_op.allow_spinning", "0")
            // A página muda de tamanho a cada linha: guardar a memória de todas gastaria demais
            o.setCPUArenaAllocator(false)
            det = amb.createSession(detector, o)
            rec = amb.createSession(leitor, o)
        }
        val l = listaDeLetras(leitor)
        letras = IntArray(l.size + 2) { i -> when (i) { 0 -> 0; l.size + 1 -> 32; else -> l[i - 1].let { if (it.codePointCount(0, it.length) == 1) it.codePointAt(0) else 0 } } }
        aceitas = letras.indices.filter { it == 0 || aceita(letras[it]) }.toIntArray()
    }

    /** A lista vem nos metadados do modelo. O ONNX Runtime para Java estraga os emojis dela, então lê direto dos bytes. */
    private fun listaDeLetras(m: ByteArray): List<String> {
        val chave = "character".toByteArray()
        var i = m.size - chave.size - 1
        while (i >= 0 && !(m[i + chave.size] == 0x12.toByte() && chave.indices.all { m[i + it] == chave[it] })) i--
        require(i >= 0) { "Modelo sem lista de letras" }
        var p = i + chave.size + 1; var n = 0; var d = 0
        do { val b = m[p++].toInt(); n = n or ((b and 127) shl d); d += 7 } while (b < 0)
        return String(m, p, n, Charsets.UTF_8).removeSuffix("\n").split("\n")
    }

    override fun close() { det.close(); rec.close() }

    private fun aceita(c: Int) = c in 0x20..0x17F || c in 0x370..0x3FF || c in 0x2010..0x2044 || c in 0x2070..0x209F || c == 0x20AC ||
        c in 0x2100..0x2193 || c in 0x2200..0x22FF || c in 0x25A0..0x25CF || c == 0x2713 || c == 0x2611

    /** Lê a página inteira. [seguir] é chamado entre as linhas e pode lançar para cancelar. */
    fun ler(img: ImagemOcr, seguir: () -> Unit = {}): PaginaOcr {
        val caixas = detectar(img)
        if (caixas.isEmpty()) return PaginaOcr(img.w, img.h, 0f, emptyList())
        // A inclinação vem das linhas compridas; caixas curtas, como um "9", não dizem nada sozinhas
        val longas = caixas.filter { it.w > it.h * 3 }.ifEmpty { caixas }
        val deitada = longas.sumOf { if (abs(sin(it.ang)) > 0.7) it.w.toDouble() else -it.w.toDouble() } > 0
        val alinhadas = longas.filter { (abs(sin(it.ang)) > 0.7) == deitada }
        var ang = mediana(alinhadas.map { a -> if (deitada && a.ang < 0) a.ang + PI.toFloat() else a.ang })
        // De ponta-cabeça as letras saem erradas: lê umas linhas nos dois sentidos quando a primeira leitura é ruim
        val amostra = alinhadas.sortedByDescending { it.w }.take(5)
        fun nota(giro: Float) = amostra.sumOf { a -> ler(img, a.em(ang + giro), 0).let { it.confianca.toDouble() * it.letras.size } } / max(1.0, amostra.sumOf { it.w / it.h * 1.6 })
        if (deitada || amostra.map { ler(img, it.em(ang), 0).confianca }.average() < 0.85) {
            seguir()
            if (nota(PI.toFloat()) > nota(0f)) ang += PI.toFloat()
        }
        ang = PaginaOcr.angulo(ang)
        val r = caixas.mapNotNull { a ->
            seguir()
            val dif = abs(sin(a.ang - ang))
            when {
                // Texto na outra direção, como um carimbo na margem: tenta os dois sentidos
                a.w > a.h * 2.5f && dif > 0.7f -> listOf(ler(img, a.em(a.ang), 0), ler(img, a.em(a.ang + PI.toFloat()), 0)).maxBy { it.confianca }
                a.w > a.h * 3f && dif < 0.2f -> lerMelhor(img, a.em(if (cos(a.ang - ang) < 0) a.ang + PI.toFloat() else a.ang))
                else -> lerMelhor(img, a.em(ang))
            }.takeIf { it.confianca >= 0.5f && it.texto.isNotBlank() }?.let { comMarcador(img, it) }
        }
        return PaginaOcr(img.w, img.h, ang, r)
    }

    private fun lerMelhor(img: ImagemOcr, a: Caixa): LinhaOcr {
        val r = ler(img, a, 0)
        if (r.confianca >= 0.93f) return r
        // Papel granulado confunde o modelo: lê de novo com a imagem suavizada e fica com a leitura mais segura
        return listOf(r, ler(img, a, 1), ler(img, a, 2)).maxBy { it.confianca }
    }

    // ---------- Onde há texto ----------

    /** Retângulo girado em volta de uma linha. [pontos] é o contorno, para medir de novo em outro ângulo. */
    private class Caixa(val cx: Float, val cy: Float, val w: Float, val h: Float, val ang: Float, val pontos: List<FloatArray>, val folga: Float) {
        fun em(a: Float): Caixa {
            val c = cos(a); val s = sin(a)
            var u0 = Float.MAX_VALUE; var u1 = -Float.MAX_VALUE; var v0 = Float.MAX_VALUE; var v1 = -Float.MAX_VALUE
            for (p in pontos) { val u = p[0] * c + p[1] * s; val v = -p[0] * s + p[1] * c; u0 = min(u0, u); u1 = max(u1, u); v0 = min(v0, v); v1 = max(v1, v) }
            val u = (u0 + u1) / 2; val v = (v0 + v1) / 2
            return Caixa(u * c - v * s, u * s + v * c, u1 - u0 + 2 * folga, v1 - v0 + 2 * folga, a, pontos, folga)
        }
    }

    private fun detectar(img: ImagemOcr): List<Caixa> {
        val k = min(1f, LADO_DET.toFloat() / max(img.w, img.h)).let { e -> if (min(img.w, img.h) * e < 480) min(480f / min(img.w, img.h), LADO_DET.toFloat() / max(img.w, img.h)) else e }
        val w = max(32, (img.w * k / 32).roundToInt() * 32); val h = max(32, (img.h * k / 32).roundToInt() * 32)
        val ex = img.w.toFloat() / w; val ey = img.h.toFloat() / h
        val e = FloatArray(3 * w * h)
        amostrar(img, w, h, e, w, 0) { x, y, p -> p[0] = (x + 0.5f) * ex; p[1] = (y + 0.5f) * ey }
        val mapa = OnnxTensor.createTensor(amb, FloatBuffer.wrap(e), longArrayOf(1, 3, h.toLong(), w.toLong())).use { t ->
            det.run(mapOf("x" to t)).use { r -> (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } } }
        }
        // Junta pixels vizinhos; a dilatação de 1 pixel emenda letras soltas da mesma linha
        val m = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) if (mapa[y * w + x] > 0.3f) { m[y * w + x] = true; if (x + 1 < w) m[y * w + x + 1] = true; if (y + 1 < h) m[(y + 1) * w + x] = true; if (x + 1 < w && y + 1 < h) m[(y + 1) * w + x + 1] = true }
        val saida = mutableListOf<Caixa>()
        val fila = IntArray(w * h)
        for (ini in m.indices) {
            if (!m[ini]) continue
            var n = 0; var i = 0; fila[n++] = ini; m[ini] = false
            var soma = 0.0; var fortes = 0
            val esq = HashMap<Int, IntArray>()
            while (i < n) {
                val q = fila[i++]; val x = q % w; val y = q / w
                if (mapa[q] > 0.3f) { soma += mapa[q]; fortes++ }
                val r = esq.getOrPut(y) { intArrayOf(x, x) }; if (x < r[0]) r[0] = x; if (x > r[1]) r[1] = x
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx in 0 until w && ny in 0 until h && m[ny * w + nx]) { m[ny * w + nx] = false; fila[n++] = ny * w + nx }
                }
            }
            if (fortes < 6 || soma / fortes < 0.5) continue
            val casco = casco(esq.flatMap { (y, r) -> listOf(floatArrayOf(r[0] * ex, y * ey), floatArrayOf((r[1] + 1) * ex, y * ey), floatArrayOf(r[0] * ex, (y + 1) * ey), floatArrayOf((r[1] + 1) * ex, (y + 1) * ey)) })
            // Menor retângulo: um dos lados encosta num lado do casco
            var melhor: Caixa? = null
            for (j in casco.indices) {
                val a = casco[j]; val b = casco[(j + 1) % casco.size]
                val c = Caixa(0f, 0f, 0f, 0f, 0f, casco, 0f).em(atan2(b[1] - a[1], b[0] - a[0]))
                if (melhor == null || c.w * c.h < melhor.w * melhor.h) melhor = c
            }
            var c = melhor ?: continue
            if (c.h > c.w) c = c.em(c.ang + (PI / 2).toFloat())
            if (min(c.w, c.h) < 3 * ex) continue
            var a = PaginaOcr.angulo(c.ang)
            if (a > PI / 2 + 1e-3) a -= PI.toFloat() else if (a <= -PI / 2 + 1e-3) a += PI.toFloat()
            // O modelo marca só o miolo da linha; a folga devolve o topo e o pé das letras
            val folga = c.w * c.h * 1.6f / (2 * (c.w + c.h))
            saida += Caixa(0f, 0f, 0f, 0f, 0f, casco, folga).em(a)
        }
        return saida
    }

    private fun casco(p: List<FloatArray>): List<FloatArray> {
        val s = p.sortedWith(compareBy({ it[0] }, { it[1] }))
        fun meio(l: List<FloatArray>): List<FloatArray> {
            val r = ArrayList<FloatArray>()
            for (q in l) {
                while (r.size >= 2 && (r[r.size - 1][0] - r[r.size - 2][0]) * (q[1] - r[r.size - 2][1]) - (r[r.size - 1][1] - r[r.size - 2][1]) * (q[0] - r[r.size - 2][0]) <= 0) r.removeAt(r.size - 1)
                r += q
            }
            return r.dropLast(1)
        }
        return meio(s) + meio(s.reversed())
    }

    // ---------- Leitura de uma linha ----------

    private fun ler(img: ImagemOcr, a: Caixa, suave: Int): LinhaOcr {
        val util = ceil(ALT * a.w / a.h).toInt().coerceIn(8, 3200)
        val larg = max(320, util)
        val e = FloatArray(3 * ALT * larg)
        val c = cos(a.ang); val s = sin(a.ang)
        val ex = a.w / util; val ey = a.h / ALT
        val ox = a.cx - a.w / 2 * c + a.h / 2 * s; val oy = a.cy - a.w / 2 * s - a.h / 2 * c
        amostrar(img, util, ALT, e, larg, suave) { x, y, p -> val u = (x + 0.5f) * ex; val v = (y + 0.5f) * ey; p[0] = ox + u * c - v * s; p[1] = oy + u * s + v * c }
        val r = OnnxTensor.createTensor(amb, FloatBuffer.wrap(e), longArrayOf(1, 3, ALT.toLong(), larg.toLong())).use { t ->
            rec.run(mapOf("x" to t)).use { r ->
                val o = r[0] as OnnxTensor
                val passos = o.info.shape[1].toInt(); val n = o.info.shape[2].toInt()
                val b = o.floatBuffer
                val linha = FloatArray(n)
                // Uma letra por pico; repetições seguidas são a mesma letra
                val pos = mutableListOf<Triple<Int, Float, Float>>()
                var ult = 0; var ini = 0; var conf = 0f
                fun solta(fim: Int) { if (ult != 0) pos += Triple(letras[ult], (ini + fim) / 2f, conf) }
                for (i in 0 until passos) {
                    b.get(linha)
                    var m = 0; var v = -1f
                    for (q in aceitas) if (linha[q] > v) { v = linha[q]; m = q }
                    if (m != ult) { solta(i); ult = m; ini = i; conf = v } else conf = max(conf, v)
                }
                solta(passos)
                pos to larg.toFloat() / passos * ex
            }
        }
        val (pos, k) = r
        // Espaço no começo ou no fim não é texto
        val p = pos.dropWhile { it.first == 32 }.dropLastWhile { it.first == 32 }
        if (p.isEmpty()) return LinhaOcr(emptyList(), 0f, a.cx, a.cy, a.w, a.h, a.ang)
        val meiaLetra = (if (p.size > 1) (p.last().second - p.first().second) / (p.size - 1) / 2 else 2f) * k
        val l = p.mapIndexed { i, (ch, x, _) ->
            // O marcador vazado de uma sublista parece um grau
            val sinal = if (i == 0 && ch == 0xB0 && p.size > 2 && Character.isLetter(p[if (p[1].first == 32) 2 else 1].first)) 0x2022 else ch
            LetraOcr(sinal, (if (i == 0) x * k - meiaLetra else (x + p[i - 1].second) / 2 * k).coerceIn(0f, a.w), (if (i == p.lastIndex) x * k + meiaLetra else (x + p[i + 1].second) / 2 * k).coerceIn(0f, a.w))
        }
        return LinhaOcr(l, p.sumOf { it.third.toDouble() }.toFloat() / p.size, a.cx, a.cy, a.w, a.h, a.ang)
    }

    /** A bolinha de uma lista é pequena demais para o detector: procura uma mancha redonda sozinha à esquerda da linha. */
    private fun comMarcador(img: ImagemOcr, l: LinhaOcr): LinhaOcr {
        val c = cos(l.ang); val s = sin(l.ang)
        val alcance = (l.h * 2.2f).toInt(); val alt = l.h.toInt()
        if (alt < 10 || l.letras.first().c == 0x2022) return l
        val ox = l.cx - l.w / 2 * c + l.h / 2 * s; val oy = l.cy - l.w / 2 * s - l.h / 2 * c
        fun luz(u: Float, v: Float): Int {
            var t = 0; var n = 0
            for (dy in -1..1) for (dx in -1..1) { val x = (ox + (u + dx) * c - (v + dy) * s).toInt(); val y = (oy + (u + dx) * s + (v + dy) * c).toInt(); if (x in 0 until img.w && y in 0 until img.h) { t += (img.px[y * img.w + x] shr 8) and 255; n++ } }
            return if (n == 0) 255 else t / n
        }
        val g = Array(alcance) { x -> IntArray(alt) { y -> luz(x - alcance.toFloat(), y.toFloat()) } }
        val todos = g.flatMap { it.asList() }.sorted()
        val papel = todos[todos.size * 3 / 4]
        if (papel - todos[todos.size / 200] < 60) return l
        val lim = papel - (papel - todos[0]) / 2
        val col = g.map { cc -> cc.count { it < lim } }
        var fim = alcance - 1
        while (fim >= 0 && col[fim] == 0) fim--
        if (fim < 0 || alcance - fim < l.h * 0.12f) return l
        var ini = fim
        while (ini > 0 && col[ini - 1] > 0) ini--
        // Tem que haver papel limpo dos dois lados, senão é o fim de outra palavra
        if (ini < l.h * 0.3f || (max(0, ini - (l.h * 0.6f).toInt()) until ini).any { col[it] > 0 }) return l
        val linhas = (0 until alt).filter { y -> (ini..fim).any { g[it][y] < lim } }
        val lw = fim - ini + 1; val lh = linhas.last() - linhas.first() + 1
        val meio = (linhas.first() + linhas.last()) / 2f / alt
        if (lw < l.h * 0.09f || lw > l.h * 0.42f || lh.toFloat() / lw !in 0.65f..1.5f || meio !in 0.3f..0.72f) return l
        val dx = (alcance - ini).toFloat()
        val novas = listOf(LetraOcr(0x2022, 0f, lw.toFloat()), LetraOcr(32, lw.toFloat(), dx)) + l.letras.map { LetraOcr(it.c, it.u0 + dx, it.u1 + dx) }
        return LinhaOcr(novas, l.confianca, l.cx - dx / 2 * c, l.cy - dx / 2 * s, l.w + dx, l.h, l.ang)
    }

    /**
     * Preenche [e] (canais azul, verde e vermelho, de -1 a 1) com [w] x [h] pontos da imagem. Quando a saída é
     * menor que a origem, tira a média de vários pontos para não serrilhar; [suave] borra mais um pouco.
     */
    private fun amostrar(img: ImagemOcr, w: Int, h: Int, e: FloatArray, passo: Int, suave: Int, onde: (Float, Float, FloatArray) -> Unit) {
        val a = FloatArray(2); val b = FloatArray(2); val d = FloatArray(2)
        onde(0f, 0f, a); onde(1f, 0f, b); onde(0f, 1f, d)
        val esc = hypot(b[0] - a[0], b[1] - a[1])
        val n = max(if (suave > 0) 3 else 1, ceil(esc - 0.05f).toInt()).coerceAtMost(6)
        // Distância entre as amostras, em pontos da saída
        val raio = if (suave > 0) max(1f, (0.8f + 0.7f * suave) * 2 / esc) else 1f
        val plano = e.size / 3
        val desl = FloatArray(n) { ((it + 0.5f) / n - 0.5f) * raio }
        for (y in 0 until h) for (x in 0 until w) {
            var r = 0f; var g = 0f; var bl = 0f
            for (j in desl) for (i in desl) {
                val sx = a[0] + (x + i) * (b[0] - a[0]) + (y + j) * (d[0] - a[0]) - 0.5f
                val sy = a[1] + (x + i) * (b[1] - a[1]) + (y + j) * (d[1] - a[1]) - 0.5f
                val fx = sx.coerceIn(0f, img.w - 1f); val fy = sy.coerceIn(0f, img.h - 1f)
                val x0 = fx.toInt(); val y0 = fy.toInt(); val x1 = min(x0 + 1, img.w - 1); val y1 = min(y0 + 1, img.h - 1)
                val tx = fx - x0; val ty = fy - y0
                fun soma(p: Int, q: Float) { r += ((p shr 16) and 255) * q; g += ((p shr 8) and 255) * q; bl += (p and 255) * q }
                soma(img.px[y0 * img.w + x0], (1 - tx) * (1 - ty)); soma(img.px[y0 * img.w + x1], tx * (1 - ty))
                soma(img.px[y1 * img.w + x0], (1 - tx) * ty); soma(img.px[y1 * img.w + x1], tx * ty)
            }
            val k = 1f / (n * n * 127.5f); val q = y * passo + x
            e[q] = bl * k - 1; e[plano + q] = g * k - 1; e[2 * plano + q] = r * k - 1
        }
    }

    private fun mediana(l: List<Float>) = l.sorted()[l.size / 2]

    private companion object {
        const val ALT = 48
        const val LADO_DET = 1600
    }
}
