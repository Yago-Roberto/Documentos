// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.viewer

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.docs.yrrc.doc.Assinatura
import com.docs.yrrc.ui.common.CoresDoVidro
import com.docs.yrrc.ui.common.vidroJanela
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.Glyph
import com.docs.yrrc.ui.common.LinhaChave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Escolhe a assinatura: desenhada com o dedo, em traços com coordenadas 0..1, ou vinda de uma imagem pronta.
 * Em [aoConfirmar] só um dos dois vem preenchido.
 */
@Composable
fun PadAssinatura(aoConfirmar: (List<List<Offset>>, Bitmap?) -> Unit, aoCancelar: () -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var lida by remember { mutableStateOf<Bitmap?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) escopo.launch {
            erro = null
            runCatching { withContext(Dispatchers.IO) { Assinatura.ler(ctx, u) } }
                .onSuccess { lida = it }.onFailure { erro = "Não foi possível abrir esta imagem." }
        }
    }
    val cs = MaterialTheme.colorScheme
    Dialog(onDismissRequest = aoCancelar) { CoresDoVidro {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().vidroJanela()
                .verticalScroll(rememberScrollState()).padding(20.dp),
        ) {
            Text("Sua assinatura", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            Spacer(Modifier.height(4.dp))
            val img = lida
            if (img == null) Desenhada(erro, { escolher.launch(arrayOf("image/*")) }, { aoConfirmar(it, null) }, aoCancelar)
            else DeImagem(img, { escolher.launch(arrayOf("image/*")) }, { aoConfirmar(emptyList(), it) }, { lida = null })
        }
    } }
}

@Composable
private fun Desenhada(erro: String?, aoImagem: () -> Unit, aoUsar: (List<List<Offset>>) -> Unit, aoCancelar: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tracos = remember { mutableStateListOf<List<Offset>>() }
    var atual by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var tam by remember { mutableStateOf(IntSize(1, 1)) }
    Text("Desenhe com o dedo ou use uma imagem pronta. Ela não fica guardada: vale enquanto o documento está aberto.",
        fontSize = 13.sp, color = cs.onSurfaceVariant)
    Spacer(Modifier.height(14.dp))
    Quadro(Modifier.onSizeChanged { tam = it }.pointerInput(Unit) {
        detectDragGestures(
            onDragStart = { atual = listOf(it) },
            onDrag = { ch, _ -> atual = atual + ch.position; ch.consume() },
            onDragEnd = { if (atual.size > 1) tracos.add(atual); atual = emptyList() },
            onDragCancel = { atual = emptyList() },
        )
    }) {
        Canvas(Modifier.fillMaxSize()) {
            drawLine(Color(0xFFC9CDD4), Offset(24f, size.height * 0.78f), Offset(size.width - 24f, size.height * 0.78f), 2f)
            val st = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            (tracos + listOf(atual)).forEach { t ->
                if (t.size > 1) drawPath(Path().apply { moveTo(t[0].x, t[0].y); t.drop(1).forEach { lineTo(it.x, it.y) } },
                    Color(0xFF1B1D22), style = st)
            }
        }
        if (tracos.isEmpty() && atual.isEmpty()) Text("Assine aqui", color = Color(0xFF6B717B))
    }
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = aoImagem)
            .heightIn(min = 48.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(G.Image, cs.primary, size = 24.dp)
        Text("Importar imagem", Modifier.padding(start = 12.dp), color = cs.primary, fontSize = 16.sp)
    }
    if (erro != null) Text(erro, Modifier.padding(horizontal = 8.dp), color = cs.error, fontSize = 13.sp)
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton({ tracos.clear() }, enabled = tracos.isNotEmpty()) { Text("Limpar") }
        TextButton(aoCancelar) { Text("Cancelar") }
        TextButton({
            val w = tam.width.toFloat().coerceAtLeast(1f); val h = tam.height.toFloat().coerceAtLeast(1f)
            aoUsar(tracos.map { t -> t.map { Offset(it.x / w, it.y / h) } })
        }, enabled = tracos.isNotEmpty()) { Text("Usar") }
    }
}

@Composable
private fun DeImagem(img: Bitmap, aoTrocar: () -> Unit, aoUsar: (Bitmap) -> Unit, aoVoltar: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var recortada by remember(img) { mutableStateOf<Boolean?>(null) }
    var tirar by remember(img) { mutableStateOf(true) }
    var pronta by remember(img) { mutableStateOf<Bitmap?>(null) }
    var vazia by remember(img) { mutableStateOf(false) }
    LaunchedEffect(img, tirar) {
        withContext(Dispatchers.Default) {
            // Imagem que já vem sem fundo fica como está
            val r = recortada ?: Assinatura.transparente(img).also { recortada = it }
            val p = Assinatura.preparar(img, tirar && !r)
            pronta = p; vazia = p == null
        }
    }
    Text(if (recortada == true) "Confira como ela vai ficar." else "Confira como ela vai ficar sobre o documento.", fontSize = 13.sp, color = cs.onSurfaceVariant)
    Spacer(Modifier.height(14.dp))
    Quadro(Modifier) {
        val p = pronta
        if (p != null) Image(remember(p) { p.asImageBitmap() }, "Assinatura importada", Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
        else if (vazia) Text("Não encontrei a assinatura nesta imagem", color = Color(0xFF6B717B), fontSize = 14.sp)
    }
    if (recortada == false) LinhaChave("Tirar o fundo", "Deixa só a tinta, sem o papel", tirar) { tirar = it }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(aoTrocar) { Text("Outra") }
        TextButton(aoVoltar) { Text("Voltar") }
        TextButton({ pronta?.let(aoUsar) }, enabled = pronta != null) { Text("Usar") }
    }
}

/** Folha branca com a proporção da assinatura. */
@Composable
private fun Quadro(modifier: Modifier, conteudo: @Composable BoxScope.() -> Unit) = Box(
    Modifier.fillMaxWidth().aspectRatio(1f / EstadoLeitor.PROPORCAO_ASSINATURA).clip(RoundedCornerShape(16.dp)).background(Color.White).then(modifier),
    contentAlignment = Alignment.Center, content = conteudo,
)
