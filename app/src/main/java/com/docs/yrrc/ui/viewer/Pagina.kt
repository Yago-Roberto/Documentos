// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.docs.yrrc.doc.TamanhoPagina
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon

internal val inverter = ColorFilter.colorMatrix(
    ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
)

/** Cliques seguidos do mouse no mesmo lugar. */
private class Cliques {
    var n = 0
    private var quando = 0L
    private var onde = Offset.Zero
    fun contar(t: Long, p: Offset, folga: Float): Int {
        val seguido = t - quando < 350 && (p - onde).getDistance() < folga
        quando = t; onde = p
        return if (seguido) n + 1 else 1
    }
}

/** Limite de pixels por página desenhada, para não estourar a memória com zoom alto. */
private const val MAX_PIXELS = 10_000_000f

/**
 * Uma página do documento. [largura] é a largura na tela (já com o zoom) e [larguraPx] a mesma em pixels.
 */
@Composable
fun Pagina(
    e: EstadoLeitor,
    i: Int,
    largura: Dp,
    larguraPx: Float,
    noturno: Boolean,
    aoTocarVazio: () -> Unit,
    aoDuploToque: (Offset) -> Unit,
    aoSegurar: (Offset, Float, Boolean) -> Unit,
    aoLevar: () -> Unit,
    aoPedirTexto: (Offset, Float) -> Unit,
    aoPedirAssinatura: () -> Unit,
) {
    val doc = e.doc ?: return
    val tam = doc.paginas[i]
    val proporcao = tam.altura / tam.largura
    // Largura do desenho em pixels: arredondada para não redesenhar a cada passo do zoom
    val alvo = run {
        val maxLarg = sqrt(MAX_PIXELS / proporcao)
        (min(larguraPx, maxLarg) / 96f).roundToInt().coerceAtLeast(1) * 96
    }
    val versao = e.versoes[i] ?: 0
    var bmp by remember(i) { mutableStateOf<Bitmap?>(null) }
    var bmpVersao by remember(i) { mutableStateOf(-1) }

    LaunchedEffect(alvo, versao) {
        val pronto = doc.emCache(i, alvo, versao)
        if (pronto != null) { bmp = pronto; bmpVersao = versao; return@LaunchedEffect }
        if (bmp != null && bmpVersao == versao) delay(140) // espera o zoom parar
        runCatching { doc.desenhar(i, alvo, versao) }.onSuccess { bmp = it; bmpVersao = versao }
    }

    val escala = larguraPx / tam.largura // pixels da tela por ponto da página
    val tracos = remember(i) { mutableStateListOf<List<Offset>>() }
    var atual by remember(i) { mutableStateOf<List<Offset>>(emptyList()) }
    var marcaIni by remember(i) { mutableStateOf<Offset?>(null) }
    var marcaFim by remember(i) { mutableStateOf<Offset?>(null) }
    val ferramenta = e.ferramenta
    val cliques = remember(i) { Cliques() }
    val ponteiro = when (ferramenta) {
        null, Ferr.MARCAR, Ferr.TEXTO -> PointerIcon.Text
        Ferr.CANETA, Ferr.TARJAR, Ferr.MEDIR -> PointerIcon.Crosshair
        else -> PointerIcon.Default
    }

    if (ferramenta == Ferr.MEDIR) LaunchedEffect(i, versao) { e.prepararMedida(i) }

    val gestos = when (ferramenta) {
        Ferr.CANETA -> Modifier.pointerInput(i, ferramenta, escala) {
            awaitEachGesture {
                val d = awaitFirstDown()
                // A borracha é o outro lado de algumas canetas
                if (d.type == PointerType.Eraser) { d.consume(); e.apagarEm(i, d.position, escala); return@awaitEachGesture }
                val stylus = d.type == PointerType.Stylus
                if (stylus) e.comStylus = true else if (e.comStylus && d.type == PointerType.Touch) return@awaitEachGesture
                // A caneta risca desde o primeiro ponto; o dedo precisa andar um pouco, para não confundir com um toque
                val s = (if (stylus) d.also { it.consume() } else awaitTouchSlopOrCancellation(d.id) { c, _ -> c.consume() }) ?: return@awaitEachGesture
                atual = listOf(d.position)
                val inteiro = drag(s.id) { c -> atual = atual + c.historical.map { it.position } + c.position; c.consume() }
                if (inteiro && atual.size > 1) { tracos.add(atual); e.caneta(i, tracos.toList(), escala); tracos.clear() }
                atual = emptyList()
            }
        }
        // A escala entra na chave: sem ela, depois de um zoom o toque cairia no lugar errado da página
        Ferr.MARCAR, Ferr.TARJAR -> Modifier.pointerInput(i, ferramenta, escala) {
            detectDragGestures(
                onDragStart = { marcaIni = it; marcaFim = it },
                onDrag = { ch, _ -> marcaFim = ch.position; ch.consume() },
                onDragEnd = {
                    val a = marcaIni; val b = marcaFim
                    marcaIni = null; marcaFim = null
                    if (a != null && b != null) { if (ferramenta == Ferr.TARJAR) e.tarjar(i, a, b, escala) else e.marcar(i, a, b, escala) }
                },
                onDragCancel = { marcaIni = null; marcaFim = null },
            )
        }
        Ferr.TEXTO -> Modifier.pointerInput(i, ferramenta, escala) {
            detectTapGestures(onTap = { aoPedirTexto(it, escala) })
        }
        Ferr.ASSINAR -> Modifier.pointerInput(i, ferramenta, escala) {
            detectTapGestures(onTap = { if (e.temAssinatura) e.porAssinatura(i, it, escala) else aoPedirAssinatura() })
        }
        Ferr.APAGAR -> Modifier.pointerInput(i, ferramenta, escala) {
            detectTapGestures(onTap = { e.apagarEm(i, it, escala) })
        }
        // Tocar põe um ponto; sem soltar o dedo, dá para levá-lo ao lugar certo. Com dois dedos, o zoom continua valendo
        Ferr.MEDIR -> Modifier.pointerInput(i, ferramenta, escala) {
            val alcance = 14.dp.toPx()
            awaitEachGesture {
                val d = awaitFirstDown()
                val ps = awaitLongPressOrCancellation(d.id)
                if (ps != null) {
                    e.pontoDaMedida(i, ps.position, escala, alcance)
                    drag(ps.id) { e.moverPontoDaMedida(i, it.position, escala, alcance); it.consume() }
                    currentEvent.changes.forEach { it.consume() }
                } else if (currentEvent.changes.size == 1 && currentEvent.changes[0].let { it.changedToUp() }) e.pontoDaMedida(i, d.position, escala, alcance)
            }
        }
        null -> Modifier.pointerInput(i, escala) {
            detectTapGestures(
                onTap = { if (cliques.n > 1) Unit else if (e.selecao != null) e.selecao = null else e.tocar(i, it, escala, aoTocarVazio) },
                onDoubleTap = { aoDuploToque(it) },
            )
        }.pointerInput(i, escala) {
            // Segurar seleciona a palavra; sem soltar o dedo, arrastar aumenta a seleção
            awaitEachGesture {
                val d = awaitFirstDown()
                val mouse = d.type == PointerType.Mouse
                cliques.n = if (mouse) cliques.contar(d.uptimeMillis, d.position, viewConfiguration.touchSlop) else 0
                if (mouse && currentEvent.buttons.isSecondaryPressed) {
                    d.consume(); if (!e.naSelecao(i, d.position, escala)) aoSegurar(d.position, escala, false)
                    return@awaitEachGesture
                }
                if (mouse && currentEvent.keyboardModifiers.isShiftPressed && e.selecao?.pagina == i) {
                    d.consume(); cliques.n = 2; e.estenderAte(d.position, escala)
                    return@awaitEachGesture
                }
                // Dois cliques pegam a palavra e três, o parágrafo
                if (cliques.n > 1) {
                    d.consume(); aoSegurar(d.position, escala, cliques.n > 2)
                    drag(d.id) { e.estender(i, it.position, escala); it.consume() }
                    return@awaitEachGesture
                }
                // Com o mouse, arrastar já seleciona: ele rola a página pela roda, não pelo arrasto
                val s = (if (mouse) awaitTouchSlopOrCancellation(d.id) { c, _ -> c.consume() } else awaitLongPressOrCancellation(d.id)) ?: return@awaitEachGesture
                // Segurar em cima do que já está selecionado leva o texto, até para outro app
                if (e.naSelecao(i, d.position, escala)) { s.consume(); aoLevar(); return@awaitEachGesture }
                aoSegurar(if (mouse) d.position else s.position, escala, false)
                drag(s.id) { e.estender(i, it.position, escala); it.consume() }
                currentEvent.changes.forEach { it.consume() } // para o toque comum não valer também
            }
        }
    }

    Box(Modifier.fillMaxWidth().height(largura * proporcao).background(if (noturno) Color(0xFF111111) else Color.White)
        .pointerHoverIcon(ponteiro).then(gestos)) {
        bmp?.let {
            Image(
                it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
                colorFilter = if (noturno) inverter else null,
            )
        }
        val acertos = e.acertos
        val atualAcerto = e.acertos.getOrNull(e.acertoAtual)
        val corTraco = e.cor(Ferr.CANETA).cor
        val corMarca = e.cor(Ferr.MARCAR).cor
        val sel = e.selecao?.takeIf { it.pagina == i }
        val faixas = remember(sel) { sel?.let { it.texto.faixas(it.ini, it.fim) }.orEmpty() }
        val corSelecao = MaterialTheme.colorScheme.primary
        val forma = remember(faixas, escala) { if (faixas.isEmpty()) null else umaForma(faixas, tam, escala) }
        Canvas(Modifier.fillMaxSize()) {
            // Resultados da busca
            acertos.forEach { a ->
                if (a.pagina != i) return@forEach
                val cor = if (a === atualAcerto) Color(0xFFFF8A00) else Color(0xFFFFC400)
                a.quads.forEach { q ->
                    val x0 = (minOf(q.ul_x, q.ll_x) - tam.x0) * escala
                    val x1 = (maxOf(q.ur_x, q.lr_x) - tam.x0) * escala
                    val y0 = (minOf(q.ul_y, q.ur_y) - tam.y0) * escala
                    val y1 = (maxOf(q.ll_y, q.lr_y) - tam.y0) * escala
                    drawRect(cor.copy(alpha = 0.38f), Offset(x0, y0), Size(x1 - x0, y1 - y0))
                }
            }
            // Texto selecionado
            if (forma != null) drawIntoCanvas { c -> c.drawPath(forma, Paint().apply { color = corSelecao.copy(alpha = 0.3f); pathEffect = PathEffect.cornerPathEffect(3.dp.toPx()) }) }
            // Traço em andamento
            val st = Stroke(width = e.espessura * escala, cap = StrokeCap.Round, join = StrokeJoin.Round)
            (tracos + listOf(atual)).forEach { t ->
                if (t.size > 1) {
                    val p = Path().apply { moveTo(t[0].x, t[0].y); t.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(p, corTraco, style = st)
                }
            }
            // Medida em andamento
            e.medindo?.takeIf { it.first == i && ferramenta == Ferr.MEDIR }?.let { (_, l) ->
                val pts = l.map { Offset((it.first - tam.x0) * escala, (it.second - tam.y0) * escala) }
                val azul = Color(0xFF0F5FB8)
                pts.zipWithNext { p, q -> drawLine(azul, p, q, 2.dp.toPx(), StrokeCap.Round) }
                if (e.tipoMedida == com.docs.yrrc.doc.TipoMedida.AREA && pts.size > 2) {
                    drawPath(Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }, azul.copy(alpha = 0.15f))
                    drawLine(azul, pts.last(), pts[0], 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
                }
                pts.forEachIndexed { k, p ->
                    drawCircle(Color.White, 5.dp.toPx(), p); drawCircle(azul, 5.dp.toPx(), p, style = Stroke(2.dp.toPx()))
                    // Mira no último ponto, que é o que o dedo cobre
                    if (k == pts.lastIndex) drawCircle(azul.copy(alpha = 0.35f), 16.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
                }
            }
            // Faixa de marcação em andamento
            val a = marcaIni; val b = marcaFim
            if (a != null && b != null && ferramenta == Ferr.TARJAR) {
                val r = Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
                drawRect(Color.Black.copy(alpha = 0.55f), r.topLeft, r.size)
                drawRect(Color(0xFFFF8A00), r.topLeft, r.size, style = Stroke(1.5.dp.toPx()))
            } else if (a != null && b != null) {
                val r = Rect(minOf(a.x, b.x), minOf(a.y, b.y) - 8f * escala, maxOf(a.x, b.x), maxOf(a.y, b.y) + 8f * escala)
                drawRect(corMarca.copy(alpha = 0.35f), r.topLeft, r.size)
            }
        }
        if (faixas.isNotEmpty()) {
            Alca(e, true, faixas.first(), tam, escala, larguraPx)
            Alca(e, false, faixas.last(), tam, escala, larguraPx)
        }
        e.posta?.takeIf { it.pagina == i }?.let { AssinaturaSolta(e, it, escala, noturno) }
    }
}

/**
 * Uma figura só para a seleção inteira: pintar linha por linha deixaria mais escuro onde uma encosta na outra.
 * O vão entre duas linhas seguidas também entra.
 */
private fun umaForma(faixas: List<FloatArray>, tam: TamanhoPagina, escala: Float): Path {
    fun x(v: Float) = (v - tam.x0) * escala
    fun y(v: Float) = (v - tam.y0) * escala
    var tudo = Path()
    var antes: FloatArray? = null
    faixas.forEach { f ->
        val p = Path().apply { moveTo(x(f[0]), y(f[1])); lineTo(x(f[2]), y(f[3])); lineTo(x(f[6]), y(f[7])); lineTo(x(f[4]), y(f[5])); close() }
        val a = antes
        if (a != null && a[1] == a[3] && f[1] == f[3]) {
            val x0 = maxOf(a[4], f[0]); val x1 = minOf(a[6], f[2]); val vao = f[1] - a[5]
            if (x1 > x0 && vao > 0f && vao < f[5] - f[1]) p.addRect(Rect(x(x0), y(a[5]) - 1f, x(x1), y(f[1]) + 1f))
        }
        tudo = Path.combine(PathOperation.Union, tudo, p)
        antes = f
    }
    return tudo
}

private val TOQUE = 48.dp

/** Gota que segura uma ponta da seleção. A área de toque é maior que o desenho. */
@Composable
private fun Alca(e: EstadoLeitor, inicio: Boolean, faixa: FloatArray, tam: TamanhoPagina, escala: Float, larguraPx: Float) {
    val cor = MaterialTheme.colorScheme.primary
    val k = if (inicio) 0 else 2
    val x = (faixa[4 + k] - tam.x0) * escala
    val y = (faixa[5 + k] - tam.y0) * escala
    val meio by rememberUpdatedState(Offset((x + (faixa[k] - tam.x0) * escala) / 2, (y + (faixa[1 + k] - tam.y0) * escala) / 2))
    Box(
        Modifier.offset {
            val t = TOQUE.toPx()
            IntOffset((if (inicio) x - t else x).coerceIn(0f, (larguraPx - t).coerceAtLeast(0f)).roundToInt(),
                y.coerceAtMost(tam.altura * escala - 22.dp.toPx()).roundToInt())
        }.size(TOQUE).pointerInput(inicio, escala) {
            awaitEachGesture {
                val d = awaitFirstDown(); d.consume()
                val s = e.selecao ?: return@awaitEachGesture
                val fixa = if (inicio) s.fim else s.ini
                // O dedo fica na gota, abaixo da linha; o que vale é a linha
                var p = meio
                drag(d.id) { p += it.positionChange(); it.consume(); e.moverPonta(fixa, p, escala) }
                currentEvent.changes.forEach { it.consume() }
            }
        }.semantics { contentDescription = if (inicio) "Começo da seleção" else "Fim da seleção" },
    ) {
        Box(
            Modifier.align(if (inicio) Alignment.TopEnd else Alignment.TopStart).size(22.dp)
                .background(cor, if (inicio) RoundedCornerShape(50, 0, 50, 50) else RoundedCornerShape(0, 50, 50, 50)),
        )
    }
}

/** A assinatura antes de entrar no documento: arrastar move e o canto muda o tamanho. */
@Composable
private fun AssinaturaSolta(e: EstadoLeitor, s: Posta, escala: Float, noturno: Boolean) {
    val dens = LocalDensity.current
    val w = s.largura * escala; val h = w * e.proporcaoAssinatura
    val cor = MaterialTheme.colorScheme.primary
    val tinta = e.cor(Ferr.ASSINAR).cor.let { if (noturno) Color(1 - it.red, 1 - it.green, 1 - it.blue) else it }
    Box(
        Modifier.offset { IntOffset((s.x * escala).roundToInt(), (s.y * escala).roundToInt()) }
            .size(with(dens) { w.toDp() }, with(dens) { h.toDp() })
            .border(1.5.dp, cor, RoundedCornerShape(4.dp))
            .arrastar(escala, { e.posta }) { ini, d -> e.moverAssinatura(ini.copy(x = ini.x + d.x / escala, y = ini.y + d.y / escala)) }
            .semantics { contentDescription = "Assinatura" },
    ) {
        val img = e.assinaturaImagem
        if (img != null) Image(remember(img) { img.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
            colorFilter = if (noturno) inverter else null)
        else Canvas(Modifier.fillMaxSize()) {
            val st = Stroke(1.8f * s.largura / 150f * escala, cap = StrokeCap.Round, join = StrokeJoin.Round)
            e.assinatura.forEach { t ->
                if (t.size > 1) drawPath(Path().apply {
                    moveTo(t[0].x * size.width, t[0].y * size.height); t.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                }, tinta, style = st)
            }
        }
    }
    Box(
        Modifier.offset { val t = TOQUE.toPx() / 2; IntOffset((s.x * escala + w - t).roundToInt(), (s.y * escala + h - t).roundToInt()) }
            .size(TOQUE)
            .arrastar(escala, { e.posta }) { ini, d ->
                // Vale o lado que o dedo mais puxou, sempre na mesma proporção
                val prop = e.proporcaoAssinatura
                e.moverAssinatura(ini.copy(largura = ini.largura + maxOf(d.x, d.y / prop) / escala))
            }
            .semantics { contentDescription = "Tamanho da assinatura" },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(18.dp).background(Color.White, CircleShape).border(3.dp, cor, CircleShape)) }
}

/** Arrasto que começa no toque e conta sempre a partir da posição de quando o dedo encostou. */
private fun Modifier.arrastar(escala: Float, atual: () -> Posta?, aoMover: (Posta, Offset) -> Unit) = pointerInput(escala) {
    awaitEachGesture {
        val d = awaitFirstDown(); d.consume()
        val ini = atual() ?: return@awaitEachGesture
        var soma = Offset.Zero
        drag(d.id) { soma += it.positionChange(); it.consume(); aoMover(ini, soma) }
        currentEvent.changes.forEach { it.consume() }
    }
}
