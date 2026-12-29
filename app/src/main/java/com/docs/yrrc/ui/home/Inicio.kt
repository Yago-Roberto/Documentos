// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.home

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import com.docs.yrrc.ui.Tela
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.common.BarraPilula
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.ItemBarra
import com.docs.yrrc.ui.common.LocalVidro
import dev.chrisbanes.haze.rememberHazeState

/** Tela inicial com as duas abas e a barra em pílula de vidro fosco. A busca fica no alto, à direita. */
@Composable
fun Inicio(vm: AppViewModel) {
    val aba = vm.aba.value
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.abrir(uri, persistir = true)
    }
    BackHandler(enabled = aba != 0 && !vm.selecionando.value) { vm.aba.value = 0 }
    val haze = rememberHazeState()

    CompositionLocalProvider(LocalVidro provides haze) {
        Box(Modifier.fillMaxSize()) {
            when (aba) {
                0 -> AbaRecentes(vm, aoBuscar = { vm.ir(Tela.Pesquisa) }, aoAbrirArquivo = { abrir.launch(arrayOf("*/*")) })
                else -> AbaFerramentas(vm, aoBuscar = { vm.ir(Tela.Pesquisa) })
            }
            AnimatedVisibility(
                !vm.selecionando.value, Modifier.align(Alignment.BottomCenter),
                enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                BarraPilula(
                    listOf(ItemBarra(G.Clock, "Recentes"), ItemBarra(G.Tools, "Ferramentas")),
                    aba, { vm.aba.value = it },
                    Modifier.navigationBarsPadding().padding(bottom = 14.dp),
                    largItem = 124.dp,
                )
            }
        }
    }
}
