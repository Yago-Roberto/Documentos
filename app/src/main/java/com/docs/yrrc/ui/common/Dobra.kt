// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.common

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.map

/** A dobra que parte a janela em duas. [emPe]: ela desce pelo meio, como a lombada de um livro. [ini] e [fim] são medidos na janela. */
class Dobra(val emPe: Boolean, val ini: Dp, val fim: Dp) {
    val vao get() = fim - ini
}

/** A dobra, quando o aparelho está meio aberto. Com a tela plana, a dobra não separa nada e isto é nulo. */
@Composable
fun dobra(): Dobra? {
    val act = LocalActivity.current ?: return null
    val f by remember(act) {
        WindowInfoTracker.getOrCreate(act).windowLayoutInfo(act).map { i -> i.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { it.isSeparating } }
    }.collectAsState(null)
    val b = f?.bounds ?: return null
    val emPe = f?.orientation == FoldingFeature.Orientation.VERTICAL
    return with(LocalDensity.current) { if (emPe) Dobra(true, b.left.toDp(), b.right.toDp()) else Dobra(false, b.top.toDp(), b.bottom.toDp()) }
}

/** Se vale a pena oferecer um segundo documento ao lado: tela larga ou já dividida com outro app. */
@Composable
fun cabeOutraJanela(): Boolean = larguraJanela() >= 600.dp || LocalActivity.current?.isInMultiWindowMode == true
