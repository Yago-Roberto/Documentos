// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.viewer

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.doc.Medida
import com.docs.yrrc.doc.TipoMedida
import com.docs.yrrc.doc.Traco
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.ModoLeitor
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.CampoLinha
import com.docs.yrrc.ui.common.Dialogo
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.ItemPilula
import com.docs.yrrc.ui.common.LocalVidro
import com.docs.yrrc.ui.common.Pontilhado
import com.docs.yrrc.ui.common.Menu
import com.docs.yrrc.ui.common.fonteVidro
import com.docs.yrrc.ui.common.sombraDoTopo
import com.docs.yrrc.ui.common.enviarTexto
import com.docs.yrrc.ui.common.vidro
import com.docs.yrrc.ui.home.BarraBusca
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.docs.yrrc.ui.common.larguraJanela
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalView
import com.docs.yrrc.ui.common.abrirEmJanela
import com.docs.yrrc.ui.common.cabeOutraJanela
import com.docs.yrrc.ui.common.dobra
import com.docs.yrrc.ui.common.imprimir
import com.docs.yrrc.ui.common.levarTexto
import kotlin.math.abs

@Composable
fun Leitor(vm: AppViewModel, tela: Tela.Leitor) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val e = remember(tela.uri) { EstadoLeitor(ctx.applicationContext, tela.uri, tela.nome, escopo) }
    e.aviso = { vm.avisar(it) }
    DisposableEffect(e) {
        e.abrir()
        onDispose { e.fechar() }
    }
    LaunchedEffect(e.carregando, e.doc) {
        if (!e.carregando && e.doc != null && e.ehPdf) when (tela.modo) {
            ModoLeitor.ASSINAR -> e.ferramenta = Ferr.ASSINAR
            ModoLeitor.FORMULARIO -> vm.avisar("Toque nos campos para preencher.")
            ModoLeitor.TARJAR -> e.ferramenta = Ferr.TARJAR
            ModoLeitor.MEDIR -> e.ferramenta = Ferr.MEDIR
            ModoLeitor.NORMAL -> {}
        }
    }

    val noturno by vm.noturno.collectAsState()
    var cromo by remember { mutableStateOf(true) }
    var buscando by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmarSaida by remember { mutableStateOf(false) }
    var verSumario by remember { mutableStateOf(false) }
    var irPara by remember { mutableStateOf(false) }
    var pedirTexto by remember { mutableStateOf<Pair<Int, Pair<Offset, Float>>?>(null) }
    var pedirAssinatura by remember { mutableStateOf(false) }
    var notaNova by remember { mutableStateOf(false) }
    // Página em que a leitura em texto corrido começa
    var lendo by remember { mutableStateOf<Int?>(null) }
    var apagarPerg by remember { mutableStateOf<Triple<Int, Int, Unit>?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val lista = rememberLazyListState()
    val horiz = rememberScrollState()
    val clip = LocalClipboard.current
    val haptico = LocalHapticFeedback.current
    val podeConverter = remember(tela.nome) { Formatos.alvos(tela.nome).isNotEmpty() }
    val cs = MaterialTheme.colorScheme

    val salvarCopia = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        if (u != null) e.salvarCopia(u)
    }
    fun nomeCopia() = if (e.temTarja) e.nome.substringBeforeLast('.') + " (tarjado).pdf" else if (e.ehPdf && !e.doOffice) e.nome.substringBeforeLast('.') + " (editado).pdf" else e.nome.substringBeforeLast('.') + ".pdf"

    val view = LocalView.current
    val outraJanela = cabeOutraJanela()
    val outro = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { vm.guardarAcesso(u); abrirEmJanela(ctx, u) } }
    SideEffect { vm.pendente = e.pendente }
    DisposableEffect(e) { onDispose { vm.pendente = false } }

    // Trocar de ferramenta fixa a assinatura que estava solta e desfaz a seleção de texto
    LaunchedEffect(e.ferramenta) { e.comStylus = false; if (e.ferramenta != Ferr.ASSINAR) e.fixarAssinatura(); if (e.ferramenta != null) e.selecao = null }

    var pedirEscala by remember { mutableStateOf(false) }
    LaunchedEffect(e.ferramenta) { if (e.ferramenta == Ferr.MEDIR) { if (e.escalaMedida == null) pedirEscala = true } else e.medindo = null }
    BackHandler(enabled = e.ferramenta != null) { if (e.medindo != null) e.medindo = null else if (e.posta != null) e.posta = null else e.ferramenta = null }
    BackHandler(enabled = buscando && e.ferramenta == null) { buscando = false; e.limparBusca() }
    BackHandler(enabled = e.alterado && e.ferramenta == null && !buscando) { confirmarSaida = true }
    BackHandler(enabled = e.selecao != null) { e.selecao = null }
    fun copiar(t: String) {
        escopo.launch { clip.setClipEntry(ClipEntry(ClipData.newPlainText("texto", t))) }
        vm.avisar("Texto copiado")
    }

    // Duas páginas lado a lado: escolha de quem lê numa tela larga, ou o aparelho meio aberto como um livro
    val duasPaginas by vm.duasPaginas.collectAsState()
    val larga = larguraJanela()
    val livro = dobra()?.takeIf { it.emPe && e.total > 1 && abs((it.ini + it.fim - larga).value) < 16f }
    val colunas = if (e.total > 1 && (livro != null || duasPaginas && larga >= 600.dp)) 2 else 1
    val linhas = (e.total + colunas - 1) / colunas

    val paginaAtual by remember(colunas) { derivedStateOf { lista.paginaEmFoco() * colunas } }
    val aVista = paginaAtual..(paginaAtual + colunas - 1).coerceIn(paginaAtual, (e.total - 1).coerceAtLeast(paginaAtual))
    val rotulo = if (aVista.first == aVista.last) "${(paginaAtual + 1).coerceAtMost(e.total)}" else "${aVista.first + 1} e ${aVista.last + 1}"
    var mostrarIndicador by remember { mutableStateOf(false) }
    var arrastandoBarra by remember { mutableStateOf(false) }
    LaunchedEffect(lista.isScrollInProgress, arrastandoBarra) {
        if (lista.isScrollInProgress || arrastandoBarra) mostrarIndicador = true else { delay(1500); mostrarIndicador = false }
    }
    // Vai até o resultado da busca escolhido
    LaunchedEffect(e.acertoAtual) {
        e.acertos.getOrNull(e.acertoAtual)?.let { lista.animateScrollToItem(it.pagina / colunas) }
    }

    // Com teclado, os atalhos valem sem precisar tocar na página antes
    val foco = remember { FocusRequester() }
    LaunchedEffect(buscando, e.carregando) { if (!buscando && !e.carregando) runCatching { foco.requestFocus() } }
    fun rolar(telas: Float) { escopo.launch { lista.animateScrollBy(lista.layoutInfo.viewportSize.height * telas) } }
    fun atalho(k: KeyEvent): Boolean {
        if (k.type != KeyEventType.KeyDown || buscando || e.doc == null) return false
        if (k.isCtrlPressed) when (k.key) {
            Key.C -> copiar((e.selecao ?: return false).conteudo)
            Key.A -> e.selecionarTudo(paginaAtual)
            Key.F -> buscando = true
            Key.G -> irPara = true
            Key.S -> if (e.pendente && e.ehPdf) e.salvar { ok -> if (!ok) salvarCopia.launch(nomeCopia()) }
            Key.Z -> if (k.isShiftPressed) { if (e.podeRefazer) e.refazer() } else if (e.podeDesfazer) e.desfazer()
            Key.Y -> if (e.podeRefazer) e.refazer()
            Key.Equals, Key.Plus, Key.NumPadAdd -> zoom = (zoom * 1.25f).coerceAtMost(5f)
            Key.Minus, Key.NumPadSubtract -> zoom = (zoom / 1.25f).coerceAtLeast(1f)
            Key.Zero, Key.NumPad0 -> zoom = 1f
            else -> return false
        } else when (k.key) {
            Key.Escape -> if (e.selecao != null) e.selecao = null else if (e.posta != null) e.posta = null else if (e.ferramenta != null) e.ferramenta = null else return false
            Key.PageDown -> rolar(0.9f)
            Key.PageUp -> rolar(-0.9f)
            Key.Spacebar -> rolar(if (k.isShiftPressed) -0.9f else 0.9f)
            Key.DirectionDown -> rolar(0.12f)
            Key.DirectionUp -> rolar(-0.12f)
            Key.MoveHome -> escopo.launch { lista.scrollToItem(0) }
            Key.MoveEnd -> escopo.launch { lista.scrollToItem((linhas - 1).coerceAtLeast(0)) }
            else -> return false
        }
        return true
    }
    // Em tela larga, as páginas ficam numa tira ao lado, sempre à vista
    val tira = cromo && livro == null && larga >= 840.dp && e.total > 1 && e.doc != null && !e.carregando
    val ladoTira = if (tira) LARGURA_TIRA else 0.dp
    // No modo livro as barras ficam na metade da direita, para nenhum botão cair em cima da dobra
    val ladoBarras = livro?.fim ?: ladoTira

    val haze = rememberHazeState()
    CompositionLocalProvider(LocalVidro provides haze) {
    Box(Modifier.fillMaxSize().focusRequester(foco).onKeyEvent(::atalho).focusable()) {
        Box(Modifier.fillMaxSize().background(if (noturno) Color(0xFF000000) else cs.surfaceContainerHighest.copy(alpha = 0.55f)).fonteVidro()) {
        when {
            e.erro != null -> Mensagem(e.erro!!) { vm.voltar() }
            e.pedindoSenha -> PedirSenha(e.senhaErrada, { e.senha(it) }, { vm.voltar() })
            e.carregando || e.doc == null -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                e.preparando?.let {
                    Spacer(Modifier.height(16.dp))
                    Text(it, color = cs.onBackground, fontSize = 16.sp)
                    Text("A primeira vez leva um pouco mais", color = cs.onSurfaceVariant, fontSize = 13.sp)
                }
            }
            else -> BoxWithConstraints(Modifier.fillMaxSize().padding(start = ladoTira)) {
                val areaW = maxWidth
                // Num tablet deitado a página na largura toda mostraria só um pedaço dela
                val baseW = if (livro != null) areaW else minOf(areaW, LARGURA_PAGINA * colunas)
                val vao = (livro?.vao ?: 0.dp) + if (livro != null) 16.dp else 10.dp
                fun larguraDe(z: Float) = (baseW * z - 16.dp - vao * (colunas - 1)) / colunas
                val densidade = LocalDensity.current
                val larguraDp = baseW * zoom
                val larguraPag = larguraDe(zoom)
                val larguraPx = with(densidade) { larguraPag.toPx() }
                // Espaço que sobra de cada lado da página, com o zoom [z]
                fun margem(z: Float) = with(densidade) { ((areaW - baseW * z) / 2).coerceAtLeast(0.dp).toPx() }
                // Dobrar, abrir ou girar muda o tamanho da página: o ponto da leitura continua no mesmo lugar dela
                // Tem de ser pedido antes de a lista se medir: depois, ela já teria passado para outra página
                val pag1 = larguraDe(1f).value
                val antes = remember { Arranjo(pag1, colunas) }
                if (antes.largura != pag1 || antes.colunas != colunas) {
                    Snapshot.withoutReadObservation {
                        val p = antes.pagina(lista.firstVisibleItemIndex)
                        lista.requestScrollToItem(p / colunas, (lista.firstVisibleItemScrollOffset * pag1 / antes.largura).toInt())
                        antes.mudar(pag1, colunas, p)
                    }
                }
                Box(
                    Modifier.fillMaxSize()
                        .pointerInput2 { centro, fator ->
                            val novo = (zoom * fator).coerceIn(1f, 5f)
                            val f = novo / zoom
                            if (f != 1f) {
                                val antes = margem(zoom)
                                zoom = novo
                                escopo.launch {
                                    horiz.scrollTo(((horiz.value + centro.x - antes) * f + margem(novo) - centro.x).toInt().coerceAtLeast(0))
                                    lista.scrollBy((lista.firstVisibleItemScrollOffset + centro.y) * (f - 1f))
                                }
                            }
                        }
                        .horizontalScroll(horiz, enabled = zoom > 1.01f && (e.ferramenta == null || e.ferramenta == Ferr.MEDIR || e.ferramenta == Ferr.CANETA && e.comStylus))
                ) {
                    LazyColumn(
                        state = lista,
                        modifier = Modifier.width(maxOf(larguraDp, areaW)).fillMaxHeight(),
                        userScrollEnabled = e.ferramenta == null || e.ferramenta == Ferr.TEXTO || e.ferramenta == Ferr.APAGAR ||
                            e.ferramenta == Ferr.ASSINAR || e.ferramenta == Ferr.MEDIR || e.ferramenta == Ferr.CANETA && e.comStylus,
                        contentPadding = PaddingValues(top = if (cromo) 112.dp else 40.dp, bottom = if (cromo) 180.dp else 40.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // A chave muda com o número de colunas: senão as linhas antigas ainda desenhariam páginas que não vão aparecer
                        items(linhas, key = { it * 2 + colunas - 1 }) { linha -> Row(Modifier.fillMaxWidth().wrapContentWidth(), Arrangement.spacedBy(vao)) { for (col in 0 until colunas) key(linha * colunas + col) {
                            val idx = linha * colunas + col
                            // A última página, quando sobra sozinha, continua no lado dela
                            if (idx >= e.doc!!.paginas.size) Spacer(Modifier.width(larguraPag)) else Box(Modifier.width(larguraPag).shadow(2.dp, RoundedCornerShape(3.dp))) {
                                Pagina(
                                    e, idx, larguraPag, larguraPx, noturno,
                                    aoTocarVazio = { cromo = !cromo },
                                    aoDuploToque = { p ->
                                        val novo = if (zoom > 1.2f) 1f else 2.5f
                                        val f = novo / zoom
                                        zoom = novo
                                        escopo.launch {
                                            if (novo == 1f) horiz.scrollTo(0)
                                            else horiz.scrollTo(((p.x + col * (larguraPx + with(densidade) { vao.toPx() })) * f + margem(novo) - with(densidade) { areaW.toPx() } / 2).toInt().coerceAtLeast(0))
                                        }
                                    },
                                    aoLevar = { e.selecao?.let { levarTexto(view, it.conteudo) } },
                                    aoSegurar = { p, esc, paragrafo ->
                                        e.segurar(idx, p, esc, paragrafo, { ind -> apagarPerg = Triple(idx, ind, Unit) }) {
                                            haptico.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    aoPedirTexto = { p, esc -> pedirTexto = idx to (p to esc) },
                                    aoPedirAssinatura = { pedirAssinatura = true },
                                )
                            }
                        } } }
                    }
                }
            }
        }
        if (ladoTira > 0.dp) TiraPaginas(e, aVista, noturno, Modifier.width(ladoTira).fillMaxHeight()) { escopo.launch { lista.animateScrollToItem(it / colunas) } }
        }

        // Barra de cima
        AnimatedVisibility(cromo || buscando, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
            if (buscando) {
                Column(Modifier.sombraDoTopo(0.78f, 0.96f).padding(bottom = 22.dp)) {
                    BarraBusca(e.busca, { e.buscar(it) }, { buscando = false; e.limparBusca() }, dica = "Pesquisar no documento")
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        val n = e.acertos.size
                        Text(
                            when {
                                e.buscandoProgresso != null -> "Pesquisando…"
                                e.busca.isBlank() -> ""
                                n == 0 -> "Nada encontrado"
                                else -> "${e.acertoAtual + 1} de $n  ·  página ${e.acertos[e.acertoAtual].pagina + 1}"
                            },
                            Modifier.weight(1f), color = cs.onSurfaceVariant, fontSize = 13.sp,
                        )
                        BotaoIcone(G.ChevronUp, { if (n > 0) e.acertoAtual = (e.acertoAtual - 1 + n) % n }, tamanho = 40.dp)
                        BotaoIcone(G.ChevronDown, { if (n > 0) e.acertoAtual = (e.acertoAtual + 1) % n }, tamanho = 40.dp)
                    }
                    if (e.buscandoProgresso != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().sombraDoTopo(0.78f, 0.96f).statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BotaoIcone(G.Back, { if (e.pendente) confirmarSaida = true else vm.voltar() }, Modifier.vidro(CircleShape))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(e.nome, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = cs.onBackground)
                        if (e.total > 0) Text(
                            if (e.pendente) "$rotulo de ${e.total}  ·  não salvo" else if (' ' in rotulo) "Páginas $rotulo de ${e.total}" else "Página $rotulo de ${e.total}",
                            fontSize = 12.5.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(Modifier.vidro(RoundedCornerShape(50)).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (e.pendente && e.ehPdf) BotaoIcone(G.Save, { e.salvar { ok -> if (!ok) salvarCopia.launch(nomeCopia()) } }, tint = cs.primary)
                    BotaoIcone(G.Search, { buscando = true })
                    Box {
                        BotaoIcone(G.More, { menu = true })
                        Menu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Compartilhar") }, { menu = false; e.compartilhar() })
                            DropdownMenuItem({ Text("Imprimir") }, { menu = false; e.prepararImpressao { f -> imprimir(ctx, f, e.nome, e.total) } })
                            if (podeConverter) DropdownMenuItem({ Text("Converter") }, {
                                menu = false
                                if (e.pendente) vm.avisar("Salve as mudanças antes de converter.")
                                else if (e.diferente) vm.avisar("Abra a cópia salva para converter.") else vm.converter(listOf(e.uri))
                            })
                            Pontilhado()
                            if (e.sumario.isNotEmpty()) DropdownMenuItem({ Text("Sumário") }, { menu = false; verSumario = true })
                            DropdownMenuItem({ Text("Ir para página") }, { menu = false; irPara = true })
                            DropdownMenuItem({ Text("Ler como texto") }, { menu = false; e.selecao = null; lendo = paginaAtual })
                            if (e.total > 1 && livro == null && larga >= 600.dp) DropdownMenuItem({ Text(if (duasPaginas) "Uma página por vez" else "Duas páginas lado a lado") }, { menu = false; vm.alternarDuasPaginas() })
                            if (outraJanela) DropdownMenuItem({ Text("Abrir outro ao lado") }, { menu = false; outro.launch(arrayOf("*/*")) })
                            DropdownMenuItem({ Text(if (noturno) "Páginas claras" else "Modo noturno") }, { menu = false; vm.alternarNoturno() })
                            Pontilhado()
                            DropdownMenuItem({ Text("Copiar texto da página") }, {
                                menu = false
                                e.copiarTexto(paginaAtual) { t ->
                                    if (t.isNotBlank()) copiar(t)
                                    else vm.avisar(if (e.ehPdf) "Esta página não tem texto. Use Reconhecer texto no menu." else "Esta página não tem texto")
                                }
                            })
                            if (e.ehPdf && !e.doOffice) DropdownMenuItem({ Text("Reconhecer texto") }, { menu = false; e.reconhecer() })
                            if (e.ehPdf) DropdownMenuItem({ Text("Tarjar trechos") }, { menu = false; e.ferramenta = Ferr.TARJAR })
                            if (e.ehPdf) DropdownMenuItem({ Text("Medir em escala") }, { menu = false; e.ferramenta = Ferr.MEDIR })
                            Pontilhado()
                            if (e.ehPdf) {
                                if (e.pendente) DropdownMenuItem({ Text("Salvar") }, { menu = false; e.salvar { ok -> if (!ok) salvarCopia.launch(nomeCopia()) } })
                                DropdownMenuItem({ Text("Salvar cópia") }, { menu = false; salvarCopia.launch(nomeCopia()) })
                            } else {
                                DropdownMenuItem({ Text("Salvar como PDF") }, { menu = false; salvarCopia.launch(nomeCopia()) })
                            }
                        }
                    }
                    }
                }
            }
        }

        // Indicador de página
        AnimatedVisibility(
            mostrarIndicador && !arrastandoBarra && e.total > 0, Modifier.align(Alignment.BottomCenter).padding(start = ladoBarras).navigationBarsPadding().padding(bottom = if (cromo) 150.dp else 24.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            Text(
                "$rotulo / ${e.total}",
                Modifier.vidro(RoundedCornerShape(15.dp)).padding(horizontal = 16.dp, vertical = 6.dp),
                fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = cs.onBackground,
            )
        }

        // Barra de rolagem dos documentos longos
        AnimatedVisibility(
            mostrarIndicador && linhas >= PAGINAS_PARA_BARRA && e.doc != null && !e.carregando,
            Modifier.align(Alignment.CenterEnd).statusBarsPadding().navigationBarsPadding()
                .padding(top = if (cromo || buscando) 78.dp else 24.dp, bottom = if (cromo) 150.dp else 24.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) { BarraRolagem(lista, linhas, "$rotulo / ${e.total}", { arrastandoBarra = it }) }

        // Barra de ferramentas de baixo
        AnimatedVisibility(
            (cromo || e.selecao != null) && !buscando && e.doc != null && !e.carregando, Modifier.align(Alignment.BottomCenter).padding(start = ladoBarras),
            enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it },
        ) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val f = e.ferramenta
                if (f == Ferr.MEDIR) OpcoesMedir(e) { pedirEscala = true } else if (f != null) OpcoesFerramenta(e, f, aoNovaAssinatura = { pedirAssinatura = true })
                Spacer(Modifier.height(10.dp))
                val sel = e.selecao
                if (sel != null) BarraSelecao(
                    podeMarcar = e.ehPdf, marcada = sel.anotacao >= 0,
                    aoCopiar = { copiar(sel.conteudo); e.selecao = null },
                    aoMarcar = { if (sel.anotacao >= 0) e.apagarIndice(sel.pagina, sel.anotacao) else e.marcarSelecao(it) },
                    aoNota = { notaNova = true },
                    aoTudo = { e.selecionarTudo() },
                    aoBuscar = { e.selecao = null; buscando = true; e.buscar(sel.conteudo.lineSequence().first().take(100)) },
                    aoEnviar = { enviarTexto(ctx, sel.conteudo) },
                ) else if (e.ehPdf) {
                    BarraEdicao(
                        e.ferramenta,
                        aoEscolher = { nova ->
                            e.ferramenta = if (e.ferramenta == nova) null else nova
                            if (nova == Ferr.ASSINAR && !e.temAssinatura && e.ferramenta == Ferr.ASSINAR) pedirAssinatura = true
                        },
                        aoPaginas = {
                            if (e.pendente) vm.avisar("Salve as mudanças antes de organizar as páginas.")
                            else if (e.diferente) vm.avisar("Abra a cópia salva para organizar as páginas.")
                            else vm.ir(Tela.Ferr(Ferramenta.ORGANIZAR, e.uri, e.nome))
                        },
                    )
                } else {
                    BarraSimples(aoPdf = { salvarCopia.launch(nomeCopia()) }, aoSumario = if (e.sumario.isNotEmpty()) ({ verSumario = true }) else null,
                        aoConverter = if (podeConverter) ({ vm.converter(listOf(e.uri)) }) else null,
                        aoEnviar = { e.compartilhar() })
                }
            }
        }

        // Trabalho em andamento: aviso pequeno no conteúdo, sem cobrir a tela (guia da One UI)
        e.ocupado?.let { t ->
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp)
                    .vidro(RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp))
                Text(t, color = cs.onBackground, fontSize = 15.sp)
            }
        }
    }

    }

    lendo?.let { p -> Leitura(e, p) { pagina -> lendo = null; escopo.launch { lista.scrollToItem(pagina / colunas) } } }

    // ---------- Diálogos ----------
    if (confirmarSaida) Dialogo(
        onDismissRequest = { confirmarSaida = false },
        title = { Text("Salvar as mudanças?") },
        text = { Text("Há anotações ou campos preenchidos que ainda não foram salvos em ${e.nome}.") },
        confirmButton = {
            TextButton({
                confirmarSaida = false
                e.salvar { ok -> if (ok) vm.voltar() else salvarCopia.launch(nomeCopia()) }
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton({ confirmarSaida = false }) { Text("Cancelar") } },
        outroBotao = { TextButton({ confirmarSaida = false; e.alterado = false; vm.voltar() }) { Text("Descartar") } },
    )

    pedirTexto?.let { (pag, pos) ->
        var t by remember { mutableStateOf("") }
        Dialogo(
            onDismissRequest = { pedirTexto = null },
            title = { Text("Texto na página") },
            text = { CampoLinha(t, { t = it }, dica = "Escreva aqui", focar = true, umaLinha = false) },
            confirmButton = { TextButton({ if (t.isNotBlank()) e.texto(pag, pos.first, pos.second, t.trim()); pedirTexto = null }) { Text("Colocar") } },
            dismissButton = { TextButton({ pedirTexto = null }) { Text("Cancelar") } },
            outroBotao = { TextButton({ if (t.isNotBlank()) e.porNota(pag, pos.first, pos.second, t.trim()); pedirTexto = null }) { Text("Como nota") } },
        )
    }

    if (pedirEscala) DialogoEscala(e) { pedirEscala = false }

    if (notaNova) {
        var t by remember { mutableStateOf("") }
        Dialogo(
            onDismissRequest = { notaNova = false },
            title = { Text("Nota") },
            text = { CampoLinha(t, { t = it }, dica = "Escreva sobre o trecho", focar = true, umaLinha = false) },
            confirmButton = { TextButton({ if (t.isNotBlank()) e.marcarSelecao(nota = t.trim()); notaNova = false }) { Text("Salvar") } },
            dismissButton = { TextButton({ notaNova = false }) { Text("Cancelar") } },
        )
    }

    e.nota?.let { n ->
        var t by remember(n) { mutableStateOf(n.texto) }
        Dialogo(
            onDismissRequest = { e.nota = null },
            title = { Text("Nota") },
            text = { CampoLinha(t, { t = it }, nome = "Texto da nota", umaLinha = false) },
            confirmButton = { TextButton({ e.mudarNota(n, t.trim()) }) { Text("Salvar") } },
            dismissButton = { TextButton({ e.nota = null }) { Text("Cancelar") } },
            outroBotao = { TextButton({ e.nota = null; e.apagarIndice(n.pagina, n.indice) }) { Text("Excluir") } },
        )
    }

    if (pedirAssinatura) PadAssinatura(
        aoConfirmar = { tracos, img ->
            e.posta = null; e.assinatura = tracos; e.assinaturaImagem = img
            pedirAssinatura = false; e.ferramenta = Ferr.ASSINAR
            // Com imagem, quem diz isso é a própria barra, que não tem as cores
            if (img == null) vm.avisar("Toque na página onde a assinatura deve ficar.")
        },
        aoCancelar = { pedirAssinatura = false; if (!e.temAssinatura && e.ferramenta == Ferr.ASSINAR) e.ferramenta = null },
    )

    apagarPerg?.let { (pag, ind, _) ->
        Dialogo(
            onDismissRequest = { apagarPerg = null },
            title = { Text("Excluir esta anotação?") },
            confirmButton = { TextButton({ e.apagarIndice(pag, ind); apagarPerg = null }) { Text("Excluir") } },
            dismissButton = { TextButton({ apagarPerg = null }) { Text("Cancelar") } },
        )
    }

    e.campo?.let { c ->
        when (c) {
            is com.docs.yrrc.doc.Campo.Texto -> {
                var t by remember(c) { mutableStateOf(c.valor) }
                Dialogo(
                    onDismissRequest = { e.campo = null },
                    title = { Text("Preencher campo") },
                    text = { CampoLinha(t, { t = it }, nome = "Valor do campo", focar = true, umaLinha = !c.multilinha) },
                    confirmButton = { TextButton({ e.preencher(t) }) { Text("Pronto") } },
                    dismissButton = { TextButton({ e.campo = null }) { Text("Cancelar") } },
                )
            }
            is com.docs.yrrc.doc.Campo.Escolha -> Dialogo(
                onDismissRequest = { e.campo = null },
                title = { Text("Escolha uma opção") },
                text = {
                    // O diálogo já rola; uma lista preguiçosa aqui dentro teria altura infinita e quebraria
                    Column {
                        c.opcoes.forEach { o ->
                            Text(o, Modifier.fillMaxWidth().clickable { e.preencher(o) }.padding(vertical = 12.dp),
                                fontWeight = if (o == c.valor) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                },
                confirmButton = { TextButton({ e.campo = null }) { Text("Cancelar") } },
            )
            else -> e.campo = null
        }
    }

    if (verSumario) Dialogo(
        onDismissRequest = { verSumario = false },
        title = { Text("Sumário") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(e.sumario) { _, s ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = s.pagina >= 0) {
                            verSumario = false; escopo.launch { lista.scrollToItem(s.pagina / colunas) }
                        }.padding(start = (s.nivel * 14).dp, top = 10.dp, bottom = 10.dp),
                    ) {
                        Text(s.titulo, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (s.pagina >= 0) Text("${s.pagina + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton({ verSumario = false }) { Text("Fechar") } },
    )

    if (irPara) {
        var t by remember { mutableStateOf("") }
        Dialogo(
            onDismissRequest = { irPara = false },
            title = { Text("Ir para página") },
            text = {
                CampoLinha(t, { v -> t = v.filter { it.isDigit() }.take(6) }, dica = "1 a ${e.total}", focar = true,
                    teclado = KeyboardOptions(keyboardType = KeyboardType.Number))
            },
            confirmButton = {
                TextButton({
                    val n = t.toIntOrNull()
                    if (n != null && n in 1..e.total) escopo.launch { lista.scrollToItem((n - 1) / colunas) }
                    irPara = false
                }) { Text("Ir") }
            },
            dismissButton = { TextButton({ irPara = false }) { Text("Cancelar") } },
        )
    }
}

/** Pinça com dois dedos ou Ctrl com a roda do mouse: intercepta antes da lista e entrega o centro e o fator de zoom. */
private fun Modifier.pointerInput2(aoZoom: (Offset, Float) -> Unit): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                if (ev.type != PointerEventType.Scroll || !ev.keyboardModifiers.isCtrlPressed) continue
                val c = ev.changes.first()
                if (c.scrollDelta.y != 0f) aoZoom(c.position, if (c.scrollDelta.y > 0) 1 / 1.15f else 1.15f)
                ev.changes.forEach { it.consume() }
            }
        }
    }
).then(
    Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val dedos = ev.changes.count { it.pressed }
                if (dedos >= 2) {
                    val z = ev.calculateZoom()
                    if (z != 1f) aoZoom(ev.calculateCentroid(useCurrent = true), z)
                    ev.changes.forEach { it.consume() }
                }
            } while (ev.changes.any { it.pressed })
        }
    }
)

/**
 * Como as páginas estavam dispostas antes de a tela mudar. Ao passar para duas colunas, a página da direita fica
 * escondida atrás da linha; ela é lembrada aqui, para fechar o aparelho não voltar uma página.
 */
private class Arranjo(var largura: Float, var colunas: Int) {
    private var ultima = 0
    fun pagina(linha: Int) = if (colunas > 1 && ultima / colunas == linha) ultima else linha * colunas
    fun mudar(l: Float, c: Int, p: Int) { largura = l; colunas = c; ultima = p }
}

private val LARGURA_PAGINA = 800.dp
private val LARGURA_TIRA = 156.dp

/** Miniaturas ao lado do documento. A da página em foco vem marcada e a tira a acompanha. */
@Composable
private fun TiraPaginas(e: EstadoLeitor, aVista: IntRange, noturno: Boolean, modifier: Modifier, aoTocar: (Int) -> Unit) {
    val doc = e.doc ?: return
    val cs = MaterialTheme.colorScheme
    val atual = aVista.first
    val lista = rememberLazyListState(atual)
    LaunchedEffect(atual) {
        val v = lista.layoutInfo.visibleItemsInfo
        if (v.none { it.index == atual && it.offset >= 0 && it.offset + it.size <= lista.layoutInfo.viewportEndOffset }) lista.animateScrollToItem(atual, -300)
    }
    // A barra do leitor começa abaixo da barra de status, que varia de um aparelho para outro
    val topo = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LazyColumn(modifier.clipToBounds().background(cs.background), lista, PaddingValues(top = topo + 82.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(doc.paginas, key = { i, _ -> i }) { i, t ->
            val versao = e.versoes[i] ?: 0
            val b by produceState(null as android.graphics.Bitmap?, i, versao) { delay(60); runCatching { value = doc.desenhar(i, 288, versao) } }
            val sel = i in aVista
            Column(
                Modifier.requiredWidth(112.dp).clip(RoundedCornerShape(12.dp)).selectable(sel, role = Role.Tab) { aoTocar(i) }.padding(8.dp)
                    .semantics { contentDescription = "Página ${i + 1}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio((t.largura / t.altura).coerceIn(0.4f, 2.5f)).clip(RoundedCornerShape(6.dp))
                        .background(if (noturno) Color(0xFF111111) else Color.White)
                        .border(if (sel) 2.5.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(6.dp)),
                ) {
                    b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = if (noturno) inverter else null) }
                }
                Text("${i + 1}", Modifier.padding(top = 4.dp), fontSize = 12.5.sp, color = if (sel) cs.primary else cs.onSurfaceVariant,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun BarraEdicao(atual: Ferr?, aoEscolher: (Ferr) -> Unit, aoPaginas: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.vidro(RoundedCornerShape(33.dp)).padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val itens = listOf(
            Triple(G.Mark, "Marcar", Ferr.MARCAR), Triple(G.Pen, "Caneta", Ferr.CANETA), Triple(G.Text, "Texto", Ferr.TEXTO),
            Triple(G.Sign, "Assinar", Ferr.ASSINAR), Triple(G.Pages, "Páginas", null),
        )
        itens.forEach { (g, r, f) ->
            val sel = f != null && f == atual
            ItemPilula(g, r, sel, cs.onBackground, Modifier.width(66.dp),
                if (f != null) Modifier.selectable(sel, role = Role.Tab) { aoEscolher(f) }
                else Modifier.clickable(role = Role.Button, onClick = aoPaginas))
        }
    }
}

@Composable
private fun BarraSimples(aoPdf: () -> Unit, aoSumario: (() -> Unit)?, aoConverter: (() -> Unit)?, aoEnviar: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.vidro(RoundedCornerShape(33.dp)).padding(7.dp),
    ) {
        val itens = buildList {
            add(Triple(G.ToPdf, "Em PDF", aoPdf))
            if (aoSumario != null) add(Triple(G.List, "Sumário", aoSumario))
            if (aoConverter != null) add(Triple(G.Convert, "Converter", aoConverter))
            add(Triple(G.Share, "Compartilhar", aoEnviar))
        }
        itens.forEach { (g, r, acao) ->
            ItemPilula(g, r, false, cs.onBackground, Modifier.width(78.dp), Modifier.clickable(role = Role.Button, onClick = acao))
        }
    }
}

/**
 * O que dá para fazer com o texto selecionado. Fica no lugar da barra de edição, ao alcance do polegar. Num PDF, os jeitos
 * de marcar vêm numa segunda barra, em cima.
 */
@Composable
private fun BarraSelecao(podeMarcar: Boolean, marcada: Boolean, aoCopiar: () -> Unit, aoMarcar: (Traco) -> Unit, aoNota: () -> Unit,
                         aoTudo: () -> Unit, aoBuscar: () -> Unit, aoEnviar: () -> Unit) {
    if (podeMarcar) {
        BarraDeAcoes(
            if (marcada) listOf(Triple(G.Trash, "Desmarcar") { aoMarcar(Traco.FUNDO) })
            else listOf(Triple(G.Mark, "Marcar") { aoMarcar(Traco.FUNDO) }, Triple(G.Underline, "Sublinhar") { aoMarcar(Traco.EMBAIXO) },
                Triple(G.Strike, "Riscar") { aoMarcar(Traco.NO_MEIO) }, Triple(G.Note, "Nota", aoNota)),
        )
        Spacer(Modifier.height(8.dp))
    }
    BarraDeAcoes(listOf(Triple(G.Copy, "Copiar", aoCopiar), Triple(G.SelectAll, "Tudo", aoTudo), Triple(G.Search, "Pesquisar", aoBuscar),
        Triple(G.Share, "Compartilhar", aoEnviar)))
}

@Composable
private fun BarraDeAcoes(itens: List<Triple<G, String, () -> Unit>>) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.vidro(RoundedCornerShape(33.dp)).padding(7.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        itens.forEach { (g, r, acao) ->
            ItemPilula(g, r, false, cs.onBackground, Modifier.width(82.dp), Modifier.clickable(role = Role.Button, onClick = acao))
        }
    }
}

/** Medir: o que se mede, a escala, o valor da medida em andamento e os botões de confirmar e desfazer. */
@Composable
private fun OpcoesMedir(e: EstadoLeitor, aoEscala: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val m = e.medida
    Column(Modifier.padding(horizontal = 12.dp).vidro(RoundedCornerShape(26.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TipoMedida.entries.forEach { t -> com.docs.yrrc.ui.common.Pilula(t.nome, t == e.tipoMedida) { e.mudarTipoMedida(t) } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(aoEscala) { Text(e.escalaMedida?.let { Medida.escalaEscrita(it) } ?: "Escala") }
            Text(
                when {
                    e.escalaMedida == null && m?.pronta == true -> "Diga a escala"
                    m == null -> "Toque nos pontos"
                    !m.pronta -> "Toque no próximo ponto"
                    else -> m.valor
                },
                Modifier.widthIn(min = 120.dp).padding(horizontal = 6.dp), color = cs.onBackground, fontSize = 16.sp,
                fontWeight = if (m?.pronta == true) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (m == null) {
                BotaoIcone(G.Undo, { e.desfazer() }, tamanho = 38.dp, tint = if (e.podeDesfazer) cs.onBackground else cs.outline)
                BotaoIcone(G.Check, { e.ferramenta = null }, tamanho = 38.dp, tint = cs.primary)
            } else {
                BotaoIcone(G.Undo, { e.tirarPontoDaMedida() }, tamanho = 38.dp, descricao = "Tirar o último ponto")
                BotaoIcone(G.Check, { if (e.escalaMedida == null) aoEscala() else e.gravarMedida() }, tamanho = 38.dp,
                    tint = if (m.pronta) cs.primary else cs.outline, descricao = "Gravar a medida")
            }
        }
    }
}

/** A escala escrita no carimbo da planta ou, com uma distância marcada, tirada do tamanho real dela. */
@Composable
private fun DialogoEscala(e: EstadoLeitor, aoFechar: () -> Unit) {
    val m = e.medida?.takeIf { it.pronta && it.tipo != TipoMedida.AREA }
    var escala by remember { mutableStateOf(e.escalaMedida?.let { Medida.escalaEscrita(it).removePrefix("1:") } ?: "") }
    var real by remember { mutableStateOf("") }
    // No papel, a medida tem este tamanho; dividir o real por ele dá a escala
    val nova = if (m != null && real.isNotBlank()) Medida.lerNumero(real)?.let { (it / m.copy(escala = 1f).comprimento).toFloat() } else Medida.lerNumero(escala)
    val numeros = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Dialogo(
        onDismissRequest = aoFechar,
        title = { Text("Escala do desenho") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("1 : ", fontSize = 18.sp)
                    CampoLinha(escala, { escala = it.take(9); real = "" }, dica = "50", nome = "Escala, um para", focar = true, teclado = numeros)
                }
                Spacer(Modifier.height(14.dp))
                if (m != null) CampoLinha(real, { real = it.take(9) }, dica = "Ou o tamanho real do trecho marcado, em metros", teclado = numeros)
                else Text("Não sabe a escala? Feche, marque uma distância que você conhece e volte aqui.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton({ if (nova != null) { e.escalaMedida = nova; aoFechar() } }, enabled = nova != null) { Text("Usar") } },
        dismissButton = { TextButton(aoFechar) { Text("Fechar") } },
    )
}

@Composable
private fun OpcoesFerramenta(e: EstadoLeitor, f: Ferr, aoNovaAssinatura: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 12.dp).vidro(RoundedCornerShape(26.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val aviso = when {
            f == Ferr.TARJAR -> "Arraste sobre o que quer apagar"
            f == Ferr.APAGAR -> "Toque numa anotação para excluir"
            f == Ferr.ASSINAR && e.assinaturaImagem != null -> if (e.posta == null) "Toque onde ela deve ficar" else "Arraste para ajustar"
            else -> null
        }
        if (aviso == null) {
            // As cores dividem o espaço que sobra dos botões, para a barra caber em telas estreitas
            Row(Modifier.weight(1f, fill = false)) { coresAnotacao.forEachIndexed { i, c ->
                val sel = e.corPor[f] == i
                Box(
                    Modifier.weight(1f, fill = false).widthIn(max = 40.dp).aspectRatio(1f).padding(2.dp).clip(CircleShape)
                        .then(if (sel) Modifier.border(2.4.dp, cs.primary, CircleShape) else Modifier)
                        .clickable { e.corPor[f] = i },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.fillMaxSize().padding(5.dp).clip(CircleShape).background(c.cor)) }
            } }
        } else {
            Text(aviso, Modifier.weight(1f, fill = false).padding(horizontal = 8.dp), color = cs.onBackground, fontSize = 14.sp)
        }
        if (f == Ferr.ASSINAR) BotaoIcone(G.Pen, aoNovaAssinatura, tamanho = 38.dp, descricao = "Trocar assinatura")
        Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(26.dp).background(cs.outlineVariant))
        if (e.posta != null) {
            BotaoIcone(G.Close, { e.posta = null }, tamanho = 38.dp, descricao = "Tirar a assinatura")
            BotaoIcone(G.Check, { e.fixarAssinatura() }, tamanho = 38.dp, tint = cs.primary, descricao = "Colocar a assinatura")
            return@Row
        }
        if (f != Ferr.APAGAR && f != Ferr.TARJAR) BotaoIcone(G.Trash, { e.ferramenta = Ferr.APAGAR }, tamanho = 38.dp, descricao = "Excluir anotação")
        BotaoIcone(G.Undo, { e.desfazer() }, tamanho = 38.dp, tint = if (e.podeDesfazer) cs.onBackground else cs.outline)
        BotaoIcone(G.Check, { e.ferramenta = null }, tamanho = 38.dp, tint = cs.primary)
    }
}

@Composable
private fun Mensagem(t: String, aoVoltar: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(t, color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp)
        Spacer(Modifier.height(20.dp))
        Button(aoVoltar) { Text("Voltar") }
    }
}

@Composable
private fun PedirSenha(errada: Boolean, aoEnviar: (String) -> Unit, aoVoltar: () -> Unit) {
    var s by remember { mutableStateOf("") }
    Dialogo(
        onDismissRequest = aoVoltar,
        title = { Text("Documento protegido") },
        text = {
            Column {
                Text("Digite a senha do documento para abrir.")
                Spacer(Modifier.height(12.dp))
                CampoLinha(s, { s = it }, dica = "Senha", erro = if (errada) "Senha incorreta" else null, focar = true,
                    transformacao = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    teclado = KeyboardOptions(keyboardType = KeyboardType.Password))
            }
        },
        confirmButton = { TextButton({ aoEnviar(s) }) { Text("Abrir") } },
        dismissButton = { TextButton(aoVoltar) { Text("Voltar") } },
    )
}
