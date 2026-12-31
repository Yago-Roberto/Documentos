// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** O botão cede um pouco enquanto o dedo está nele. */
@Composable
fun Modifier.cede(toque: InteractionSource, ate: Float = 0.88f): Modifier {
    val apertado by toque.collectIsPressedAsState()
    val s by animateFloatAsState(if (apertado) ate else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "cede")
    return graphicsLayer { scaleX = s; scaleY = s }
}

/** Ícone que troca crescendo e sumindo, em vez de mudar de uma vez. */
@Composable
fun GlyphVivo(g: G, tint: Color, size: Dp = 24.dp) {
    AnimatedContent(g, transitionSpec = {
        (scaleIn(tween(200), initialScale = 0.55f) + fadeIn(tween(160))) togetherWith (scaleOut(tween(140), targetScale = 0.55f) + fadeOut(tween(110)))
    }, contentAlignment = Alignment.Center, label = "icone") { Glyph(it, tint, size = size) }
}
