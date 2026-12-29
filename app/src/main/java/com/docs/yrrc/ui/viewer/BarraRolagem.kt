// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.ui.common.vidro
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/** A partir de quantas páginas a barra de rolagem aparece. */
const val PAGINAS_PARA_BARRA = 4

/** Página que ocupa mais espaço na tela. */
fun LazyListState.paginaEmFoco(): Int {
    val fim = layoutInfo.viewportSize.height - layoutInfo.beforeContentPadding - layoutInfo.afterContentPadding
    return layoutInfo.visibleItemsInfo.maxByOrNull { minOf(it.offset + it.size, fim) - maxOf(it.offset, 0) }?.index ?: firstVisibleItemIndex
}

/** Altura média de uma página na lista, com o espaço até a próxima. */
private fun LazyListState.passo(): Float {
    val v = layoutInfo.visibleItemsInfo
    return if (v.isEmpty()) 1f else v.sumOf { it.size }.toFloat() / v.size + layoutInfo.mainAxisItemSpacing
}

/** Última posição, em páginas, a que a lista consegue rolar. */
private fun LazyListState.ultima(total: Int): Float {
    val i = layoutInfo
    val util = i.viewportSize.height - i.beforeContentPadding - i.afterContentPadding
    return (total - util / passo()).coerceAtLeast(1f)
}

/** Quanto do documento já passou, de 0 a 1. */
private fun LazyListState.fracao(total: Int): Float = when {
    !canScrollForward -> 1f
    !canScrollBackward -> 0f
    else -> ((firstVisibleItemIndex + firstVisibleItemScrollOffset / passo()) / ultima(total)).coerceIn(0f, 1f)
}

/**
 * Trilha de vidro na lateral, como a da gaveta de apps da One UI. Só o puxador recebe o toque: o resto da trilha
 * deixa passar, para não atrapalhar quem rola a página com o polegar perto da borda. [total] conta as linhas da lista:
 * com duas páginas lado a lado, cada linha tem duas.
 */
@Composable
fun BarraRolagem(lista: LazyListState, total: Int, rotulo: String, aoArrastar: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val avisar by rememberUpdatedState(aoArrastar)
    var arrastando by remember { mutableStateOf(false) }
    var dedo by remember { mutableFloatStateOf(0f) }
    val daLista by remember(lista, total) { derivedStateOf { lista.fracao(total) } }

    LaunchedEffect(lista, total) {
        snapshotFlow { if (arrastando) dedo else null }.collectLatest { f ->
            if (f == null) return@collectLatest
            val alvo = f * lista.ultima(total)
            val indice = alvo.toInt().coerceIn(0, total - 1)
            lista.scrollToItem(indice, ((alvo - indice) * lista.passo()).roundToInt())
        }
    }

    BoxWithConstraints(modifier.fillMaxHeight().width(150.dp)) {
        val puxadorDp = (maxHeight / total * 2).coerceIn(48.dp, 120.dp)
        val curso = with(LocalDensity.current) { (maxHeight - puxadorDp).toPx() }.coerceAtLeast(1f)
        val fracao = { if (arrastando) dedo else daLista }
        val pontos = total.coerceAtMost(21)

        Box(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).width(12.dp).fillMaxHeight().vidro(RoundedCornerShape(6.dp))) {
            Canvas(Modifier.fillMaxSize().padding(vertical = 10.dp)) {
                for (k in 0 until pontos) drawCircle(cs.onBackground.copy(alpha = 0.3f), 1.dp.toPx(), Offset(size.width / 2, size.height * k / (pontos - 1)))
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (fracao() * curso).roundToInt()) }
                .width(40.dp).height(puxadorDp)
                .pointerInput(curso) {
                    detectVerticalDragGestures(
                        onDragStart = { dedo = daLista; arrastando = true; avisar(true) },
                        onDragEnd = { arrastando = false; avisar(false) },
                        onDragCancel = { arrastando = false; avisar(false) },
                    ) { m, dy -> m.consume(); dedo = (dedo + dy / curso).coerceIn(0f, 1f) }
                },
        ) {
            Box(
                Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).width(12.dp).fillMaxHeight()
                    .background(cs.onBackground.copy(alpha = if (arrastando) 0.75f else 0.45f), RoundedCornerShape(6.dp)),
            )
        }
        if (arrastando) {
            Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (dedo * curso).roundToInt()) }.padding(end = 34.dp).height(puxadorDp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    rotulo, Modifier.vidro(RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 9.dp),
                    fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = cs.onBackground, maxLines = 1,
                )
            }
        }
    }
}
