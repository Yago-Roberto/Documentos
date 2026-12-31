// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.tools

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.doc.Conversor
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.Mu
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.ModoLeitor
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.Bolinha
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.CampoLinha
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.Divisoria
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.GrupoOpcoes
import com.docs.yrrc.ui.common.Linha
import com.docs.yrrc.ui.common.LinhaChave
import com.docs.yrrc.ui.common.coresDoTipo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.docs.yrrc.ui.common.botaoLargo
import com.docs.yrrc.ui.common.larguraJanela

data class Escolhido(val uri: Uri, val nome: String, val tamanho: Long)

@Composable
fun TelaFerramenta(vm: AppViewModel, tela: Tela.Ferr) {
    when (tela.f) {
        Ferramenta.JUNTAR -> Juntar(vm)
        Ferramenta.DIVIDIR -> Dividir(vm)
        Ferramenta.ORGANIZAR -> Organizar(vm, tela.uri, tela.nome)
        Ferramenta.COMPRIMIR -> Comprimir(vm)
        Ferramenta.IMAGENS_PDF -> ImagensPdf(vm)
        Ferramenta.OCR -> ReconhecerTexto(vm)
        Ferramenta.SENHA -> Senha(vm)
        Ferramenta.LIMPAR -> LimparDados(vm, tela.escolhido())
        Ferramenta.MARCA -> PorMarca(vm, tela.escolhido())
        Ferramenta.CABECALHO -> PorCabecalho(vm, tela.escolhido())
        Ferramenta.RENOMEAR -> com.docs.yrrc.ui.renomear.TelaRenomear(vm)
        Ferramenta.COMPARAR -> CompararVersoes(vm)
        Ferramenta.ASSINAR, Ferramenta.FORMULARIO, Ferramenta.TARJAR, Ferramenta.MEDIR -> AbrirNoLeitor(vm, tela.f)
    }
}

/** O arquivo que já veio com o pedido, sem precisar escolher de novo. */
@Composable
private fun Tela.Ferr.escolhido(): Escolhido? {
    val ctx = LocalContext.current
    return remember(uri) { uri?.let { u -> Arquivos.info(ctx, u).let { Escolhido(u, nome ?: it.nome, it.tamanho) } } }
}

/** A explicação do motor quando ela foi escrita para a pessoa; senão, a frase geral. */
internal fun motivo(t: Throwable, geral: String) = if (t is IllegalStateException) t.message ?: geral else geral

internal fun nomeBase(n: String) = Arquivos.semExtensao(n)

@Composable
internal fun ArquivoEscolhido(e: Escolhido?, aoEscolher: () -> Unit, rotulo: String = "Escolher arquivo") {
    if (e == null) {
        FilledTonalButton(aoEscolher, Modifier.padding(horizontal = 24.dp).botaoLargo().height(52.dp)) { Text(rotulo) }
    } else {
        val (fundo, frente) = coresDoTipo(Tipo.de(e.nome))
        Cartao {
            Linha(e.nome, Arquivos.tamanhoLegivel(e.tamanho), aoTocar = aoEscolher, margem = 12.dp,
                inicio = { Bolinha(fundo, frente, 40.dp, etiqueta = Tipo.extensao(e.nome).uppercase().take(4)) },
                fim = { Text("Trocar", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp) })
        }
    }
}

@Composable
internal fun rememberEscolher(tipos: Array<String>, aoEscolher: (Escolhido) -> Unit) = run {
    val ctx = LocalContext.current
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { val i = Arquivos.info(ctx, u); aoEscolher(Escolhido(u, i.nome, i.tamanho)) }
    }.let { l -> { l.launch(tipos) } }
}

internal val tiposDoc = arrayOf("application/pdf", "application/epub+zip", "application/vnd.ms-xpsdocument", "application/oxps",
    "application/vnd.comicbook+zip", "image/*", "application/octet-stream")

// ---------------- Juntar ----------------

@Composable
private fun Juntar(vm: AppViewModel) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val itens = remember { mutableStateListOf<Escolhido>() }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    val adicionar = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l ->
        l.forEach { u -> val i = Arquivos.info(ctx, u); itens += Escolhido(u, i.nome, i.tamanho) }
    }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pronto
        if (dest != null && f != null) escopo.launch {
            withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) }
            vm.avisar("PDF salvo"); vm.voltar(); vm.abrir(dest, persistir = true)
        }
    }
    Esqueleto(Ferramenta.JUNTAR.titulo, Ferramenta.JUNTAR.descricao, { vm.voltar() },
        "Juntar ${itens.size} arquivos", itens.size >= 2, {
            escopo.launch {
                ocupado = "Juntando"
                val r = runCatching {
                    val tmp = pastaTemp(ctx)
                    val locais = withContext(Dispatchers.IO) { itens.mapIndexed { k, it -> Arquivos.copiaLocal(ctx, it.uri, "${k}_" + it.nome) } }
                    val saida = File(tmp, "Documentos juntos.pdf")
                    Mu.run { Ferramentas.juntar(locais, saida, tmp) }
                    saida
                }
                ocupado = null
                r.onSuccess { pronto = it; salvar.launch("Documentos juntos.pdf") }
                    .onFailure { vm.avisar(motivo(it, "Não foi possível juntar os arquivos.")) }
            }
        }, ocupado) {
        ListaOrdenavel(itens)
        Spacer(Modifier.height(10.dp))
        FilledTonalButton({ adicionar.launch(tiposDoc) }, Modifier.padding(horizontal = 24.dp).botaoLargo().height(52.dp)) {
            Text(if (itens.isEmpty()) "Escolher arquivos" else "Adicionar mais")
        }
    }
}

@Composable
private fun ListaOrdenavel(itens: MutableList<Escolhido>) {
    if (itens.isEmpty()) return
    Cartao {
        Column(Modifier.padding(vertical = 6.dp)) {
            itens.forEachIndexed { i, e ->
                if (i > 0) Divisoria()
                val (fundo, frente) = coresDoTipo(Tipo.de(e.nome))
                Linha(e.nome, "${i + 1}º  ·  ${Arquivos.tamanhoLegivel(e.tamanho)}", aoTocar = {}, margem = 12.dp,
                    inicio = { Bolinha(fundo, frente, 40.dp, etiqueta = Tipo.extensao(e.nome).uppercase().take(4)) },
                    fim = {
                        BotaoIcone(G.ChevronUp, { if (i > 0) { val x = itens.removeAt(i); itens.add(i - 1, x) } }, tamanho = 36.dp)
                        BotaoIcone(G.ChevronDown, { if (i < itens.lastIndex) { val x = itens.removeAt(i); itens.add(i + 1, x) } }, tamanho = 36.dp)
                        BotaoIcone(G.Close, { itens.removeAt(i) }, tamanho = 36.dp)
                    })
            }
        }
    }
}

// ---------------- Dividir ----------------

/** Lê "1-3, 5, 8-10" e devolve as páginas em base 0. */
fun lerIntervalos(t: String, total: Int): List<Int>? {
    val r = mutableListOf<Int>()
    for (parte in t.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }) {
        val m = Regex("^(\\d+)\\s*-\\s*(\\d+)$").find(parte)
        if (m != null) {
            val a = m.groupValues[1].toIntOrNull() ?: return null
            val b = m.groupValues[2].toIntOrNull() ?: return null
            if (a < 1 || b < 1 || a > total || b > total) return null
            if (a <= b) (a..b).forEach { r += it - 1 } else (a downTo b).forEach { r += it - 1 }
        } else {
            val n = parte.toIntOrNull() ?: return null
            if (n < 1 || n > total) return null
            r += n - 1
        }
    }
    return r.ifEmpty { null }
}

@Composable
private fun Dividir(vm: AppViewModel) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var arq by remember { mutableStateOf<Escolhido?>(null) }
    var local by remember { mutableStateOf<File?>(null) }
    var total by remember { mutableIntStateOf(0) }
    var modo by remember { mutableIntStateOf(0) }
    var intervalo by remember { mutableStateOf("") }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    val escolher = rememberEscolher(tiposDoc) { arq = it }
    LaunchedEffect(arq) {
        val a = arq ?: return@LaunchedEffect
        ocupado = "Lendo"
        runCatching {
            val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, a.nome) }
            local = f; total = Mu.run { Ferramentas.contarPaginas(f) }
        }.onFailure { vm.avisar(motivo(it, "Não foi possível abrir o arquivo.")) }
        ocupado = null
    }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pronto
        if (dest != null && f != null) escopo.launch {
            withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) }
            vm.avisar("PDF salvo", "Abrir") { vm.abrir(dest, persistir = true) }
        }
    }
    val pasta = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { arv ->
        val f = local; val a = arq
        if (arv != null && f != null && a != null) escopo.launch {
            ocupado = "Separando"
            val r = runCatching {
                val tmp = pastaTemp(ctx)
                val partes = Mu.run { Ferramentas.separar(f, tmp, nomeBase(a.nome), tmp) }
                withContext(Dispatchers.IO) { partes.forEach { gravarNaPasta(ctx, arv, it, "application/pdf") } }
                partes.size
            }
            ocupado = null
            r.onSuccess { vm.avisar("$it arquivos salvos na pasta") }.onFailure { vm.avisar("Não foi possível separar.") }
        }
    }
    val paginas = if (total > 0) lerIntervalos(intervalo, total) else null
    Esqueleto(
        Ferramenta.DIVIDIR.titulo, Ferramenta.DIVIDIR.descricao, { vm.voltar() },
        if (modo == 0) "Extrair páginas" else "Escolher pasta e separar",
        local != null && total > 0 && (modo == 1 || paginas != null),
        {
            val f = local ?: return@Esqueleto
            val a = arq ?: return@Esqueleto
            if (modo == 1) pasta.launch(null) else escopo.launch {
                ocupado = "Extraindo"
                val r = runCatching {
                    val tmp = pastaTemp(ctx)
                    val s = File(tmp, nomeBase(a.nome) + " (páginas).pdf")
                    Mu.run { Ferramentas.extrair(f, paginas!!, s, tmp) }
                    s
                }
                ocupado = null
                r.onSuccess { pronto = it; salvar.launch(it.name) }.onFailure { vm.avisar("Não foi possível extrair.") }
            }
        }, ocupado,
    ) {
        ArquivoEscolhido(arq, escolher)
        if (total > 0) {
            Text("$total páginas", Modifier.padding(start = 24.dp, top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            GrupoOpcoes(listOf(0 to "Extrair páginas para um PDF novo", 1 to "Separar cada página num arquivo"), modo) { modo = it }
            Spacer(Modifier.height(14.dp))
            if (modo == 0) CampoLinha(intervalo, { intervalo = it }, Modifier.padding(horizontal = 24.dp), dica = "Páginas, por exemplo 1-3, 5",
                erro = if (intervalo.isNotBlank() && paginas == null) "Use números de 1 a $total, como 1-3, 5" else null)
        }
    }
}

// ---------------- Organizar ----------------

/** Uma folha na grade: a página [pagina] do arquivo [arquivo], ou uma em branco quando ele é -1. */
private class FolhaNaGrade(val arquivo: Int, val pagina: Int, val imagem: Bitmap?)

@Composable
private fun Organizar(vm: AppViewModel, uriInicial: Uri?, nomeInicial: String?) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var arq by remember { mutableStateOf(uriInicial?.let { Escolhido(it, nomeInicial ?: "documento.pdf", -1) }) }
    // O primeiro é o documento; os outros são de onde vieram as páginas inseridas
    val origens = remember { mutableStateListOf<File>() }
    // Só cresce: a posição aqui é o nome da folha na ordem e nos giros, e uma cópia ganha um nome novo
    val folhas = remember { mutableStateListOf<FolhaNaGrade>() }
    val ordem = remember { mutableStateListOf<Int>() }
    val giros = remember { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
    var sel by remember { mutableIntStateOf(-1) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    val escolher = rememberEscolher(tiposDoc) { arq = it }
    LaunchedEffect(arq) {
        val a = arq ?: return@LaunchedEffect
        ocupado = "Lendo páginas"
        runCatching {
            val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, a.nome) }
            val tmp = pastaTemp(ctx)
            val l = Mu.run { Ferramentas.miniaturas(f, 220, tmp) }
            origens.clear(); origens += f
            folhas.clear(); folhas.addAll(l.mapIndexed { i, b -> FolhaNaGrade(0, i, b) })
            ordem.clear(); ordem.addAll(l.indices); giros.clear(); sel = -1
        }.onFailure { vm.avisar(motivo(it, "Não foi possível abrir o arquivo.")) }
        ocupado = null
    }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pronto
        if (dest != null && f != null) escopo.launch {
            withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) }
            vm.avisar("PDF salvo", "Abrir") { vm.abrir(dest, persistir = true) }
        }
    }
    /** Põe uma folha depois da escolhida, ou no fim, e a deixa escolhida. */
    fun por(novas: List<FolhaNaGrade>, giro: Int = 0) {
        val onde = if (sel in ordem.indices) sel + 1 else ordem.size
        novas.forEachIndexed { k, n -> folhas += n; ordem.add(onde + k, folhas.lastIndex); if (giro != 0) giros[folhas.lastIndex] = giro }
        sel = onde
    }
    val inserir = rememberEscolher(tiposDoc) { a ->
        escopo.launch {
            ocupado = "Lendo páginas"
            runCatching {
                val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, "${origens.size}_" + a.nome) }
                val l = pastaTemp(ctx).let { tmp -> Mu.run { Ferramentas.miniaturas(f, 220, tmp) } }
                origens += f
                por(l.mapIndexed { i, b -> FolhaNaGrade(origens.lastIndex, i, b) })
                vm.avisar(if (l.size == 1) "1 página inserida" else "${l.size} páginas inseridas")
            }.onFailure { vm.avisar(motivo(it, "Não foi possível abrir o arquivo.")) }
            ocupado = null
        }
    }
    Esqueleto(
        Ferramenta.ORGANIZAR.titulo,
        if (folhas.isEmpty()) Ferramenta.ORGANIZAR.descricao else "Segure e arraste para mudar a ordem. Toque para girar, duplicar, excluir ou inserir depois dela.",
        { vm.voltar() }, "Salvar PDF", ordem.isNotEmpty(), {
            val a = arq ?: return@Esqueleto
            escopo.launch {
                ocupado = "Salvando"
                val r = runCatching {
                    val tmp = pastaTemp(ctx)
                    val s = File(tmp, nomeBase(a.nome) + " (organizado).pdf")
                    Mu.run { Ferramentas.montar(origens.toList(), ordem.map { o -> folhas[o].let { Ferramentas.Folha(it.arquivo, it.pagina, giros[o] ?: 0) } }, s, tmp) }
                    s
                }
                ocupado = null
                r.onSuccess { pronto = it; salvar.launch(it.name) }.onFailure { vm.avisar("Não foi possível salvar.") }
            }
        }, ocupado, rolar = false,
    ) {
        if (folhas.isEmpty()) ArquivoEscolhido(arq, escolher)
        else {
            if (sel in ordem.indices) Row(
                Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer).padding(6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                BotaoIcone(G.Copy, { val o = ordem[sel]; por(listOf(folhas[o]), giros[o] ?: 0) }, descricao = "Duplicar")
                BotaoIcone(G.Blank, { por(listOf(FolhaNaGrade(-1, 0, null))) }, descricao = "Inserir página em branco")
                BotaoIcone(G.Insert, { inserir() }, descricao = "Inserir de outro arquivo")
                BotaoIcone(G.ArrowLeft, descricao = "Mover para antes", aoTocar = { if (sel > 0) { val x = ordem.removeAt(sel); ordem.add(sel - 1, x); sel-- } })
                BotaoIcone(G.ArrowRight, descricao = "Mover para depois", aoTocar = { if (sel < ordem.lastIndex) { val x = ordem.removeAt(sel); ordem.add(sel + 1, x); sel++ } })
                BotaoIcone(G.Rotate, { val o = ordem[sel]; giros[o] = ((giros[o] ?: 0) + 90) % 360 })
                BotaoIcone(G.Trash, { if (ordem.size > 1) { ordem.removeAt(sel); sel = -1 } else vm.avisar("O PDF precisa de pelo menos uma página.") })
            }
            val haptico = LocalHapticFeedback.current
            val grade = rememberLazyGridState()
            var levada by remember { mutableStateOf<Int?>(null) }
            var dedo by remember { mutableStateOf(Offset.Zero) }
            // Distância do dedo ao centro da página, para ela não pular ao ser pega
            var pega by remember { mutableStateOf(Offset.Zero) }
            fun centro(it: LazyGridItemInfo) = Offset(it.offset.x + it.size.width / 2f, it.offset.y + it.size.height / 2f)
            fun trocar() {
                val o = levada ?: return
                val alvo = grade.layoutInfo.visibleItemsInfo.firstOrNull {
                    dedo.x >= it.offset.x && dedo.x < it.offset.x + it.size.width && dedo.y >= it.offset.y && dedo.y < it.offset.y + it.size.height
                } ?: return
                val de = ordem.indexOf(o)
                if (alvo.key == o || de < 0 || alvo.index !in ordem.indices) return
                val primeiro = grade.firstVisibleItemIndex; val desvio = grade.firstVisibleItemScrollOffset
                ordem.add(alvo.index, ordem.removeAt(de))
                // Sem isto a grade segue a primeira página visível quando é ela que muda de lugar
                if (de == primeiro || alvo.index == primeiro) grade.requestScrollToItem(primeiro, desvio)
                haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
            // Perto do alto ou do pé, a grade anda sozinha
            LaunchedEffect(levada) {
                while (isActive && levada != null) {
                    val i = grade.layoutInfo; val borda = 90f
                    val v = when { dedo.y < i.viewportStartOffset + borda -> -16f; dedo.y > i.viewportEndOffset - borda -> 16f; else -> 0f }
                    if (v != 0f) { grade.scrollBy(v); trocar() }
                    withFrameNanos { }
                }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(if (larguraJanela() >= 600.dp) 148.dp else 104.dp), Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { p ->
                            // Os lugares dos itens não contam a margem da grade
                            dedo = p + Offset(-14.dp.toPx(), grade.layoutInfo.viewportStartOffset.toFloat())
                            val it = grade.layoutInfo.visibleItemsInfo.firstOrNull {
                                dedo.x >= it.offset.x && dedo.x < it.offset.x + it.size.width && dedo.y >= it.offset.y && dedo.y < it.offset.y + it.size.height
                            }
                            levada = it?.key as? Int
                            if (it != null) { pega = centro(it) - dedo; sel = -1; haptico.performHapticFeedback(HapticFeedbackType.LongPress) }
                        },
                        onDragEnd = { levada = null }, onDragCancel = { levada = null },
                    ) { c, d -> c.consume(); dedo += d; trocar() }
                },
                state = grade,
                // Com a página na mão, só ela se move: a rolagem da grade tomaria o gesto
                userScrollEnabled = levada == null,
                contentPadding = PaddingValues(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(ordem, key = { _, o -> o }) { i, o ->
                    val b = folhas[o].imagem
                    val leva = o == levada
                    Column(
                        (if (leva) Modifier.zIndex(1f).graphicsLayer {
                            grade.layoutInfo.visibleItemsInfo.firstOrNull { it.key == o }?.let {
                                val p = dedo + pega - centro(it); translationX = p.x; translationY = p.y
                            }
                            scaleX = 1.06f; scaleY = 1.06f
                        } else Modifier.animateItem()).semantics {
                            contentDescription = if (folhas[o].arquivo < 0) "Página em branco, na posição ${i + 1}" else "Página ${folhas[o].pagina + 1}, na posição ${i + 1}"
                            customActions = listOfNotNull(
                                if (i > 0) CustomAccessibilityAction("Mover para antes") { ordem.add(i - 1, ordem.removeAt(i)); true } else null,
                                if (i < ordem.lastIndex) CustomAccessibilityAction("Mover para depois") { ordem.add(i + 1, ordem.removeAt(i)); true } else null,
                            )
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(8.dp))
                                .border(if (i == sel) 3.dp else 1.dp, if (i == sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .background(Color.White).clickable { sel = if (sel == i) -1 else i },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize().padding(4.dp).rotate((giros[o] ?: 0).toFloat()), contentScale = ContentScale.Fit)
                        }
                        Text("${i + 1}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

// ---------------- Comprimir ----------------

@Composable
private fun Comprimir(vm: AppViewModel) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var arq by remember { mutableStateOf<Escolhido?>(null) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    var resultado by remember { mutableStateOf<String?>(null) }
    val escolher = rememberEscolher(arrayOf("application/pdf")) { arq = it; resultado = null; pronto = null }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pronto
        if (dest != null && f != null) escopo.launch { withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) }; vm.avisar("PDF salvo", "Abrir") { vm.abrir(dest, persistir = true) } }
    }
    Esqueleto(Ferramenta.COMPRIMIR.titulo, Ferramenta.COMPRIMIR.descricao, { vm.voltar() },
        if (pronto == null) "Comprimir" else "Salvar PDF menor", arq != null, {
            val a = arq ?: return@Esqueleto
            val p = pronto
            if (p != null) salvar.launch(p.name) else escopo.launch {
                ocupado = "Comprimindo"
                val r = runCatching {
                    val tmp = pastaTemp(ctx)
                    val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, a.nome) }
                    val s = File(tmp, nomeBase(a.nome) + " (comprimido).pdf")
                    Mu.run { Ferramentas.comprimir(f, s, tmp) }
                    f.length() to s
                }
                ocupado = null
                r.onSuccess { (antes, s) ->
                    val depois = s.length()
                    val pct = if (antes > 0) ((1.0 - depois.toDouble() / antes) * 100).toInt() else 0
                    resultado = if (depois < antes) "De ${Arquivos.tamanhoLegivel(antes)} para ${Arquivos.tamanhoLegivel(depois)}, $pct% menor."
                    else "Este PDF já estava compacto: ${Arquivos.tamanhoLegivel(antes)}."
                    pronto = s
                }.onFailure { vm.avisar(motivo(it, "Não foi possível comprimir.")) }
            }
        }, ocupado) {
        ArquivoEscolhido(arq, escolher, "Escolher PDF")
        resultado?.let {
            Text(it, Modifier.padding(horizontal = 24.dp, vertical = 14.dp), color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp)
        }
        Text(
            "A compressão é sem perda: as imagens e o texto continuam iguais. PDFs com fotos grandes diminuem menos.",
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        )
    }
}

// ---------------- Imagens para PDF ----------------

@Composable
private fun ImagensPdf(vm: AppViewModel) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val itens = remember { mutableStateListOf<Escolhido>() }
    var a4 by remember { mutableStateOf(true) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    val adicionar = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l ->
        l.forEach { u -> val i = Arquivos.info(ctx, u); itens += Escolhido(u, i.nome, i.tamanho) }
    }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pronto
        if (dest != null && f != null) escopo.launch {
            withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) }
            vm.avisar("PDF salvo"); vm.voltar(); vm.abrir(dest, persistir = true)
        }
    }
    Esqueleto(Ferramenta.IMAGENS_PDF.titulo, Ferramenta.IMAGENS_PDF.descricao, { vm.voltar() },
        "Criar PDF", itens.isNotEmpty(), {
            escopo.launch {
                ocupado = "Criando PDF"
                val r = runCatching {
                    val tmp = pastaTemp(ctx)
                    val jpgs = withContext(Dispatchers.IO) {
                        itens.mapIndexed { k, it -> File(tmp, "img_$k.jpg").also { f -> imagemParaJpeg(ctx, it.uri, f) } }
                    }
                    val s = File(tmp, "Imagens.pdf")
                    Mu.run { Ferramentas.imagensParaPdf(jpgs, s, a4) }
                    s
                }
                ocupado = null
                r.onSuccess { pronto = it; salvar.launch(if (itens.size == 1) nomeBase(itens[0].nome) + ".pdf" else "Imagens.pdf") }
                    .onFailure { vm.avisar("Não foi possível criar o PDF: ${it.message ?: "erro"}") }
            }
        }, ocupado) {
        ListaOrdenavel(itens)
        Spacer(Modifier.height(10.dp))
        FilledTonalButton({ adicionar.launch(arrayOf("image/*")) }, Modifier.padding(horizontal = 24.dp).botaoLargo().height(52.dp)) {
            Text(if (itens.isEmpty()) "Escolher imagens" else "Adicionar mais")
        }
        Spacer(Modifier.height(10.dp))
        Cartao {
            LinhaChave("Folha A4", if (a4) "Cada imagem centralizada numa folha A4, com margem" else "Cada página no formato da imagem", a4) { a4 = it }
        }
    }
}

// ---------------- Senha ----------------

@Composable
private fun Senha(vm: AppViewModel) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var arq by remember { mutableStateOf<Escolhido?>(null) }
    var local by remember { mutableStateOf<File?>(null) }
    var protegido by remember { mutableStateOf(false) }
    var senha by remember { mutableStateOf("") }
    var repetida by remember { mutableStateOf("") }
    var errada by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    val escolher = rememberEscolher(arrayOf("application/pdf")) { arq = it }
    LaunchedEffect(arq) {
        val a = arq ?: return@LaunchedEffect
        local = null; senha = ""; repetida = ""; errada = false
        ocupado = "Lendo"
        runCatching {
            val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, a.nome) }
            protegido = Mu.run { Ferramentas.temSenha(f) }
            local = f
        }.onFailure { vm.avisar("Não foi possível abrir o arquivo.") }
        ocupado = null
    }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pronto
        if (dest != null && f != null) escopo.launch {
            runCatching { withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) } }
                .onSuccess { vm.voltar(); vm.avisar("PDF salvo", "Abrir") { vm.abrir(dest, persistir = true) } }
                .onFailure { vm.avisar("Não foi possível salvar.") }
        }
    }
    val problema = if (protegido || senha.isEmpty()) null else Ferramentas.problemaDaSenha(senha)
    val serve = senha.isNotEmpty() && (protegido || problema == null && senha == repetida)
    Esqueleto(Ferramenta.SENHA.titulo, Ferramenta.SENHA.descricao, { vm.voltar() },
        if (protegido) "Salvar cópia sem senha" else "Proteger com senha", local != null && serve, {
            val f = local ?: return@Esqueleto
            val a = arq ?: return@Esqueleto
            val tirar = protegido
            val s = senha
            escopo.launch {
                ocupado = if (tirar) "Tirando a senha" else "Protegendo"
                val r = runCatching {
                    val saida = File(pastaTemp(ctx), nomeBase(a.nome) + if (tirar) " (sem senha).pdf" else " (com senha).pdf")
                    if (Mu.run { if (tirar) Ferramentas.tirarSenha(f, s, saida) else { Ferramentas.porSenha(f, s, saida); true } }) saida else null
                }
                ocupado = null
                r.onSuccess { if (it == null) errada = true else { pronto = it; salvar.launch(it.name) } }
                    .onFailure { vm.avisar(motivo(it, if (tirar) "Não foi possível tirar a senha." else "Não foi possível proteger o arquivo.")) }
            }
        }, ocupado) {
        ArquivoEscolhido(arq, escolher, "Escolher PDF")
        if (local != null) {
            val oculta = androidx.compose.ui.text.input.PasswordVisualTransformation()
            val teclado = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password)
            Spacer(Modifier.height(14.dp))
            CampoLinha(senha, { senha = it; errada = false }, Modifier.padding(horizontal = 24.dp), dica = if (protegido) "Senha atual" else "Senha nova",
                erro = if (errada) "Senha incorreta" else problema, transformacao = oculta, teclado = teclado)
            if (!protegido) {
                Spacer(Modifier.height(14.dp))
                CampoLinha(repetida, { repetida = it }, Modifier.padding(horizontal = 24.dp), dica = "Repita a senha",
                    erro = if (repetida.isNotEmpty() && repetida != senha) "As senhas não são iguais" else null, transformacao = oculta, teclado = teclado)
            }
            Text(
                if (protegido) "O arquivo original continua com a senha."
                else "Guarde bem a senha: sem ela ninguém abre a cópia, nem este app. O arquivo original continua sem senha.",
                Modifier.padding(horizontal = 24.dp, vertical = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            )
        }
    }
}

// ---------------- Assinar / Formulário / Tarjar ----------------

@Composable
private fun AbrirNoLeitor(vm: AppViewModel, f: Ferramenta) {
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            vm.voltar()
            vm.abrir(u, persistir = true, modo = when (f) {
                Ferramenta.ASSINAR -> ModoLeitor.ASSINAR; Ferramenta.TARJAR -> ModoLeitor.TARJAR; Ferramenta.MEDIR -> ModoLeitor.MEDIR; else -> ModoLeitor.FORMULARIO
            })
        }
    }
    Esqueleto(f.titulo, f.descricao, { vm.voltar() }, "Escolher PDF", true, { escolher.launch(arrayOf("application/pdf")) }) {
        Text(
            if (f == Ferramenta.ASSINAR)
                "A assinatura é desenhada à mão e colocada como anotação no PDF. Não é uma assinatura digital com certificado."
            else if (f == Ferramenta.TARJAR)
                "Arraste sobre cada trecho. O texto, a parte da imagem e os comentários que estiverem embaixo saem do arquivo, junto com o título, o autor e o texto para leitores de tela do documento. O resultado é sempre uma cópia: o original continua com o conteúdo."
            else if (f == Ferramenta.MEDIR)
                "Diga a escala do desenho e toque nos pontos: a medida se prende nas linhas e nos cantos. Sem saber a escala, meça algo de tamanho conhecido e o app a calcula. Para desenhos DWG e DXF, converta antes para PDF."
            else "Os campos de texto, caixas de seleção e listas do PDF ficam tocáveis. Salve no fim para guardar o que preencheu.",
            Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
        )
    }
}

// ---------------- Formatos que chegam depois ----------------

@Composable
fun EmBreve(vm: AppViewModel, tela: Tela.EmBreve) {
    val ctx = LocalContext.current
    val etapa = when (tela.tipo) {
        Tipo.OFFICE -> "Este arquivo do Office não abriu aqui."
        Tipo.DESENHO -> "Este desenho não abriu aqui."
        else -> "Este tipo de arquivo ainda não abre no app."
    }
    Esqueleto(tela.nome, etapa, { vm.voltar() }, "Abrir com outro app", true, {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(tela.uri, ctx.contentResolver.getType(tela.uri) ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(i, null)) }.onFailure { vm.avisar("Nenhum app abre este arquivo.") }
    }) {
        Box(Modifier.fillMaxWidth().padding(top = 30.dp), contentAlignment = Alignment.Center) {
            val (fundo, frente) = coresDoTipo(tela.tipo)
            Bolinha(fundo, frente, 96.dp, etiqueta = Tipo.extensao(tela.nome).uppercase().take(4))
        }
    }
}

// ---------------- Reconhecer texto ----------------

@Composable
private fun ReconhecerTexto(vm: AppViewModel) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var arq by remember { mutableStateOf<Escolhido?>(null) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    var resultado by remember { mutableStateOf<String?>(null) }
    val escolher = rememberEscolher(arrayOf("application/pdf", "image/*")) { arq = it; pronto = null; resultado = null }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = pronto
        if (dest != null && f != null) escopo.launch {
            withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) }
            vm.voltar(); vm.avisar("PDF salvo", "Abrir") { vm.abrir(dest, persistir = true) }
        }
    }
    Esqueleto(Ferramenta.OCR.titulo, Ferramenta.OCR.descricao, { vm.voltar() },
        if (pronto == null) "Reconhecer texto" else "Salvar PDF com texto", arq != null, {
            val a = arq ?: return@Esqueleto
            val p = pronto
            if (p != null) salvar.launch(p.name) else escopo.launch {
                ocupado = "Lendo o arquivo"
                try {
                    val tmp = pastaTemp(ctx)
                    val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, a.nome) }
                    val s = File(tmp, nomeBase(a.nome) + " (com texto).pdf")
                    val r = Conversor(ctx).pdfComTexto(f, s) { i, n -> ocupado = if (n == 1) "Reconhecendo o texto" else "Reconhecendo o texto, página $i de $n" }
                    resultado = when {
                        r.semTexto == 0 -> "Este PDF já tem texto em todas as páginas."
                        r.lidas.isEmpty() -> "Não encontrei texto nas páginas."
                        else -> (if (r.lidas.size == 1) "Texto reconhecido em 1 página." else "Texto reconhecido em ${r.lidas.size} páginas.") + " A aparência do documento não muda."
                    }
                    if (r.lidas.isNotEmpty()) pronto = s
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
                    vm.avisar(Conversor.mensagem(e))
                } finally { ocupado = null }
            }
        }, ocupado) {
        ArquivoEscolhido(arq, escolher, "Escolher PDF ou foto")
        resultado?.let {
            Text(it, Modifier.padding(horizontal = 24.dp, vertical = 14.dp), color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp)
        }
        Text(
            "Lê texto impresso em português e em outras línguas com alfabeto latino. Letra de mão e fotos tremidas podem sair com erros. Para editar o texto, use o conversor e escolha Word.",
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        )
    }
}
