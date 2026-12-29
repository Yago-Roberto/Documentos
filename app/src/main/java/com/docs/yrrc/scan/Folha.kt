// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.scan

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Pt(val x: Float, val y: Float)

/** Os quatro cantos da folha, de 0 a 1 na imagem em pé, na ordem: alto à esquerda, alto à direita, baixo à direita, baixo à esquerda. */
data class Quadro(val a: Pt, val b: Pt, val c: Pt, val d: Pt) {
    val cantos get() = listOf(a, b, c, d)

    fun trocar(i: Int, p: Pt) = cantos.toMutableList().also { it[i] = p }.let { Quadro(it[0], it[1], it[2], it[3]) }

    /** Maior distância entre cantos iguais, para saber se a folha está parada. */
    fun distancia(o: Quadro) = cantos.zip(o.cantos).maxOf { (p, q) -> hypot(p.x - q.x, p.y - q.y) }

    fun area() = cantos.indices.sumOf { i ->
        val p = cantos[i]; val q = cantos[(i + 1) % 4]; (p.x * q.y - q.x * p.y).toDouble()
    }.toFloat() / 2

    /** Sem lados cruzados nem cantos para dentro. */
    fun convexo(): Boolean = cantos.indices.all { i ->
        val p = cantos[i]; val q = cantos[(i + 1) % 4]; val r = cantos[(i + 2) % 4]
        (q.x - p.x) * (r.y - q.y) - (q.y - p.y) * (r.x - q.x) > 0
    }

    companion object {
        val INTEIRO = Quadro(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f))
    }
}

/** Imagem pequena em cores, um inteiro ARGB por pixel. */
class Imagem(val w: Int, val h: Int, val px: IntArray)

/**
 * Acha a folha numa foto. Procura as retas mais fortes da imagem e experimenta os quadriláteros que elas
 * formam: vence o que tem borda de verdade ao longo dos quatro lados, papel mais claro ou diferente do lado
 * de dentro, e lados que terminam nos cantos em vez de seguir em frente.
 */
object Folha {
    /** Lado maior da imagem em que a procura é feita. Mais que isso só traz ruído do texto e da mesa. */
    const val LADO = 320

    private const val ANGULOS = 180
    private const val RETAS = 14

    private class Reta(val ang: Int, val rho: Float) {
        val c = cos(ang * PI / ANGULOS).toFloat(); val s = sin(ang * PI / ANGULOS).toFloat()
    }

    /** Folha achada e a confiança nela, de 0 a 1. */
    class Achado(val quadro: Quadro, val nota: Float)

    fun achar(orig: Imagem): Achado? {
        val m = reduzir(orig, LADO)
        val w = m.w; val h = m.h
        val canais = Array(3) { k -> suavizar(FloatArray(w * h) { (m.px[it] shr (8 * k) and 255).toFloat() }, w, h) }

        // Gradiente do canal mais forte em cada ponto: papel branco em mesa clara aparece melhor num canal só
        val gx = FloatArray(w * h); val gy = FloatArray(w * h); val g = FloatArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            for (v in canais) {
                val dx = (v[i + 1] - v[i - 1]) * 2 + v[i - w + 1] - v[i - w - 1] + v[i + w + 1] - v[i + w - 1]
                val dy = (v[i + w] - v[i - w]) * 2 + v[i + w - 1] - v[i - w - 1] + v[i + w + 1] - v[i - w + 1]
                val n = hypot(dx, dy)
                if (n > g[i]) { g[i] = n; gx[i] = dx; gy[i] = dy }
            }
        }
        // Força relativa ao que há em volta: uma borda fraca em mesa lisa vale tanto quanto uma forte
        val media = media(g, w, h, max(w, h) / 16)
        val f = FloatArray(w * h) { if (g[it] < 10f) 0f else min(1f, g[it] / (1.5f * media[it] + 14f)) }

        val retas = hough(f, gx, gy, w, h)
        if (retas.size < 4) return null
        var melhor: Array<FloatArray>? = null; var nota = 0f
        for (i in retas.indices) for (j in i + 1 until retas.size) {
            if (!opostas(retas[i], retas[j])) continue
            for (k in retas.indices) for (l in k + 1 until retas.size) {
                if (k == i || k == j || l == i || l == j || !opostas(retas[k], retas[l]) || dif(retas[i], retas[k]) < 45) continue
                if (k < i) continue // o mesmo par já foi visto ao contrário
                val q = cantos(retas[i], retas[j], retas[k], retas[l], w, h) ?: continue
                val n = avaliar(q, f, gx, gy, canais, w, h, nota)
                if (n > nota) { nota = n; melhor = q }
            }
        }
        val q = melhor ?: return null
        if (nota < 0.5f) return null
        val fino = afinar(q, g, w, h)
        return Achado(ordenar(fino.map { Pt((it[0] + 0.5f) / w, (it[1] + 0.5f) / h) }), min(1f, nota))
    }

    fun reduzir(o: Imagem, lado: Int): Imagem {
        val k = lado.toFloat() / max(o.w, o.h)
        if (k >= 1f) return o
        val w = max(1, (o.w * k).toInt()); val h = max(1, (o.h * k).toInt())
        val r = IntArray(w * h)
        for (y in 0 until h) {
            val y0 = y * o.h / h; val y1 = max(y0 + 1, (y + 1) * o.h / h)
            for (x in 0 until w) {
                val x0 = x * o.w / w; val x1 = max(x0 + 1, (x + 1) * o.w / w)
                var a = 0; var b = 0; var c = 0; var n = 0
                for (v in y0 until y1) for (u in x0 until x1) { val p = o.px[v * o.w + u]; a += p shr 16 and 255; b += p shr 8 and 255; c += p and 255; n++ }
                r[y * w + x] = (255 shl 24) or (a / n shl 16) or (b / n shl 8) or (c / n)
            }
        }
        return Imagem(w, h, r)
    }

    /** Média 5x5 aproximada por dois filtros [1 2 1]: apaga as letras e mantém a borda da folha. */
    private fun suavizar(v: FloatArray, w: Int, h: Int): FloatArray {
        var a = v; var b = FloatArray(v.size)
        repeat(2) {
            for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; b[i] = (a[y * w + max(0, x - 1)] + 2 * a[i] + a[y * w + min(w - 1, x + 1)]) / 4 }
            val c = FloatArray(v.size)
            for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; c[i] = (b[max(0, y - 1) * w + x] + 2 * b[i] + b[min(h - 1, y + 1) * w + x]) / 4 }
            a = c; b = FloatArray(v.size)
        }
        return a
    }

    private fun media(v: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val s = DoubleArray((w + 1) * (h + 1))
        for (y in 0 until h) { var l = 0.0; for (x in 0 until w) { l += v[y * w + x]; s[(y + 1) * (w + 1) + x + 1] = s[y * (w + 1) + x + 1] + l } }
        return FloatArray(v.size) { i ->
            val x = i % w; val y = i / w
            val x0 = max(0, x - r); val x1 = min(w, x + r + 1); val y0 = max(0, y - r); val y1 = min(h, y + r + 1)
            ((s[y1 * (w + 1) + x1] - s[y0 * (w + 1) + x1] - s[y1 * (w + 1) + x0] + s[y0 * (w + 1) + x0]) / ((x1 - x0) * (y1 - y0))).toFloat()
        }
    }

    /** Retas mais votadas. Cada ponto só vota nas direções próximas do seu gradiente. */
    private fun hough(f: FloatArray, gx: FloatArray, gy: FloatArray, w: Int, h: Int): List<Reta> {
        val diag = hypot(w.toFloat(), h.toFloat()).toInt() + 2
        val nr = 2 * diag
        val votos = FloatArray(ANGULOS * nr)
        val c = FloatArray(ANGULOS) { cos(it * PI / ANGULOS).toFloat() }; val s = FloatArray(ANGULOS) { sin(it * PI / ANGULOS).toFloat() }
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x; if (f[i] < 0.35f) continue
            val a = Math.round(Math.toDegrees(kotlin.math.atan2(gy[i], gx[i]).toDouble()) * ANGULOS / 180).toInt()
            for (d in -4..4) {
                val t = Math.floorMod(a + d, ANGULOS)
                val r = Math.round(x * c[t] + y * s[t]) + diag
                votos[t * nr + r] += f[i]
            }
        }
        // Junta linhas vizinhas: a borda real nunca cai numa linha só
        val soma = FloatArray(votos.size)
        for (t in 0 until ANGULOS) for (r in 1 until nr - 1) soma[t * nr + r] = votos[t * nr + r] + 0.6f * (votos[t * nr + r - 1] + votos[t * nr + r + 1])
        val minimo = min(w, h) * 0.16f
        val ordem = soma.indices.filter { soma[it] > minimo }.sortedByDescending { soma[it] }
        val r = ArrayList<Reta>()
        // Metade das vagas para cada direção, senão um texto com muitas linhas ocupa todas
        var deitadas = 0; var empe = 0
        for (i in ordem) {
            val t = i / nr; val rho = (i % nr - diag).toFloat()
            val deitada = t in ANGULOS / 4 until 3 * ANGULOS / 4
            if ((if (deitada) deitadas else empe) >= RETAS) continue
            val nova = Reta(t, rho)
            if (r.any { parecidas(it, nova, w, h) }) continue
            r += nova; if (deitada) deitadas++ else empe++
            if (deitadas >= RETAS && empe >= RETAS) break
        }
        return r
    }

    private fun dif(a: Reta, b: Reta): Int { val d = abs(a.ang - b.ang); return min(d, ANGULOS - d) }

    /** Mesma reta, medida pela distância entre elas no meio da imagem. */
    private fun parecidas(a: Reta, b: Reta, w: Int, h: Int): Boolean {
        if (dif(a, b) > 9) return false
        val x = w / 2f; val y = h / 2f
        val da = a.rho - x * a.c - y * a.s; var db = b.rho - x * b.c - y * b.s
        if (a.c * b.c + a.s * b.s < 0) db = -db
        return abs(da - db) < 5 + dif(a, b) * 0.4f
    }

    private fun opostas(a: Reta, b: Reta) = dif(a, b) <= 32

    private fun cruzar(a: Reta, b: Reta): FloatArray? {
        val det = a.c * b.s - b.c * a.s
        if (abs(det) < 0.2f) return null
        return floatArrayOf((a.rho * b.s - b.rho * a.s) / det, (a.c * b.rho - b.c * a.rho) / det)
    }

    private fun cantos(a: Reta, b: Reta, c: Reta, d: Reta, w: Int, h: Int): Array<FloatArray>? {
        val q = arrayOf(cruzar(a, c) ?: return null, cruzar(c, b) ?: return null, cruzar(b, d) ?: return null, cruzar(d, a) ?: return null)
        val mx = w * 0.04f; val my = h * 0.04f
        if (q.any { it[0] < -mx || it[1] < -my || it[0] > w + mx || it[1] > h + my }) return null
        var area = 0f; var sinal = 0
        for (i in 0..3) {
            val p = q[i]; val r = q[(i + 1) % 4]; val t = q[(i + 2) % 4]
            area += p[0] * r[1] - r[0] * p[1]
            val ux = p[0] - r[0]; val uy = p[1] - r[1]; val vx = t[0] - r[0]; val vy = t[1] - r[1]
            val z = ux * vy - uy * vx
            val s = if (z > 0) 1 else -1
            if (sinal == 0) sinal = s else if (s != sinal) return null
            val co = (ux * vx + uy * vy) / (hypot(ux, uy) * hypot(vx, vy) + 1e-6f)
            val ang = Math.toDegrees(acos(co.coerceIn(-1f, 1f)).toDouble())
            if (ang < 50 || ang > 130) return null
        }
        if (abs(area) / 2 < 0.03f * w * h) return null
        return q
    }

    private fun avaliar(q: Array<FloatArray>, f: FloatArray, gx: FloatArray, gy: FloatArray, canais: Array<FloatArray>, w: Int, h: Int, aVencer: Float): Float {
        val mx = (q[0][0] + q[1][0] + q[2][0] + q[3][0]) / 4; val my = (q[0][1] + q[1][1] + q[2][1] + q[3][1]) / 4
        var pior = 1f; var total = 0f; var sobra = 0f; var contraste = 0f; var claros = 0f; var escuros = 0f
        for (i in 0..3) {
            val p = q[i]; val r = q[(i + 1) % 4]
            val comp = hypot(r[0] - p[0], r[1] - p[1]); if (comp < 12) return 0f
            val ux = (r[0] - p[0]) / comp; val uy = (r[1] - p[1]) / comp
            // Normal para dentro da folha
            var nx = -uy; var ny = ux
            if ((mx - p[0]) * nx + (my - p[1]) * ny < 0) { nx = -nx; ny = -ny }
            val n = max(10, (comp / 3).toInt())
            var bom = 0f; var visto = 0; val difs = FloatArray(3); var claro = 0f
            for (k in 0 until n) {
                val t = comp * (k + 0.5f) / n
                val x = p[0] + ux * t; val y = p[1] + uy * t
                if (x < 2 || y < 2 || x > w - 3 || y > h - 3) continue
                visto++
                var m = 0f
                for (o in -2..2) {
                    val xi = Math.round(x + nx * o); val yi = Math.round(y + ny * o)
                    if (xi < 1 || yi < 1 || xi > w - 2 || yi > h - 2) continue
                    val j = yi * w + xi; if (f[j] <= 0f) continue
                    val al = abs(gx[j] * nx + gy[j] * ny) / (hypot(gx[j], gy[j]) + 1e-3f)
                    m = max(m, f[j] * max(0f, (al - 0.7f) / 0.3f) * (1f - 0.12f * abs(o)))
                }
                bom += min(1f, m * 1.35f)
                val xa = (x + nx * 5).toInt().coerceIn(0, w - 1); val ya = (y + ny * 5).toInt().coerceIn(0, h - 1)
                val xb = (x - nx * 5).toInt().coerceIn(0, w - 1); val yb = (y - ny * 5).toInt().coerceIn(0, h - 1)
                for (c in 0..2) { val d = canais[c][ya * w + xa] - canais[c][yb * w + xb]; difs[c] += d; claro += d }
            }
            // Lado na beira da foto: a folha saiu do quadro. Vale pouco, mas não descarta
            val lado = if (visto < n / 3) 0.35f else bom / visto
            pior = min(pior, lado); total += lado
            if (visto > 0) {
                val e = sqrt(difs.sumOf { (it / visto).toDouble() * (it / visto) }).toFloat()
                val forca = min(1f, e / 30f)
                contraste += forca
                if (claro > 0) claros += forca else escuros += forca
            }
            // A borda da folha acaba no canto; uma linha de tabela ou da mesa costuma seguir
            for (s in intArrayOf(-1, 1)) {
                val o = if (s < 0) p else r
                var seg = 0f; var c = 0
                for (k in 4..14 step 2) {
                    val x = Math.round(o[0] + ux * s * k); val y = Math.round(o[1] + uy * s * k)
                    if (x < 2 || y < 2 || x > w - 3 || y > h - 3) continue
                    val j = y * w + x; c++
                    val al = abs(gx[j] * nx + gy[j] * ny) / (hypot(gx[j], gy[j]) + 1e-3f)
                    if (al > 0.9f) seg += f[j]
                }
                if (c > 0) sobra += seg / c
            }
            if (i < 3 && pior < 0.12f) return 0f
        }
        var area = 0f
        for (i in 0..3) { val p = q[i]; val r = q[(i + 1) % 4]; area += p[0] * r[1] - r[0] * p[1] }
        area = abs(area) / 2 / (w * h)
        // Papel claro por dentro de um lado e escuro no outro: um dos lados é da mesa, não da folha
        val discorda = min(claros, escuros) / 4
        val papel = if (claros >= escuros) 0.10f else 0f
        return (0.42f * total / 4 + 0.28f * pior + 0.16f * contraste / 4 + papel + 0.25f * min(1f, sqrt(area) / 0.7f) - 0.35f * discorda - 0.80f * sobra / 8) / 1.21f
    }

    /** Encosta cada lado no ponto exato da borda e refaz os cantos, para o corte não deixar sobra da mesa. */
    private fun afinar(q: Array<FloatArray>, g: FloatArray, w: Int, h: Int): List<FloatArray> {
        val lados = (0..3).map { i ->
            val p = q[i]; val r = q[(i + 1) % 4]
            val comp = hypot(r[0] - p[0], r[1] - p[1]); val ux = (r[0] - p[0]) / comp; val uy = (r[1] - p[1]) / comp
            val nx = -uy; val ny = ux
            var st = 0.0; var so = 0.0; var stt = 0.0; var sto = 0.0; var s = 0.0
            val n = max(10, comp.toInt() / 2)
            for (k in 0 until n) {
                val t = comp * (0.05f + 0.9f * k / (n - 1))
                var melhor = 0f; var oo = 0f; var soma = 0f; var mom = 0f
                for (o in -4..4) {
                    val x = p[0] + ux * t + nx * o; val y = p[1] + uy * t + ny * o
                    val v = amostra(g, w, h, x, y)
                    if (v > melhor) { melhor = v; oo = o.toFloat() }
                }
                if (melhor < 12f) continue
                for (o in -1..1) { val v = amostra(g, w, h, p[0] + ux * t + nx * (oo + o), p[1] + uy * t + ny * (oo + o)); soma += v; mom += v * (oo + o) }
                val of = if (soma > 0) mom / soma else oo
                val pe = min(60f, melhor) / (1.0 + abs(of) * 0.5)
                s += pe; st += pe * t; so += pe * of; stt += pe * t * t; sto += pe * t * of
            }
            val det = s * stt - st * st
            if (s <= 0 || abs(det) < 1e-3) return@map floatArrayOf(p[0], p[1], ux, uy)
            val b = ((s * sto - st * so) / det).coerceIn(-0.06, 0.06); val a = (so - b * st) / s
            val x0 = p[0] + nx * a.toFloat(); val y0 = p[1] + ny * a.toFloat()
            floatArrayOf(x0, y0, ux + nx * b.toFloat(), uy + ny * b.toFloat())
        }
        return (0..3).map { i ->
            val a = lados[(i + 3) % 4]; val b = lados[i]
            val det = a[2] * b[3] - a[3] * b[2]
            if (abs(det) < 0.2f) q[i] else {
                val t = ((b[0] - a[0]) * b[3] - (b[1] - a[1]) * b[2]) / det
                val x = a[0] + a[2] * t; val y = a[1] + a[3] * t
                if (hypot(x - q[i][0], y - q[i][1]) > 9) q[i] else floatArrayOf(x, y)
            }
        }
    }

    private fun amostra(v: FloatArray, w: Int, h: Int, x: Float, y: Float): Float {
        if (x < 0 || y < 0 || x >= w - 1 || y >= h - 1) return 0f
        val i = x.toInt(); val j = y.toInt(); val a = x - i; val b = y - j; val o = j * w + i
        return (v[o] * (1 - a) + v[o + 1] * a) * (1 - b) + (v[o + w] * (1 - a) + v[o + w + 1] * a) * b
    }

    /** Começa pelo canto mais perto do alto à esquerda e segue no sentido do relógio. */
    fun ordenar(p: List<Pt>): Quadro {
        val cx = p.map { it.x }.average(); val cy = p.map { it.y }.average()
        val r = p.sortedBy { kotlin.math.atan2(it.y - cy, it.x - cx) }
        val i = r.indices.minBy { r[it].x + r[it].y }
        fun em(k: Int) = r[(i + k) % 4].let { Pt(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
        return Quadro(em(0), em(1), em(2), em(3))
    }

    /**
     * Largura dividida pela altura da folha de verdade, descontando a perspectiva. Supõe o centro da foto no
     * eixo da lente. Perto de A4, usa A4 exato, porque é o que quase sempre está na mesa.
     */
    fun proporcao(q: Quadro, w: Int, h: Int): Float {
        val cx = w / 2.0; val cy = h / 2.0
        fun v(p: Pt) = doubleArrayOf(p.x * w - cx, p.y * h - cy, 1.0)
        fun cruz(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        fun esc(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        val m1 = v(q.a); val m2 = v(q.b); val m3 = v(q.d); val m4 = v(q.c)
        val simples = run {
            fun d(a: Pt, b: Pt) = hypot((a.x - b.x) * w, (a.y - b.y) * h)
            ((d(q.a, q.b) + d(q.d, q.c)) / (d(q.a, q.d) + d(q.b, q.c))).toDouble()
        }
        val k2 = esc(cruz(m1, m4), m3) / esc(cruz(m2, m4), m3)
        val k3 = esc(cruz(m1, m4), m2) / esc(cruz(m3, m4), m2)
        val n2 = DoubleArray(3) { k2 * m2[it] - m1[it] }; val n3 = DoubleArray(3) { k3 * m3[it] - m1[it] }
        var r = simples
        if (abs(n2[2]) > 0.02 && abs(n3[2]) > 0.02) {
            val f2 = -(n2[0] * n3[0] + n2[1] * n3[1]) / (n2[2] * n3[2])
            // Só confia numa lente plausível
            val rel = if (f2 > 0) sqrt(f2) / max(w, h) else 0.0
            if (rel in 0.5..1.6) r = sqrt((n2[0] * n2[0] / f2 + n2[1] * n2[1] / f2 + n2[2] * n2[2]) / (n3[0] * n3[0] / f2 + n3[1] * n3[1] / f2 + n3[2] * n3[2]))
        } else if (max(abs(n2[2]), abs(n3[2])) > 0.02) {
            // Inclinada num sentido só: usa a lente comum dos celulares
            val f = 0.8 * max(w, h); val f2 = f * f
            r = sqrt((n2[0] * n2[0] / f2 + n2[1] * n2[1] / f2 + n2[2] * n2[2]) / (n3[0] * n3[0] / f2 + n3[1] * n3[1] / f2 + n3[2] * n3[2]))
        }
        if (!r.isFinite() || r / simples > 1.7 || simples / r > 1.7) r = simples
        val a4 = 1 / sqrt(2.0)
        return (when { abs(r / a4 - 1) < 0.05 -> a4; abs(r * a4 - 1) < 0.05 -> 1 / a4; else -> r }).toFloat()
    }
}
