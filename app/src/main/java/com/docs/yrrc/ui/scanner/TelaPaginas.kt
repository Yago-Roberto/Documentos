// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.scanner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.docs.yrrc.scan.Ajuste
import com.docs.yrrc.scan.Filtro
import com.docs.yrrc.scan.Pagina
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.Acao
import com.docs.yrrc.ui.common.BarraAcoes
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.Glyph
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Páginas digitalizadas: ver, ordenar, recortar, girar e escolher o filtro. */
@Composable
fun TelaPaginas(vm: AppViewModel, tela: Tela.ScanPaginas) {
    val e = vm.scanner
    val cs = MaterialTheme.colorScheme
    val escopo = rememberCoroutineScope()
    val pager = rememberPagerState(e.paginas.indexOfFirst { it.id == tela.pagina }.coerceAtLeast(0)) { e.paginas.size }
    var filtros by remember { mutableStateOf(false) }
    BackHandler(filtros) { filtros = false }

    fun irParaCamera() {
        if (vm.pilha.getOrNull(vm.pilha.size - 2) is Tela.Scanner) vm.voltar() else { vm.voltar(); vm.ir(Tela.Scanner()) }
    }
    // Sem nenhuma página não há o que mostrar aqui
    LaunchedEffect(e.paginas.isEmpty(), e.tratando, e.carregado) { if (e.carregado && e.paginas.isEmpty() && e.tratando == 0 && vm.atual === tela) irParaCamera() }

    val atual = e.paginas.getOrNull(pager.currentPage.coerceAtMost(e.paginas.lastIndex))
    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            BotaoIcone(G.Back, { vm.voltar() }, descricao = "Voltar")
            Spacer(Modifier.width(4.dp))
            Text(if (e.paginas.size > 1) "Página ${pager.currentPage + 1} de ${e.paginas.size}" else "Digitalização", Modifier.weight(1f), fontSize = 19.sp, color = cs.onBackground, maxLines = 1)
            Button({ vm.ir(Tela.ScanSalvar) }, enabled = e.paginas.isNotEmpty() && e.tratando == 0) { Text("Salvar", fontSize = 16.sp) }
        }
        var zoom by remember { mutableStateOf(false) }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoom, key = { e.paginas.getOrNull(it)?.id ?: it }, pageSpacing = 12.dp) { i ->
                e.paginas.getOrNull(i)?.let { p -> FolhaGrande(vm, p, i == pager.settledPage) { zoom = it } }
            }
            if (e.paginas.isEmpty()) CircularProgressIndicator()
        }
        if (filtros && atual != null) PainelFiltros(vm, atual) { filtros = false }
        else {
            Miniaturas(vm, atual?.id, aoTocar = { i -> escopo.launch { pager.animateScrollToPage(i) } }, aoAdicionar = ::irParaCamera)
            val p = atual
            BarraAcoes(listOf(
                Acao(G.Crop, "Recortar", p != null) { p?.let { vm.ir(Tela.ScanCorte(it.id)) } },
                Acao(G.Magic, "Filtro", p != null) { filtros = true },
                Acao(G.Rotate, "Girar", p != null) { p?.let { x -> e.mudar(x.id) { it.copy(giro = (it.giro + 1) % 4) } } },
                Acao(G.Camera, "Refazer", p != null) { p?.let { vm.ir(Tela.Scanner(it.id)) } },
                Acao(G.Trash, "Excluir", p != null) { p?.let { val desfazer = e.apagar(it.id); vm.avisar("Página excluída", "Desfazer", desfazer) } },
            ), Modifier.padding(bottom = 10.dp))
        }
    }
}

/** Página no tamanho da tela, com pinça e toque duplo para ver de perto. */
@Composable
private fun FolhaGrande(vm: AppViewModel, p: Pagina, atual: Boolean, aoAmpliar: (Boolean) -> Unit) {
    var z by remember { mutableFloatStateOf(1f) }
    var d by remember { mutableStateOf(Offset.Zero) }
    fun mudar(nz: Float, nd: Offset, w: Int, h: Int) {
        z = nz.coerceIn(1f, 6f)
        val mx = w * (z - 1) / 2; val my = h * (z - 1) / 2
        d = Offset(nd.x.coerceIn(-mx, mx), nd.y.coerceIn(-my, my))
        aoAmpliar(z > 1.01f)
    }
    LaunchedEffect(atual, p.quadro, p.giro) { z = 1f; d = Offset.Zero; if (atual) aoAmpliar(false) }
    // A miniatura, que já está pronta, segura o lugar até a versão nítida chegar
    val b by produceState<android.graphics.Bitmap?>(null, p) {
        if (value == null) value = vm.scanner.desenhar(p, 360)
        vm.scanner.desenhar(p, 2000)?.let { value = it }
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { t ->
                    if (z > 1.01f) mudar(1f, Offset.Zero, size.width, size.height)
                    else mudar(2.6f, Offset(size.width / 2f - t.x, size.height / 2f - t.y) * 1.6f, size.width, size.height)
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        // Com um dedo e sem zoom, o gesto é de trocar de página
                        if (ev.changes.count { it.pressed } >= 2 || z > 1.01f) {
                            val k = ev.calculateZoom(); val nz = (z * k).coerceIn(1f, 6f)
                            val c = ev.calculateCentroid(useCurrent = false)
                            val meio = if (c == Offset.Unspecified) Offset.Zero else c - Offset(size.width / 2f, size.height / 2f)
                            mudar(nz, meio - (meio - d) * (nz / z) + ev.calculatePan(), size.width, size.height)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val x = b
        if (x == null) CircularProgressIndicator()
        else Image(x.asImageBitmap(), "Página digitalizada", Modifier.graphicsLayer { scaleX = z; scaleY = z; translationX = d.x; translationY = d.y }
            .aspectRatio(x.width.toFloat() / x.height).shadow(3.dp, RoundedCornerShape(4.dp)), contentScale = ContentScale.FillBounds)
    }
}

/** Tira com as páginas. Tocar mostra, segurar e arrastar muda a ordem. */
@Composable
private fun Miniaturas(vm: AppViewModel, escolhida: Long?, aoTocar: (Int) -> Unit, aoAdicionar: () -> Unit) {
    val e = vm.scanner
    val cs = MaterialTheme.colorScheme
    val haptico = LocalHapticFeedback.current
    val lista = rememberLazyListState()
    var levada by remember { mutableStateOf<Long?>(null) }
    var dedo by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(escolhida, e.paginas.size) {
        val i = e.paginas.indexOfFirst { it.id == escolhida }
        if (i >= 0 && levada == null && lista.layoutInfo.visibleItemsInfo.none { it.index == i && it.offset >= 0 && it.offset + it.size <= lista.layoutInfo.viewportEndOffset }) lista.animateScrollToItem(i)
    }
    fun trocar() {
        val id = levada ?: return
        val de = e.paginas.indexOfFirst { it.id == id }
        val alvo = lista.layoutInfo.visibleItemsInfo.firstOrNull { dedo >= it.offset && dedo <= it.offset + it.size && it.key is Long } ?: return
        if (alvo.key != id && de >= 0) { e.mover(de, alvo.index); haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
    }
    // Perto da ponta, a tira anda sozinha
    LaunchedEffect(levada) {
        while (isActive && levada != null) {
            val fim = lista.layoutInfo.viewportEndOffset.toFloat()
            val v = when { dedo < 90 -> -14f; dedo > fim - 90 -> 14f; else -> 0f }
            if (v != 0f) { lista.scrollBy(v); trocar() }
            androidx.compose.runtime.withFrameNanos { }
        }
    }
    LazyRow(
        Modifier.fillMaxWidth().padding(vertical = 10.dp).pointerInput(Unit) {
            detectDragGesturesAfterLongPress(
                onDragStart = { o ->
                    val x = o.x + lista.layoutInfo.viewportStartOffset
                    dedo = x
                    levada = lista.layoutInfo.visibleItemsInfo.firstOrNull { x >= it.offset && x <= it.offset + it.size }?.key as? Long
                    if (levada != null) haptico.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDragEnd = { levada = null; e.gravar() }, onDragCancel = { levada = null; e.gravar() },
            ) { c, q -> c.consume(); dedo += q.x; trocar() }
        },
        state = lista, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        userScrollEnabled = levada == null, // com a página na mão, a rolagem da tira tomaria o gesto
    ) {
        items(e.paginas, key = { it.id }) { p ->
            val i = e.paginas.indexOf(p)
            val sel = p.id == escolhida; val leva = p.id == levada
            Column(
                (if (leva) Modifier.zIndex(1f).graphicsLayer {
                    val it = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.key == p.id }
                    if (it != null) translationX = dedo - (it.offset + it.size / 2f)
                    scaleX = 1.08f; scaleY = 1.08f
                } else Modifier.animateItem()).semantics {
                    contentDescription = "Página ${i + 1}"
                    customActions = listOfNotNull(
                        if (i > 0) CustomAccessibilityAction("Mover para antes") { e.mover(i, i - 1); e.gravar(); true } else null,
                        if (i < e.paginas.lastIndex) CustomAccessibilityAction("Mover para depois") { e.mover(i, i + 1); e.gravar(); true } else null,
                    )
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(58.dp, 76.dp).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh)
                        .border(if (sel) 2.5.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable(role = Role.Tab) { aoTocar(e.paginas.indexOfFirst { it.id == p.id }) },
                ) { MiniPagina(vm, p, Modifier.fillMaxSize()) }
                Text("${i + 1}", Modifier.padding(top = 3.dp), fontSize = 12.sp, color = if (sel) cs.primary else cs.onSurfaceVariant, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
        item(key = "mais") {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(58.dp, 76.dp).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainer).clickable(role = Role.Button, onClick = aoAdicionar)
                        .semantics { contentDescription = "Adicionar página" },
                    contentAlignment = Alignment.Center,
                ) { if (e.tratando > 0) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) else Glyph(G.Plus, cs.primary) }
                Text("Adicionar", Modifier.padding(top = 3.dp), fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PainelFiltros(vm: AppViewModel, p: Pagina, fechar: () -> Unit) {
    val e = vm.scanner
    val cs = MaterialTheme.colorScheme
    fun usar(a: Ajuste) = e.mudar(p.id) { it.copy(ajuste = a) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp).clip(RoundedCornerShape(26.dp)).background(cs.surfaceContainer).padding(top = 14.dp, bottom = 6.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filtro.entries.forEach { f ->
                val sel = f == p.ajuste.filtro
                Column(Modifier.weight(1f).clickable(interactionSource = null, indication = null, role = Role.RadioButton) { usar(p.ajuste.copy(filtro = f)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .border(if (sel) 2.5.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(16.dp))) {
                        MiniPagina(vm, p.copy(ajuste = Ajuste(f)), Modifier.fillMaxSize())
                    }
                    Text(f.nome, Modifier.padding(top = 5.dp), fontSize = 12.sp, maxLines = 1, color = if (sel) cs.primary else cs.onBackground, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Regua("Brilho", p.ajuste.brilho) { usar(p.ajuste.copy(brilho = it)) }
        Regua("Contraste", p.ajuste.contraste) { usar(p.ajuste.copy(contraste = it)) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (e.paginas.size > 1) TextButton({ e.ajustarTodas(p.ajuste); vm.avisar("Filtro aplicado em todas as páginas") }) { Text("Aplicar em todas", fontSize = 16.sp) }
            else Spacer(Modifier.width(1.dp))
            TextButton(fechar) { Text("Concluir", fontSize = 16.sp) }
        }
    }
}

/** Régua de -100 a 100 com a barra fina e o cursor redondo da One UI, preenchida a partir do meio. */
@Composable
private fun Regua(nome: String, v: Float, aoMudar: (Float) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mudar by rememberUpdatedState(aoMudar)
    // Perto do meio gruda no zero
    fun usar(x: Float) = mudar(x.coerceIn(-1f, 1f).let { if (abs(it) < 0.05f) 0f else it })
    Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(nome, Modifier.width(82.dp), fontSize = 15.sp, color = cs.onBackground)
        Canvas(
            Modifier.weight(1f).height(44.dp)
                .semantics {
                    contentDescription = nome
                    progressBarRangeInfo = ProgressBarRangeInfo(v, -1f..1f)
                    setProgress { usar(it); true }
                }
                .pointerInput(Unit) {
                    val raio = 11.dp.toPx()
                    fun em(x: Float) = (x - raio) / (size.width - 2 * raio) * 2 - 1
                    awaitEachGesture {
                        val d = awaitFirstDown(); d.consume(); usar(em(d.position.x))
                        horizontalDrag(d.id) { it.consume(); usar(em(it.position.x)) }
                    }
                },
        ) {
            val raio = 11.dp.toPx(); val m = size.height / 2; val t = 4.dp.toPx()
            val x = raio + (size.width - 2 * raio) * (v + 1) / 2
            drawLine(cs.onSurface.copy(alpha = 0.2f), Offset(raio, m), Offset(size.width - raio, m), t, StrokeCap.Round)
            drawLine(cs.primary, Offset(size.width / 2, m), Offset(x, m), t, StrokeCap.Round)
            drawCircle(cs.primary, raio, Offset(x, m))
        }
        Text("${(v * 100).roundToInt()}", Modifier.width(42.dp).padding(start = 10.dp), fontSize = 14.sp, color = cs.onSurfaceVariant)
    }
}
