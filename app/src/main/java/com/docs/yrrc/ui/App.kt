// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.docs.yrrc.ui.common.LocalFundo
import com.docs.yrrc.ui.common.atrasDoVidro
import com.docs.yrrc.ui.common.rememberFundo
import com.docs.yrrc.ui.home.rememberSeletorConversor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.unit.sp
import com.docs.yrrc.ui.home.Inicio
import com.docs.yrrc.ui.text.LeitorTexto
import com.docs.yrrc.ui.tools.EmBreve
import com.docs.yrrc.ui.tools.TelaFerramenta
import com.docs.yrrc.ui.viewer.Leitor
import kotlinx.coroutines.CancellationException

/** Se o que está sendo arrastado parece um arquivo. Texto solto e o que saiu deste app não contam. */
private fun DragAndDropEvent.trazArquivo(): Boolean {
    val e = toAndroidDragEvent()
    val d = e.clipDescription ?: return false
    return e.localState == null && (0 until d.mimeTypeCount).any { d.getMimeType(it) != "text/plain" && d.getMimeType(it) != "text/html" }
}

@Composable
fun App(vm: AppViewModel) {
    var progresso by remember { mutableFloatStateOf(0f) }
    val profundidade = vm.pilha.size

    // Voltar preditivo: a tela de cima encolhe e desliza enquanto o gesto acontece
    PredictiveBackHandler(enabled = profundidade > 1) { eventos ->
        try {
            eventos.collect { progresso = it.progress }
            vm.voltar()
        } catch (e: CancellationException) {
            progresso = 0f
            throw e
        } finally {
            progresso = 0f
        }
    }

    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.abrir(u, persistir = true) }
    val converter = rememberSeletorConversor(vm)
    val fixar = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) vm.fixar(l) }
    val pedido = vm.pedido.value
    LaunchedEffect(pedido) {
        if (pedido == null) return@LaunchedEffect
        vm.pedido.value = null
        when (pedido) { Pedido.ABRIR -> abrir.launch(arrayOf("*/*")); Pedido.CONVERTER -> converter(); Pedido.FIXAR -> fixar.launch(arrayOf("*/*")) }
    }

    val act = LocalActivity.current
    if (vm.fechar.value) LaunchedEffect(Unit) { act?.finishAndRemoveTask() }

    // Arquivos arrastados de outro app, com a tela dividida
    var solte by remember { mutableStateOf(false) }
    val alvo = remember(vm, act) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { solte = true }
            override fun onExited(event: DragAndDropEvent) { solte = false }
            override fun onEnded(event: DragAndDropEvent) { solte = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                solte = false
                val ev = event.toAndroidDragEvent()
                val l = ev.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
                if (l.isEmpty()) return false
                act?.requestDragAndDropPermissions(ev)
                when {
                    vm.pendente -> vm.avisar("Salve as mudanças deste documento antes.")
                    l.size == 1 -> vm.abrir(l[0])
                    else -> vm.converter(l)
                }
                return true
            }
        }
    }

    val snack = remember { SnackbarHostState() }
    val aviso = vm.aviso.value
    LaunchedEffect(aviso) {
        if (aviso != null) {
            val r = snack.showSnackbar(aviso.texto, aviso.acao, duration = if (aviso.acao != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (vm.aviso.value === aviso) vm.aviso.value = null
            if (r == SnackbarResult.ActionPerformed) aviso.fazer()
        }
    }

    // Os menus e os diálogos embaçam o que está desenhado aqui
    val fundo = rememberFundo()
    CompositionLocalProvider(LocalFundo provides fundo) {
    Box(Modifier.fillMaxSize().atrasDoVidro(fundo).background(MaterialTheme.colorScheme.background).dragAndDropTarget({ it.trazArquivo() }, alvo)) {
        AnimatedContent(
            targetState = vm.pilha.size to vm.pilha.last(),
            transitionSpec = {
                if (targetState.first > initialState.first)
                    (slideInVertically(tween(320)) { it / 4 } + fadeIn(tween(220))) togetherWith fadeOut(tween(180))
                else fadeIn(tween(220)) togetherWith (slideOutVertically(tween(260)) { it / 4 } + fadeOut(tween(200)))
            },
            contentKey = { it },
            label = "telas",
        ) { (nivel, tela) ->
            val topo = nivel == vm.pilha.size && profundidade > 1
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    if (topo && progresso > 0f) {
                        val s = 1f - 0.1f * progresso
                        scaleX = s; scaleY = s
                        translationY = size.height * 0.06f * progresso
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        shape = androidx.compose.foundation.shape.RoundedCornerShape((32 * progresso).dp)
                        clip = true
                    }
                }.background(MaterialTheme.colorScheme.background)
            ) {
                when (tela) {
                    Tela.Inicio -> if (!vm.janela) Inicio(vm) // a janela à parte espera em branco o documento dela
                    is Tela.Leitor -> Leitor(vm, tela)
                    is Tela.Texto -> LeitorTexto(vm, tela)
                    is Tela.EmBreve -> EmBreve(vm, tela)
                    is Tela.Ferr -> TelaFerramenta(vm, tela)
                    Tela.Conversor -> com.docs.yrrc.ui.conversor.TelaConversor(vm)
                    Tela.Sobre -> com.docs.yrrc.ui.sobre.Sobre(vm)
                    Tela.Pesquisa -> com.docs.yrrc.ui.busca.Pesquisa(vm)
                    is Tela.Scanner -> com.docs.yrrc.ui.scanner.TelaCamera(vm, tela)
                    is Tela.ScanPaginas -> com.docs.yrrc.ui.scanner.TelaPaginas(vm, tela)
                    is Tela.ScanCorte -> com.docs.yrrc.ui.scanner.TelaCorte(vm, tela)
                    Tela.ScanSalvar -> com.docs.yrrc.ui.scanner.TelaSalvar(vm)
                    Tela.Licencas -> com.docs.yrrc.ui.sobre.Licencas(vm)
                }
            }
        }
        if (solte) Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f)).padding(20.dp)
                .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(26.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("Solte para abrir", color = MaterialTheme.colorScheme.onBackground, fontSize = 22.sp) }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp)) {
            Snackbar(
                Modifier.padding(horizontal = 12.dp), shape = RoundedCornerShape(26.dp),
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                action = it.visuals.actionLabel?.let { a -> { TextButton({ it.performAction() }) { Text(a, color = MaterialTheme.colorScheme.inversePrimary) } } },
            ) { Text(it.visuals.message, color = MaterialTheme.colorScheme.inverseOnSurface) }
        }
    }
    }
}
