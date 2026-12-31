// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.busca

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import com.docs.yrrc.data.quandoFoi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.docs.yrrc.ui.common.Menu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Recente
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.Glyph
import com.docs.yrrc.ui.common.Linha
import com.docs.yrrc.ui.common.LocalVidro
import com.docs.yrrc.ui.common.Miniatura
import com.docs.yrrc.ui.common.fonteVidro
import com.docs.yrrc.ui.common.vidro
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.runtime.CompositionLocalProvider

private val tiposFiltro = listOf(
    Tipo.PDF to "PDF", Tipo.OFFICE to "Office", Tipo.IMAGEM to "Imagens",
    Tipo.DESENHO to "Desenhos", Tipo.LIVRO to "Livros", Tipo.TEXTO to "Texto",
)

private enum class Periodo(val rotulo: String, val dias: Int) { HOJE("Hoje", 1), SEMANA("Últimos 7 dias", 7), MES("Últimos 30 dias", 30) }

private fun tipoDe(nome: String, mime: String? = null): Tipo = when (val t = Tipo.de(nome, mime)) {
    Tipo.XPS, Tipo.QUADRINHO -> Tipo.LIVRO
    else -> t
}

private fun desde(p: Periodo?): Long {
    p ?: return 0L
    val dia = 86_400_000L
    val hoje = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    return hoje - (p.dias - 1) * dia
}

/** Página de pesquisa, como a da One UI: filtros num bloco no alto, resultados no meio e o campo embaixo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Pesquisa(vm: AppViewModel) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val lista by vm.lista.collectAsState()
    val buscas by vm.buscas.collectAsState()
    var texto by rememberSaveable { mutableStateOf("") }
    val tipos = remember { mutableStateListOf<Tipo>() }
    var periodo by rememberSaveable { mutableStateOf<Periodo?>(null) }
    var filtrosAbertos by rememberSaveable { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }

    val q = texto.trim()
    // Ao começar a digitar, os filtros recolhem para os resultados aparecerem acima do teclado
    val digitando = q.isNotEmpty()
    LaunchedEffect(digitando) { if (digitando) filtrosAbertos = false }
    val ativo = q.isNotEmpty() || tipos.isNotEmpty() || periodo != null
    val corte = desde(periodo)

    val achadosRecentes = if (!ativo) emptyList() else lista.filter { r ->
        (q.isEmpty() || r.nome.contains(q, ignoreCase = true)) &&
            (tipos.isEmpty() || tipoDe(r.nome) in tipos) && r.aberto >= corte
    }
    val falar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { texto = it }
        }
    }
    fun registrar() { if (q.isNotEmpty()) vm.registrarBusca(q) }

    val haze = rememberHazeState()
    CompositionLocalProvider(LocalVidro provides haze) {
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Column(Modifier.fillMaxSize().fonteVidro()) {
            // Segunda profundidade: barra recolhida com Voltar e título
            Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BotaoIcone(G.Back, { vm.voltar() }, descricao = "Voltar")
                Spacer(Modifier.width(4.dp))
                Text("Pesquisar", fontSize = 19.sp, color = cs.onBackground)
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 110.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { filtrosAbertos = !filtrosAbertos }
                            .padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Filtros", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = cs.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Glyph(if (filtrosAbertos) G.ChevronUp else G.ChevronDown, cs.onSurfaceVariant, size = 20.dp)
                    }
                }
                if (filtrosAbertos) item {
                    Cartao {
                        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 18.dp)) {
                            Rotulo("Tipo de arquivo")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                tiposFiltro.forEach { (t, n) -> Chip(n, t in tipos) { if (t in tipos) tipos.remove(t) else tipos.add(t) } }
                            }
                            Spacer(Modifier.height(18.dp))
                            Rotulo("Data")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Periodo.entries.forEach { p -> Chip(p.rotulo, periodo == p) { periodo = if (periodo == p) null else p } }
                            }
                        }
                    }
                }

                if (!ativo) {
                    if (buscas.isEmpty()) item {
                        Text("Nenhuma pesquisa recente", Modifier.fillMaxWidth().padding(top = 96.dp, start = 24.dp, end = 24.dp),
                            fontSize = 18.sp, color = cs.onBackground, textAlign = TextAlign.Center)
                    } else {
                        item { Subtitulo("Pesquisas recentes") }
                        items(buscas, key = { "b_$it" }) { b ->
                            Row(
                                Modifier.fillMaxWidth().clickable { texto = b }.padding(start = 24.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Glyph(G.Clock, cs.onSurfaceVariant, size = 22.dp)
                                Spacer(Modifier.width(16.dp))
                                Text(b, Modifier.weight(1f), fontSize = 18.sp, color = cs.onBackground, maxLines = 1)
                                BotaoIcone(G.Close, { vm.apagarBusca(b) }, tint = cs.onSurfaceVariant, descricao = "Excluir $b")
                            }
                        }
                    }
                } else {
                    if (achadosRecentes.isEmpty()) item {
                        Text("Nada encontrado", Modifier.fillMaxWidth().padding(top = 96.dp, start = 24.dp, end = 24.dp),
                            fontSize = 18.sp, color = cs.onBackground, textAlign = TextAlign.Center)
                    }
                    if (achadosRecentes.isNotEmpty()) {
                        item { Subtitulo("Recentes  ·  ${achadosRecentes.size}") }
                        items(achadosRecentes, key = { "r_" + it.uri }) { r -> LinhaRecente(r) { registrar(); vm.abrir(Uri.parse(r.uri)) } }
                    }
                }
            }
        }

        // Campo de pesquisa embaixo, ao alcance do polegar, acima do teclado
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                .shadow(8.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.2f))
                .vidro(RoundedCornerShape(32.dp), tom = cs.surfaceContainerLowest, opacidade = 0.88f)
                .height(64.dp).padding(start = 24.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (texto.isEmpty()) Text(
                    "O que você está procurando?", maxLines = 1,
                    style = TextStyle(fontSize = 18.sp, brush = Brush.linearGradient(listOf(cs.primary, cs.tertiary))),
                )
                BasicTextField(
                    texto, { texto = it }, singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = cs.onBackground, fontSize = 18.sp),
                    cursorBrush = SolidColor(cs.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { registrar(); teclado?.hide() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(foco),
                )
            }
            if (texto.isNotEmpty()) BotaoIcone(G.Close, { texto = "" }, descricao = "Limpar")
            else BotaoIcone(G.Mic, {
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "O que você está procurando?")
                runCatching { falar.launch(i) }.onFailure { vm.avisar("Este aparelho não tem reconhecimento de voz") }
            }, descricao = "Pesquisar por voz")
            Box {
                BotaoIcone(G.More, { menu = true })
                Menu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Limpar pesquisas recentes") }, { menu = false; vm.limparBuscas() }, enabled = buscas.isNotEmpty())
                    DropdownMenuItem({ Text("Limpar filtros") }, { menu = false; tipos.clear(); periodo = null })
                }
            }
        }
    }
    }
}

@Composable
private fun Rotulo(t: String) {
    Text(t, Modifier.padding(start = 12.dp, bottom = 10.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Subtitulo(t: String) {
    Text(t, Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 6.dp), fontSize = 14.sp,
        fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Filtro em pílula com contorno; marcado ganha o tom de destaque da paleta. */
@Composable
private fun Chip(t: String, marcado: Boolean, aoTocar: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(22.dp)
    Box(
        Modifier.height(42.dp).clip(forma)
            .background(if (marcado) cs.secondaryContainer else Color.Transparent)
            .border(1.dp, if (marcado) cs.secondaryContainer else cs.outlineVariant, forma)
            .clickable(onClick = aoTocar).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (marcado) { Glyph(G.Check, cs.onSecondaryContainer, size = 16.dp); Spacer(Modifier.width(6.dp)) }
            Text(t, fontSize = 16.sp, color = if (marcado) cs.onSecondaryContainer else cs.onBackground, maxLines = 1)
        }
    }
}

@Composable
private fun LinhaRecente(r: Recente, aoTocar: () -> Unit) {
    val quando = quandoFoi(r.aberto)
    val tam = Arquivos.tamanhoLegivel(r.tamanho)
    Linha(r.nome, if (tam.isEmpty()) quando else "$quando  ·  $tam", aoTocar = aoTocar, inicio = { Miniatura(r.uri, r.nome) })
}
