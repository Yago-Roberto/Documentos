// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.margemLateral
import java.io.File
import com.docs.yrrc.ui.common.botaoLargo

/** Pasta temporária própria de cada operação. */
fun pastaTemp(ctx: Context): File =
    File(ctx.cacheDir, "ferramentas/${System.nanoTime()}").apply { mkdirs() }

fun gravarEm(ctx: Context, origem: File, destino: Uri) {
    ctx.contentResolver.openOutputStream(destino, "wt")!!.use { out -> origem.inputStream().use { it.copyTo(out) } }
}

/** Cria um arquivo dentro de uma pasta escolhida no seletor do sistema e grava nele. */
fun gravarNaPasta(ctx: Context, arvore: Uri, origem: File, mime: String): Uri? {
    val pai = DocumentsContract.buildDocumentUriUsingTree(arvore, DocumentsContract.getTreeDocumentId(arvore))
    val novo = DocumentsContract.createDocument(ctx.contentResolver, pai, mime, origem.name) ?: return null
    gravarEm(ctx, origem, novo)
    return novo
}

/** Lê uma imagem qualquer que o Android decodifica (inclusive HEIC e AVIF) e grava como JPEG. */
fun imagemParaJpeg(ctx: Context, uri: Uri, destino: File, ladoMax: Int = 3000) {
    val src = ImageDecoder.createSource(ctx.contentResolver, uri)
    val bmp = ImageDecoder.decodeBitmap(src) { dec, info, _ ->
        val w = info.size.width; val h = info.size.height
        val maior = maxOf(w, h)
        if (maior > ladoMax) {
            val k = ladoMax.toFloat() / maior
            dec.setTargetSize((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1))
        }
        dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    val saida = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(saida).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
    destino.outputStream().use { saida.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    bmp.recycle(); saida.recycle()
}

/** Esqueleto das telas de ferramenta: barra de cima, conteúdo e botão principal embaixo. */
@Composable
fun Esqueleto(
    titulo: String, descricao: String?, aoVoltar: () -> Unit,
    botao: String?, botaoAtivo: Boolean, aoBotao: () -> Unit,
    ocupado: String? = null, rolar: Boolean = true,
    /** Troca o botão principal por outro conteúdo no pé da tela. */
    pe: (@Composable () -> Unit)? = null,
    /** Espaço vazio entre o conteúdo e o botão. */
    folga: Boolean = true,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = margemLateral())) {
            // Segunda profundidade: barra recolhida com Voltar e o título (Regular 19sp)
            Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BotaoIcone(G.Back, aoVoltar, descricao = "Voltar")
                Spacer(Modifier.width(4.dp))
                Text(titulo, fontSize = 19.sp, color = cs.onBackground, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            // Progresso sem cobrir a tela
            if (ocupado != null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            Column(
                Modifier.weight(1f).fillMaxWidth().then(if (rolar) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            ) {
                Spacer(Modifier.height(4.dp))
                if (descricao != null) {
                    Text(descricao, Modifier.padding(horizontal = 24.dp), fontSize = 16.sp, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(18.dp))
                }
                conteudo()
                if (folga) Spacer(Modifier.height(24.dp))
            }
            if (pe != null) pe() else if (botao != null) {
                Button(
                    aoBotao, enabled = botaoAtivo && ocupado == null,
                    modifier = Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp).botaoLargo().height(54.dp),
                ) {
                    if (ocupado != null) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = androidx.compose.material3.LocalContentColor.current)
                        Spacer(Modifier.width(10.dp))
                        Text(ocupado, fontSize = 16.sp)
                    } else Text(botao, fontSize = 16.sp)
                }
            }
        }
    }
}
