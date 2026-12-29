// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.scanner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.scan.Pt
import com.docs.yrrc.scan.Quadro
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.Acao
import com.docs.yrrc.ui.common.BarraAcoes
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.G
import kotlin.math.min

/** Ajuste dos quatro cantos da folha na foto original, com lupa enquanto o dedo está no canto. */
@Composable
fun TelaCorte(vm: AppViewModel, tela: Tela.ScanCorte) {
    val e = vm.scanner
    val cs = MaterialTheme.colorScheme
    val p = remember { e.paginas.firstOrNull { it.id == tela.pagina } }
    if (p == null) { androidx.compose.runtime.LaunchedEffect(Unit) { vm.voltar() }; return }
    var q by remember { mutableStateOf(p.quadro) }
    val foto by produceState<ImageBitmap?>(null) { value = e.original(p, 2000)?.asImageBitmap() }
    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            BotaoIcone(G.Back, { vm.voltar() }, descricao = "Voltar")
            Spacer(Modifier.width(4.dp))
            Text("Recortar", Modifier.weight(1f), fontSize = 19.sp, color = cs.onBackground, maxLines = 1)
            Button({ if (q != p.quadro) e.mudar(p.id) { it.copy(quadro = q) }; vm.voltar() }) { Text("Concluir", fontSize = 16.sp) }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            foto?.let { Cantos(it, q) { n -> q = n } } ?: CircularProgressIndicator()
        }
        BarraAcoes(listOf(
            Acao(G.Auto, "Automático", p.achado != null) { p.achado?.let { q = it } },
            Acao(G.Expand, "Foto inteira") { q = Quadro.INTEIRO },
        ), Modifier.padding(vertical = 10.dp))
    }
}

/** Onde a foto cai dentro da área, com folga para os cantos ficarem alcançáveis. */
private fun encaixe(img: ImageBitmap, w: Float, h: Float, folga: Float): Rect {
    val k = min((w - 2 * folga) / img.width, (h - 2 * folga) / img.height)
    val lw = img.width * k; val lh = img.height * k
    return Rect(Offset((w - lw) / 2, (h - lh) / 2), Size(lw, lh))
}

@Composable
private fun Cantos(img: ImageBitmap, q: Quadro, mudar: (Quadro) -> Unit) {
    val cor = MaterialTheme.colorScheme.primary
    val atual by androidx.compose.runtime.rememberUpdatedState(q)
    val aplicar by androidx.compose.runtime.rememberUpdatedState(mudar)
    // De 0 a 3 são os cantos; de 4 a 7, os lados
    var pego by remember { mutableIntStateOf(-1) }
    Canvas(
        Modifier.fillMaxSize().systemGestureExclusion().semantics { contentDescription = "Arraste os cantos para ajustar o recorte" }.pointerInput(img) {
            val folga = 24.dp.toPx()
            detectDragGestures(
                onDragStart = { o ->
                    val r = encaixe(img, size.width.toFloat(), size.height.toFloat(), folga)
                    val c = atual.cantos.map { Offset(r.left + it.x * r.width, r.top + it.y * r.height) }
                    val alcas = c + c.indices.map { (c[it] + c[(it + 1) % 4]) / 2f }
                    // Os cantos têm preferência sobre os lados
                    pego = alcas.indices.minBy { (alcas[it] - o).getDistance() + if (it > 3) 16.dp.toPx() else 0f }.takeIf { (alcas[it] - o).getDistance() < 56.dp.toPx() } ?: -1
                },
                onDragEnd = { pego = -1 }, onDragCancel = { pego = -1 },
            ) { m, d ->
                if (pego < 0) return@detectDragGestures
                m.consume()
                val r = encaixe(img, size.width.toFloat(), size.height.toFloat(), folga)
                val dx = d.x / r.width; val dy = d.y / r.height
                fun andar(z: Quadro, i: Int) = z.cantos[i].let { z.trocar(i, Pt((it.x + dx).coerceIn(0f, 1f), (it.y + dy).coerceIn(0f, 1f))) }
                val n = if (pego < 4) andar(atual, pego) else andar(andar(atual, pego - 4), (pego - 3) % 4)
                if (n.convexo() && n.area() > 0.004f) aplicar(n)
            }
        },
    ) {
        val r = encaixe(img, size.width, size.height, 24.dp.toPx())
        val c = q.cantos.map { Offset(r.left + it.x * r.width, r.top + it.y * r.height) }
        val forma = Path().apply { c.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
        drawImage(img, dstOffset = IntOffset(r.left.toInt(), r.top.toInt()), dstSize = IntSize(r.width.toInt(), r.height.toInt()))
        clipPath(forma, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.5f), r.topLeft, r.size) }
        drawPath(forma, cor, style = Stroke(2.5.dp.toPx()))
        c.forEachIndexed { i, o ->
            val meio = (o + c[(i + 1) % 4]) / 2f
            drawCircle(cor, 5.dp.toPx(), meio)
            if (pego != i) { drawCircle(Color.White, 11.dp.toPx(), o); drawCircle(cor, 11.dp.toPx(), o, style = Stroke(3.dp.toPx())) }
            else drawCircle(cor, 14.dp.toPx(), o, style = Stroke(2.dp.toPx()))
        }
        if (pego in 0..3) {
            // Lupa no alto, do lado contrário ao do dedo, para a mão não cobrir
            val raio = 62.dp.toPx(); val o = c[pego]; val zoom = 3f
            val centro = Offset(if (o.x > size.width / 2) raio + 14.dp.toPx() else size.width - raio - 14.dp.toPx(), raio + 10.dp.toPx())
            val aro = Path().apply { addOval(Rect(centro, raio)) }
            clipPath(aro) {
                drawRect(Color.Black, centro - Offset(raio, raio), Size(raio * 2, raio * 2))
                withTransform({ translate(centro.x - o.x, centro.y - o.y); scale(zoom, zoom, o) }) {
                    drawImage(img, dstOffset = IntOffset(r.left.toInt(), r.top.toInt()), dstSize = IntSize(r.width.toInt(), r.height.toInt()))
                    drawPath(forma, cor, style = Stroke(1.2.dp.toPx()))
                }
                drawCircle(cor, 3.dp.toPx(), centro)
            }
            drawPath(aro, Color.White, style = Stroke(3.dp.toPx()))
        }
    }
}
