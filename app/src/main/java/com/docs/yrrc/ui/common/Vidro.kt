// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource

/** Estado do desfoque da tela atual. O conteúdo marca com `hazeSource` e as barras desenham por cima. */
val LocalVidro = staticCompositionLocalOf<HazeState?> { null }

/**
 * Vidro fosco da One UI: o que passa por trás fica desfocado e levemente tingido com a cor da superfície.
 * Sem estado de desfoque, desenha a superfície translúcida.
 */
@Composable
fun Modifier.vidro(forma: Shape = RectangleShape, tom: Color = MaterialTheme.colorScheme.surfaceContainer,
                   opacidade: Float = 0.66f, raio: Dp = 26.dp, borda: Boolean = true): Modifier {
    val haze = LocalVidro.current
    val contorno = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val estilo = remember(tom, opacidade, raio) {
        HazeBlurStyle {
            blurRadius(raio)
            backgroundColor(tom)
            colorEffects(listOf(HazeColorEffect.tint(tom.copy(alpha = opacidade))))
            noiseFactor(0.05f)
        }
    }
    val base = this.clip(forma)
    val efeito = if (haze != null) base.hazeBlur(HazeInput.Sources(haze), estilo) else base.background(tom.copy(alpha = 0.94f))
    return if (borda) efeito.border(0.6.dp, contorno, forma) else efeito
}

/** Marca o conteúdo que passa por trás das barras de vidro. */
@Composable
fun Modifier.fonteVidro(): Modifier {
    val haze = LocalVidro.current ?: return this
    return this.then(Modifier.hazeSource(haze))
}

// ---------- Menus e janelas ----------

/**
 * O que está desenhado na janela do app, para os menus e os diálogos embaçarem o que fica atrás deles. Eles abrem
 * em outra janela do sistema, onde o `HazeState` das barras não enxerga a tela.
 */
class Fundo(val camada: GraphicsLayer) {
    /** Quantos vidros estão abertos. Sem nenhum, a tela é desenhada direto, sem custo. */
    var usos by mutableIntStateOf(0)
    var canto by mutableStateOf(Offset.Zero)
    /** A camada já tem a tela: antes disso o vidro sairia vazio. */
    var pronta by mutableStateOf(false)
}

val LocalFundo = staticCompositionLocalOf<Fundo?> { null }

@Composable
fun rememberFundo(): Fundo = rememberGraphicsLayer().let { remember(it) { Fundo(it) } }

/** Marca a tela que fica atrás dos menus e dos diálogos. */
fun Modifier.atrasDoVidro(f: Fundo): Modifier = onGloballyPositioned { f.canto = it.positionOnScreen() }.drawWithContent {
    if (f.usos > 0) {
        f.camada.record { this@drawWithContent.drawContent() }
        drawLayer(f.camada)
        f.pronta = true
    } else { drawContent(); f.pronta = false }
}

val CantoVidro = RoundedCornerShape(28.dp)

/**
 * Menus e diálogos da One UI 8: a tela de trás embaçada, com um véu escuro ou claro por cima. É `composed` para
 * só contar como aberto quando o menu ou o diálogo está mesmo na tela.
 */
fun Modifier.vidroJanela(): Modifier = composed {
    val f = LocalFundo.current
    val escuro = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val veu = if (escuro) Color(0xC72E2E2E) else Color(0xC7FFFFFF)
    // Sem a tela de trás o véu fica inteiro, para o texto continuar legível
    // O mesmo fio das barras: no claro, sobre uma página branca, o menu não teria contorno nenhum
    val fio = Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (escuro) 0.4f else 0.8f), CantoVidro)
    if (f == null) return@composed clip(CantoVidro).background(veu.copy(alpha = 1f)).then(fio)
    val borrada = rememberGraphicsLayer()
    var canto by remember { mutableStateOf<Offset?>(null) }
    DisposableEffect(f) { f.usos++; onDispose { f.usos-- } }
    onGloballyPositioned { canto = it.positionOnScreen() }.clip(CantoVidro).drawBehind {
        val c = canto
        if (c != null && f.pronta) {
            // A cor da base da tela: a camada pode ter pedaços transparentes
            drawRect(if (escuro) Color.Black else Color.White)
            borrada.renderEffect = BlurEffect(32.dp.toPx(), 32.dp.toPx(), TileMode.Clamp)
            // A diferença entre as janelas põe cada pedaço da tela no lugar em que ele está atrás do vidro
            borrada.record { translate(f.canto.x - c.x, f.canto.y - c.y) { drawLayer(f.camada) } }
            drawLayer(borrada)
            drawRect(veu)
        } else drawRect(veu.copy(alpha = 1f))
    }.then(fio)
}

/** Texto de apoio mais claro no modo escuro: o cinza do tema some sobre o vidro. */
@Composable
fun CoresDoVidro(conteudo: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val escuro = cs.background.luminance() < 0.5f
    val letra = LocalTextStyle.current
    MaterialTheme(colorScheme = if (escuro) cs.copy(onSurfaceVariant = Color(0xFFC8C8C8)) else cs) { ProvideTextStyle(letra, conteudo) }
}

/** Linha pontilhada entre grupos de itens de um menu. */
@Composable
fun Pontilhado() {
    val cor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(9.dp)) {
        drawLine(cor, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx(), StrokeCap.Round,
            PathEffect.dashPathEffect(floatArrayOf(0.1f, 5.dp.toPx())))
    }
}
