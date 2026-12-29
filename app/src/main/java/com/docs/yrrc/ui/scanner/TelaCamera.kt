// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.scanner

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.docs.yrrc.scan.Disparo
import com.docs.yrrc.scan.Pagina
import com.docs.yrrc.scan.Quadro
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.Dialogo
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.Glyph
import kotlinx.coroutines.launch
import android.hardware.display.DisplayManager
import com.docs.yrrc.ui.common.dobra

private val Verde = Color(0xFF5FD38A)
private val Vidro = Color(0x99000000)

/** Câmera do scanner: mostra o contorno da folha e fotografa sozinha quando ela fica parada. */
@Composable
fun TelaCamera(vm: AppViewModel, tela: Tela.Scanner) {
    val ctx = LocalContext.current
    val e = vm.scanner
    val haptico = LocalHapticFeedback.current
    val escopo = rememberCoroutineScope()
    val cam = remember { if (tela.refazer != null) e.disparo.rearmar(); CameraScanner(ctx, e.disparo) }
    var automatico by rememberSaveable { mutableStateOf(true) }
    var permitida by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var pedida by rememberSaveable { mutableStateOf(false) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitida = it; pedida = true }
    // Quem volta das Configurações com a permissão dada já encontra a câmera ligada
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permitida = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    TelaEscuraEmPe()

    val perguntar = e.carregado && e.deAntes && tela.refazer == null
    val refazer = tela.refazer
    fun depois() { if (refazer != null) vm.voltar() }
    fun naoDeu() { vm.avisar("Não foi possível usar esta imagem") }

    val importar = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { l ->
        if (l.isNotEmpty()) { e.importar(l, refazer, ::naoDeu); if (refazer != null) vm.voltar() else vm.ir(Tela.ScanPaginas()) }
    }
    val importarUma = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) { e.importar(listOf(u), refazer, ::naoDeu); vm.voltar() }
    }
    fun abrirGaleria() {
        val r = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (refazer != null) importarUma.launch(r) else importar.launch(r)
    }

    // Vindo do botão da galeria do widget, a escolha de fotos abre sozinha, uma vez só e depois da pergunta de continuar
    var galeriaAberta by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(e.carregado, perguntar) { if (tela.galeria && e.carregado && !perguntar && !galeriaAberta) { galeriaAberta = true; abrirGaleria() } }

    val clarao = remember { Animatable(0f) }
    fun fotografar() {
        val f = e.novaFoto()
        cam.fotografar(f, naFoto = {
            haptico.performHapticFeedback(HapticFeedbackType.Confirm)
            escopo.launch { clarao.snapTo(0.85f); clarao.animateTo(0f, tween(260)) }
        }, pronto = { q -> e.adicionar(f, q, refazer, ::naoDeu); depois() }, falhou = { vm.avisar("A foto não saiu. Tente de novo.") })
    }
    cam.aoDisparar = { if (!perguntar) fotografar() }
    cam.automatico = automatico && !perguntar

    val dono = LocalLifecycleOwner.current
    AoGirarTela(cam::girar)
    LaunchedEffect(permitida) { if (permitida) cam.ligar(dono) else if (!pedida && !tela.galeria) pedir.launch(Manifest.permission.CAMERA) }

    // Com o aparelho dobrado sobre a mesa, a imagem fica na metade de cima e os botões na de baixo
    val mesa = dobra()?.takeIf { !it.emPe }
    Column(Modifier.fillMaxSize().background(Color.Black).navigationBarsPadding()) {
        Column((if (mesa != null) Modifier.height(mesa.ini) else Modifier.weight(1f)).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            BotaoIcone(G.Close, { vm.voltar() }, tint = Color.White, descricao = "Fechar")
            Spacer(Modifier.weight(1f))
            if (permitida) Row(
                Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF26282C)),
            ) {
                listOf(true to "Automático", false to "Manual").forEach { (v, t) ->
                    val sel = v == automatico
                    Box(
                        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (sel) Color.White else Color.Transparent)
                            .clickable(role = Role.Tab) { automatico = v }.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(t, color = if (sel) Color.Black else Color.White, fontSize = 14.sp) }
                }
            }
            Spacer(Modifier.weight(1f))
            if (cam.temFlash) BotaoFlash(cam.flash) { cam.usarFlash(it) } else Spacer(Modifier.size(44.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (!permitida) SemPermissao(pedida, { pedir.launch(Manifest.permission.CAMERA) }, ::abrirGaleria)
            else Box(Modifier.aspectRatio(if (cam.deitada) 4f / 3f else 3f / 4f).clip(RoundedCornerShape(26.dp)).background(Color(0xFF15171A))) {
                val transf = remember { MutableCoordinateTransformer() }
                var foco by remember { mutableStateOf<Offset?>(null) }
                cam.superficie?.let { s ->
                    CameraXViewfinder(s, Modifier.fillMaxSize().pointerInput(cam) {
                        detectTapGestures { p -> foco = p; cam.focar(with(transf) { p.transform() }) }
                    }, coordinateTransformer = transf, contentScale = ContentScale.Crop)
                }
                Contorno(cam.quadro, cam.fase)
                foco?.let { MarcaDeFoco(it) { foco = null } }
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = clarao.value }.background(Color.White))
                val dica = cam.erro ?: when {
                    cam.tirando -> "Segure firme"
                    refazer != null && cam.quadro == null -> "Aponte para a página que vai trocar"
                    else -> dica(cam.fase, automatico, cam.quadro != null, e.paginas.size)
                }
                Text(dica, Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(RoundedCornerShape(20.dp)).background(Vidro)
                    .padding(horizontal = 16.dp, vertical = 9.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
        }
        }
        if (mesa != null) Spacer(Modifier.height(mesa.vao))
        Row((if (mesa != null) Modifier.weight(1f) else Modifier.height(128.dp)).fillMaxWidth().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                BotaoIcone(G.Image, ::abrirGaleria, tint = Color.White, fundo = Color(0xFF26282C), tamanho = 54.dp, descricao = "Escolher da galeria")
            }
            Disparador(if (automatico) cam.avanco else 0f, permitida && !cam.tirando && cam.superficie != null, ::fotografar)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (refazer == null && (e.paginas.isNotEmpty() || e.tratando > 0)) UltimaPagina(vm, e.paginas.lastOrNull()) { vm.ir(Tela.ScanPaginas(e.paginas.lastOrNull()?.id)) }
            }
        }
    }

    if (perguntar) Dialogo(
        onDismissRequest = { e.deAntes = false; vm.ir(Tela.ScanPaginas()) },
        title = { Text("Continuar a digitalização?") },
        text = { Text(if (e.paginas.size == 1) "Há 1 página que ainda não foi salva." else "Há ${e.paginas.size} páginas que ainda não foram salvas.") },
        dismissButton = { TextButton({ e.limpar() }) { Text("Começar outra") } },
        confirmButton = { TextButton({ e.deAntes = false; vm.ir(Tela.ScanPaginas()) }) { Text("Continuar") } },
    )
}

private fun dica(f: Disparo.Fase, automatico: Boolean, vendo: Boolean, paginas: Int) = when {
    f == Disparo.Fase.LONGE -> "Chegue mais perto"
    f == Disparo.Fase.JA_TIRADA && automatico -> if (paginas > 0) "Pronto. Vire a página ou toque no botão" else "Vire a página ou toque no botão"
    f == Disparo.Fase.PROCURANDO -> if (vendo) "Enquadre a folha inteira" else "Procurando a folha"
    automatico -> "Segure firme"
    else -> "Toque no botão para fotografar"
}

/** Conta a rotação da tela agora e a cada mudança. Meia-volta não muda o tamanho da janela, por isso o ouvinte da tela. */
@Composable
private fun AoGirarTela(aoGirar: (Int) -> Unit) {
    val view = LocalView.current
    DisposableEffect(view) {
        val dm = view.context.getSystemService(DisplayManager::class.java)
        var ultima = -1
        // O aviso também vem quando muda o brilho ou a taxa de atualização
        fun ver() { val r = view.display?.rotation ?: return; if (r != ultima) { ultima = r; aoGirar(r) } }
        val o = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) {}
            override fun onDisplayRemoved(id: Int) {}
            override fun onDisplayChanged(id: Int) { if (id == view.display?.displayId) ver() }
        }
        ver(); dm.registerDisplayListener(o, null)
        onDispose { dm.unregisterDisplayListener(o) }
    }
}

/** Trava a tela em pé e deixa os ícones do sistema claros sobre o fundo preto. */
@Composable
private fun TelaEscuraEmPe() {
    val act = LocalActivity.current ?: return
    val view = LocalView.current
    DisposableEffect(Unit) {
        val barras = WindowCompat.getInsetsController(act.window, view)
        val status = barras.isAppearanceLightStatusBars; val nav = barras.isAppearanceLightNavigationBars; val giro = act.requestedOrientation
        barras.isAppearanceLightStatusBars = false; barras.isAppearanceLightNavigationBars = false
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        view.keepScreenOn = true
        onDispose {
            barras.isAppearanceLightStatusBars = status; barras.isAppearanceLightNavigationBars = nav
            act.requestedOrientation = giro; view.keepScreenOn = false
        }
    }
}

@Composable
private fun BotaoFlash(f: Flash, aoMudar: (Flash) -> Unit) {
    val prox = Flash.entries[(f.ordinal + 1) % Flash.entries.size]
    Box {
        BotaoIcone(if (f == Flash.LUZ) G.Lamp else G.Bolt, { aoMudar(prox) },
            tint = when (f) { Flash.DESLIGADO -> Color.White.copy(alpha = 0.55f); Flash.AUTO -> Color.White; Flash.LUZ -> Color(0xFFFFD666) },
            fundo = if (f == Flash.DESLIGADO) Color.Transparent else Color(0xFF26282C), descricao = f.nome)
        if (f == Flash.AUTO) Text("A", Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 5.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        if (f == Flash.DESLIGADO) Canvas(Modifier.size(44.dp)) {
            drawLine(Color.White, Offset(size.width * 0.31f, size.height * 0.31f), Offset(size.width * 0.69f, size.height * 0.69f), 1.6.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Contorno da folha, que desliza de um quadro para o outro em vez de pular. */
@Composable
private fun Contorno(q: Quadro?, fase: Disparo.Fase) {
    var ultimo by remember { mutableStateOf(q ?: Quadro.INTEIRO) }
    if (q != null) ultimo = q
    val mola = spring<Float>(stiffness = 900f)
    val pts = ultimo.cantos.map { c -> animateFloatAsState(c.x, mola, label = "x") to animateFloatAsState(c.y, mola, label = "y") }
    val vis by animateFloatAsState(if (q != null) 1f else 0f, tween(180), label = "contorno")
    val firme = fase == Disparo.Fase.FIRMANDO || fase == Disparo.Fase.DISPARAR || fase == Disparo.Fase.JA_TIRADA
    val cor = if (firme) Verde else Color.White
    Canvas(Modifier.fillMaxSize()) {
        if (vis <= 0f) return@Canvas
        val p = Path().apply {
            pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x.value * size.width, y.value * size.height) else lineTo(x.value * size.width, y.value * size.height) }
            close()
        }
        drawPath(p, cor.copy(alpha = 0.16f * vis))
        drawPath(p, cor.copy(alpha = vis), style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
    }
}

@Composable
private fun MarcaDeFoco(p: Offset, fim: () -> Unit) {
    val a = remember(p) { Animatable(1.4f) }
    LaunchedEffect(p) { a.animateTo(1f, tween(220)); kotlinx.coroutines.delay(700); fim() }
    Canvas(Modifier.fillMaxSize()) { drawCircle(Color.White, 30.dp.toPx() * a.value, p, style = Stroke(1.6.dp.toPx())) }
}

/** Botão de foto. No automático, o anel enche enquanto a folha está parada. */
@Composable
private fun Disparador(avanco: Float, ativo: Boolean, aoTocar: () -> Unit) {
    Box(
        Modifier.size(80.dp).clip(CircleShape).clickable(enabled = ativo, role = Role.Button, onClick = aoTocar).semantics { contentDescription = "Fotografar" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val t = 4.dp.toPx(); val c = if (ativo) Color.White else Color.White.copy(alpha = 0.4f)
            drawCircle(c, size.minDimension / 2 - 10.dp.toPx())
            drawCircle(c.copy(alpha = 0.45f), size.minDimension / 2 - t / 2, style = Stroke(t))
            if (avanco > 0f) drawArc(Verde, -90f, 360f * avanco, false, Offset(t / 2, t / 2), androidx.compose.ui.geometry.Size(size.width - t, size.height - t), style = Stroke(t, cap = StrokeCap.Round))
        }
    }
}

/** Miniatura da última página, com o total: abre as páginas. */
@Composable
private fun UltimaPagina(vm: AppViewModel, p: Pagina?, aoTocar: () -> Unit) {
    val e = vm.scanner
    val n = e.paginas.size
    Box(Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = aoTocar).semantics { contentDescription = "Ver as páginas" }) {
        Box(Modifier.padding(top = 8.dp, end = 8.dp).size(54.dp, 68.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF26282C)).border(1.5.dp, Color.White, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            if (p != null) MiniPagina(vm, p, Modifier.fillMaxSize())
            if (e.tratando > 0) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
        }
        if (n > 0) Box(Modifier.align(Alignment.TopEnd).widthIn(min = 24.dp).height(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text("$n", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Página já tratada, em tamanho pequeno. Mantém a imagem anterior até a nova ficar pronta. */
@Composable
fun MiniPagina(vm: AppViewModel, p: Pagina, modifier: Modifier = Modifier, lado: Int = 360, escala: ContentScale = ContentScale.Crop) {
    val b by produceState<android.graphics.Bitmap?>(null, p) { vm.scanner.desenhar(p, lado)?.let { value = it } }
    b?.let { Image(it.asImageBitmap(), null, modifier, contentScale = escala) }
}

@Composable
private fun SemPermissao(negada: Boolean, pedir: () -> Unit, galeria: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Glyph(G.Camera, Color.White, size = 44.dp)
        Text("Permita o uso da câmera para escanear. As fotos ficam só no aparelho.", color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center)
        if (negada) {
            Button({ runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }; Unit }) { Text("Abrir configurações") }
            TextButton(galeria) { Text("Usar fotos da galeria", color = Color.White) }
        } else Button(pedir) { Text("Permitir") }
    }
}
