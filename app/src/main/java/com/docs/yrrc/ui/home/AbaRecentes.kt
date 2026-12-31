// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.home

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.docs.yrrc.ui.common.Pontilhado
import com.docs.yrrc.ui.common.Acao
import com.docs.yrrc.ui.common.BarraAcoes
import com.docs.yrrc.ui.common.abrirEmJanela
import com.docs.yrrc.ui.common.cabeOutraJanela
import com.docs.yrrc.ui.common.Marca
import com.docs.yrrc.ui.common.MarcarTudo
import com.docs.yrrc.ui.common.abrirComOutro
import com.docs.yrrc.ui.common.compartilharUris
import com.docs.yrrc.data.quandoFoi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.docs.yrrc.ui.common.BarraTopo
import com.docs.yrrc.ui.common.SombraDoPe
import com.docs.yrrc.ui.common.fonteVidro
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import com.docs.yrrc.ui.common.Menu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Recente
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.Glyph
import com.docs.yrrc.ui.common.Linha
import com.docs.yrrc.ui.common.Miniatura
import com.docs.yrrc.ui.common.Pilula
import com.docs.yrrc.ui.common.CabecalhoTitulo
import com.docs.yrrc.ui.common.margemLateral
import com.docs.yrrc.ui.common.EspacoRolagem
import java.util.Calendar
import com.docs.yrrc.ui.common.duasColunas

private fun grupoDe(t: Long): String {
    val hoje = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val dia = 86_400_000L
    return when {
        t >= hoje -> "Hoje"
        t >= hoje - dia -> "Ontem"
        t >= hoje - 6 * dia -> "Esta semana"
        t >= hoje - 30 * dia -> "Este mês"
        else -> "Mais antigos"
    }
}

/** Extensão que serve de filtro, ou nada quando o nome não traz uma que o app conheça. */
private fun tipoFiltro(r: Recente): String? = Formatos.sigla(r.nome).takeIf { Tipo.de(r.nome) != Tipo.OUTRO }

@Composable
fun AbaRecentes(vm: AppViewModel, aoBuscar: () -> Unit, aoAbrirArquivo: () -> Unit) {
    val ctx = LocalContext.current
    val recentes by vm.lista.collectAsState()
    val fixados by vm.fixados.collectAsState()
    // Os fixados saem dos grupos por data para não aparecerem duas vezes
    val lista = remember(recentes, fixados) { fixados + recentes.filter { r -> fixados.none { it.uri == r.uri } } }
    var escolhido by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val converter = rememberSeletorConversor(vm)
    val noturno by vm.noturno.collectAsState()
    val recolhidos = remember { mutableStateListOf<String>() }
    val cs = MaterialTheme.colorScheme
    val haptico = LocalHapticFeedback.current

    // Só os tipos que estão na lista, do mais para o menos frequente. Com um tipo só, não há o que filtrar
    val tipos = remember(lista) {
        lista.mapNotNull(::tipoFiltro).groupingBy { it }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key })).map { it.key }
    }
    val filtro = escolhido.takeIf { it in tipos && tipos.size > 1 }
    val filtrada = lista.filter { r -> filtro == null || tipoFiltro(r) == filtro }
    val presos = fixados.mapTo(HashSet()) { it.uri }
    val grupos = filtrada.groupBy { if (it.uri in presos) "Fixados" else grupoDe(it.aberto) }

    // Modo de seleção: segurar um item marca e mostra a barra de ações embaixo
    val selecao = remember { mutableStateListOf<String>() }
    val selecionando = selecao.isNotEmpty()
    DisposableEffect(selecionando) { vm.selecionando.value = selecionando; onDispose { vm.selecionando.value = false } }
    BackHandler(enabled = selecionando) { selecao.clear() }
    val escolhidos = lista.filter { it.uri in selecao }
    val outra = cabeOutraJanela()

    val estado = rememberLazyListState()
    val lateral = margemLateral()
    val colunas = if (duasColunas()) 2 else 1
    val linhaDe: @Composable (Recente) -> Unit = { r ->
        val quando = quandoFoi(r.aberto)
        val tam = Arquivos.tamanhoLegivel(r.tamanho)
        val marcada = r.uri in selecao
        Linha(
            r.nome, if (tam.isEmpty()) quando else "$quando  ·  $tam",
            aoTocar = {
                if (selecionando) { if (marcada) selecao.remove(r.uri) else selecao.add(r.uri) }
                else vm.abrir(Uri.parse(r.uri))
            },
            aoSegurar = { haptico.performHapticFeedback(HapticFeedbackType.LongPress); if (!marcada) selecao.add(r.uri) },
            inicio = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selecionando) { Marca(marcada); Spacer(Modifier.width(14.dp)) }
                    Miniatura(r.uri, r.nome)
                }
            },
        )
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().fonteVidro(), state = estado, contentPadding = PaddingValues(start = lateral, end = lateral, bottom = 140.dp)) {
            item { CabecalhoTitulo(estado) }
            if (tipos.size > 1) item {
                LazyRow(
                    Modifier.padding(top = 4.dp, bottom = 6.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { Pilula("Tudo", filtro == null) { escolhido = null } }
                    items(tipos) { t -> Pilula(".$t", filtro == t) { escolhido = if (filtro == t) null else t } }
                }
            }
            if (lista.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Os arquivos que você abrir aparecem aqui.", color = cs.onSurfaceVariant, fontSize = 16.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        FilledTonalButton(aoAbrirArquivo, Modifier.height(48.dp)) { Text("Abrir arquivo", fontSize = 16.sp) }
                    }
                }
            }
            grupos.forEach { (grupo, itens) ->
                val fechado = grupo in recolhidos
                item(key = "g_$grupo") {
                    Row(
                        Modifier.fillMaxWidth().clickable { if (fechado) recolhidos.remove(grupo) else recolhidos.add(grupo) }
                            .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(grupo, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = cs.onBackground)
                        Text("  ·  ${itens.size} ${if (itens.size == 1) "item" else "itens"}", fontSize = 14.sp, color = cs.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Glyph(if (fechado) G.ChevronDown else G.ChevronUp, cs.onSurfaceVariant, size = 20.dp)
                    }
                }
                if (!fechado) items(itens.chunked(colunas), key = { "r_" + it[0].uri }) { par ->
                    Row {
                        par.forEach { r -> Box(Modifier.weight(1f)) { linhaDe(r) } }
                        if (par.size < colunas) Spacer(Modifier.weight(1f))
                    }
                }
            }
            item { EspacoRolagem(estado) }
        }

        if (selecionando) {
            BarraTopo(
                "${selecao.size} ${if (selecao.size == 1) "selecionado" else "selecionados"}", null, estado,
                inicio = {
                    MarcarTudo(filtrada.isNotEmpty() && selecao.size == filtrada.size) {
                        if (selecao.size == filtrada.size) selecao.clear() else { selecao.clear(); selecao.addAll(filtrada.map { it.uri }) }
                    }
                },
            )
        } else {
            BarraTopo(
                "Recentes", if (lista.isEmpty()) "Abra um arquivo para começar" else if (lista.size == 1) "1 arquivo recente" else "${lista.size} arquivos recentes", estado,
                aoBuscar = aoBuscar,
                acoes = {
                    BotaoIcone(G.Camera, { vm.escanear() }, descricao = "Escanear")
                    BotaoIcone(G.Plus, aoAbrirArquivo)
                    Box {
                        BotaoIcone(G.More, { menu = true })
                        Menu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Selecionar") }, { menu = false; lista.firstOrNull()?.let { selecao.add(it.uri) } })
                            DropdownMenuItem({ Text("Converter arquivos") }, { menu = false; converter() })
                            Pontilhado()
                            DropdownMenuItem({ Text(if (noturno) "Páginas claras" else "Páginas no modo noturno") },
                                { menu = false; vm.alternarNoturno() })
                            DropdownMenuItem({ Text("Sobre o Documentos") }, { menu = false; vm.ir(Tela.Sobre) })
                        }
                    }
                },
            )
        }

        // Antes da barra de seleção, para ficar atrás dela
        SombraDoPe(Modifier.align(Alignment.BottomCenter))
        AnimatedVisibility(
            selecionando, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            BarraAcoes(
                listOf(
                    Acao(G.Share, "Compartilhar") {
                        compartilharUris(ctx, escolhidos.map { Uri.parse(it.uri) })
                    },
                    Acao(G.Convert, "Converter", Formatos.alvosComuns(escolhidos.map { it.nome }).isNotEmpty()) {
                        val l = escolhidos.map { Uri.parse(it.uri) }
                        selecao.clear(); vm.converter(l)
                    },
                    escolhidos.all { it.uri in presos }.let { todos ->
                        Acao(if (todos) G.Soltar else G.Prender, if (todos) "Desafixar" else "Fixar") {
                            val l = escolhidos.map { it.uri }
                            selecao.clear()
                            if (todos) vm.desafixar(l) else vm.fixar(l.map(Uri::parse))
                        }
                    },
                    // Tirar da lista não pede confirmação: o arquivo volta quando for aberto de novo
                    Acao(G.Remove, "Tirar da lista") {
                        val n = escolhidos.size
                        vm.tirarDaLista(escolhidos.map { it.uri })
                        selecao.clear()
                        vm.avisar(if (n == 1) "Tirado dos recentes" else "$n arquivos tirados dos recentes")
                    },
                ),
                Modifier.navigationBarsPadding().padding(bottom = 14.dp),
                mais = { fechar ->
                    if (escolhidos.size == 1) {
                        DropdownMenuItem({ Text("Abrir") }, { fechar(); val u = escolhidos[0].uri; selecao.clear(); vm.abrir(Uri.parse(u)) })
                        if (outra) DropdownMenuItem({ Text("Abrir em outra janela") }, { fechar(); val u = escolhidos[0].uri; selecao.clear(); abrirEmJanela(ctx, Uri.parse(u)) })
                        DropdownMenuItem({ Text("Abrir com outro app") }, {
                            fechar(); abrirComOutro(ctx, Uri.parse(escolhidos[0].uri), null)
                        })
                        Pontilhado()
                    }
                    DropdownMenuItem({ Text("Renomear") }, {
                        fechar(); vm.renomear.escolher(escolhidos.map { Uri.parse(it.uri) }); selecao.clear(); vm.ir(Tela.Ferr(Ferramenta.RENOMEAR))
                    })
                    DropdownMenuItem({ Text("Limpar seleção") }, { fechar(); selecao.clear() })
                },
            )
        }
    }
}
