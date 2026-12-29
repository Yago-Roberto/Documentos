// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object Miniaturas {
    fun arquivo(ctx: Context, uri: Uri) = File(File(ctx.cacheDir, "miniaturas").apply { mkdirs() }, Arquivos.chave(uri) + ".png")

    fun apagar(ctx: Context, uri: Uri) { if (arquivo(ctx, uri).delete()) Widgets.fixadosMudaram(ctx) }

    fun guardar(ctx: Context, uri: Uri, bmp: Bitmap) {
        runCatching { arquivo(ctx, uri).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) } }
        Widgets.fixadosMudaram(ctx)
    }
}

/** Cores tonais de cada tipo, tiradas da paleta dinâmica. */
@Composable
fun coresDoTipo(t: Tipo): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (t) {
        Tipo.PDF, Tipo.LIVRO -> cs.tertiaryContainer to cs.onTertiaryContainer
        Tipo.OFFICE, Tipo.DESENHO, Tipo.XPS -> cs.primaryContainer to cs.onPrimaryContainer
        Tipo.IMAGEM, Tipo.TEXTO, Tipo.QUADRINHO -> cs.secondaryContainer to cs.onSecondaryContainer
        Tipo.OUTRO -> cs.surfaceContainerHigh to cs.onSurfaceVariant
    }
}

/** Miniatura da primeira página (se já foi aberta) ou a etiqueta do tipo. */
@Composable
fun Miniatura(uri: String, nome: String) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            val f = Miniaturas.arquivo(ctx, Uri.parse(uri))
            if (f.exists()) runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() else null
        }
    }
    val forma = RoundedCornerShape(12.dp)
    val b = bmp
    if (b != null) {
        Image(
            b.asImageBitmap(), null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
            modifier = Modifier.size(40.dp, 50.dp).clip(forma).background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, forma),
        )
    } else {
        val tipo = Tipo.de(nome)
        val (fundo, frente) = coresDoTipo(tipo)
        Box(Modifier.size(40.dp, 50.dp).clip(forma).background(fundo), contentAlignment = Alignment.Center) {
            Text(
                Tipo.extensao(nome).uppercase().take(4).ifEmpty { tipo.etiqueta },
                color = frente, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}
