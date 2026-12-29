// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.text

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.compartilharUris
import com.docs.yrrc.conv.Dados
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.conv.decodificarTexto
import com.docs.yrrc.ui.common.G
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LIMITE = 8 * 1024 * 1024

@Composable
fun LeitorTexto(vm: AppViewModel, tela: Tela.Texto) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val ext = Tipo.extensao(tela.nome)
    val conteudo by produceState<Result<String>?>(null, tela.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = ctx.contentResolver.openInputStream(tela.uri)!!.use { it.readNBytes(LIMITE) }
                decodificarTexto(bytes).replace("\r\n", "\n")
            }
        }
    }
    Column(Modifier.fillMaxSize().background(cs.background)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BotaoIcone(G.Back, { vm.voltar() })
            Text(tela.nome, Modifier.weight(1f).padding(start = 4.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground)
            if (Formatos.alvos(tela.nome).isNotEmpty()) BotaoIcone(G.Convert, { vm.converter(listOf(tela.uri)) })
            BotaoIcone(G.Share, { compartilharUris(ctx, listOf(tela.uri), "text/plain") })
        }
        val r = conteudo
        when {
            r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            r.isFailure -> Text("Não foi possível ler este arquivo.", Modifier.padding(28.dp), color = cs.onBackground)
            ext == "csv" || ext == "tsv" -> Tabela(r.getOrThrow(), if (ext == "tsv") '\t' else Dados.separador(r.getOrThrow()))
            else -> {
                val linhas = r.getOrThrow().split('\n')
                val codigo = ext !in setOf("txt", "md", "markdown", "log", "")
                SelectionContainer {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp)) {
                        itemsIndexed(linhas) { _, l ->
                            val titulo = !codigo && l.startsWith("#")
                            Text(
                                if (titulo) l.trimStart('#', ' ') else l,
                                fontFamily = if (codigo) FontFamily.Monospace else null,
                                fontSize = if (titulo) 20.sp else if (codigo) 13.sp else 16.sp,
                                fontWeight = if (titulo) FontWeight.SemiBold else FontWeight.Normal,
                                lineHeight = if (codigo) 19.sp else 24.sp,
                                color = cs.onBackground,
                                modifier = Modifier.padding(top = if (titulo) 10.dp else 0.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tabela(texto: String, sep: Char) {
    val cs = MaterialTheme.colorScheme
    val linhas = remember(texto, sep) { Dados.lerCsv(texto, sep) }
    val cols = linhas.maxOfOrNull { it.size } ?: 0
    val h = rememberScrollState()
    LazyColumn(Modifier.fillMaxSize().horizontalScroll(h).navigationBarsPadding()) {
        itemsIndexed(linhas) { i, l ->
            Row(Modifier.background(if (i == 0) cs.surfaceContainerHigh else if (i % 2 == 0) cs.surfaceContainer else cs.background)) {
                for (c in 0 until cols) {
                    Text(
                        l.getOrElse(c) { "" }, Modifier.width(140.dp).padding(horizontal = 10.dp, vertical = 8.dp),
                        fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = cs.onBackground,
                        fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
