// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.renomear

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.data.Letras
import com.docs.yrrc.data.Renomear
import com.docs.yrrc.data.Separar
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.Bolinha
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.Divisoria
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.Linha
import com.docs.yrrc.ui.common.LinhaCampo
import com.docs.yrrc.ui.common.LinhaChave
import com.docs.yrrc.ui.common.LinhaEscolha
import com.docs.yrrc.ui.common.Marca
import com.docs.yrrc.ui.common.Pilula
import com.docs.yrrc.ui.common.RotuloSecao
import com.docs.yrrc.ui.common.botaoLargo
import com.docs.yrrc.ui.common.duasColunas
import com.docs.yrrc.ui.tools.Esqueleto
import kotlinx.coroutines.launch

/** Troca o nome de muitos arquivos de uma vez. As regras ficam em cima, ou à esquerda em tela larga, e a prévia muda junto. */
@Composable
fun TelaRenomear(vm: AppViewModel) {
    val e = vm.renomear
    // Girar ou dobrar o aparelho também desmonta a tela, mas aí ela continua aberta
    DisposableEffect(e) { onDispose { if ((vm.atual as? Tela.Ferr)?.f != Ferramenta.RENOMEAR) e.limpar() } }
    val arquivos = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) e.escolher(l) }
    val pasta = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> if (u != null) e.escolherPasta(u) }
    val n = e.quantos
    val largo = duasColunas()
    val lista = rememberLazyListState()
    val escopo = rememberCoroutineScope()
    // No celular a prévia fica embaixo das regras: o botão leva até ela, e só renomeia com ela à vista
    val vePrevia by remember(largo) { derivedStateOf { largo || lista.layoutInfo.visibleItemsInfo.any { it.index > PREVIA } } }
    fun irParaPrevia() { escopo.launch { lista.animateScrollToItem(PREVIA) } }

    @Composable fun Escolher() {
        if (e.itens.isEmpty()) Row(Modifier.padding(horizontal = 24.dp).botaoLargo(), Arrangement.spacedBy(10.dp)) {
            FilledTonalButton({ arquivos.launch(arrayOf("*/*")) }, Modifier.weight(1f).height(52.dp)) { Text("Arquivos", maxLines = 1) }
            FilledTonalButton({ pasta.launch(null) }, Modifier.weight(1f).height(52.dp)) { Text("Pasta inteira", maxLines = 1) }
        } else Cartao {
            val cs = MaterialTheme.colorScheme
            val total = if (e.itens.size == 1) "1 arquivo" else "${e.itens.size} arquivos"
            val daPasta = e.pasta != null
            Linha(if (daPasta) e.nomePasta.ifEmpty { "Pasta" } else total, if (daPasta) total else null, margem = 12.dp,
                aoTocar = { if (daPasta) pasta.launch(null) else arquivos.launch(arrayOf("*/*")) },
                inicio = { Bolinha(cs.primaryContainer, cs.onPrimaryContainer, 40.dp, if (daPasta) G.Pasta else G.Pages) },
                fim = { Text(if (daPasta) "Trocar" else "Adicionar", color = cs.primary, fontSize = 14.sp) })
        }
    }

    Esqueleto(
        Ferramenta.RENOMEAR.titulo, if (e.itens.isEmpty()) Ferramenta.RENOMEAR.descricao else null, { vm.voltar() },
        when { n == 0 -> "Renomear"; !vePrevia -> "Ver a prévia"; n == 1 -> "Renomear 1 arquivo"; else -> "Renomear $n arquivos" }, n > 0 && e.erro == null, {
            if (!vePrevia) irParaPrevia() else e.executar { feitos, falhas, desfazer ->
                val t = if (feitos == 1) "1 arquivo renomeado" else "$feitos arquivos renomeados"
                vm.avisar(if (falhas == 0) t else "$t. $falhas não ${if (falhas == 1) "pôde" else "puderam"} mudar.", if (feitos > 0) "Desfazer" else null, desfazer)
                if ((vm.atual as? Tela.Ferr)?.f == Ferramenta.RENOMEAR) vm.voltar()
            }
        }, e.ocupado, rolar = false, folga = largo || e.itens.isEmpty(),
    ) {
        when {
            e.itens.isEmpty() -> { Escolher(); if (e.pasta != null) Text("Esta pasta não tem arquivos.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp) }
            largo -> Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { Escolher(); RegrasEditor(e); Spacer(Modifier.height(24.dp)) }
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 24.dp)) { previa(e) }
            }
            else -> {
                val fundo = MaterialTheme.colorScheme.background
                Box(Modifier.weight(1f)) {
                    LazyColumn(Modifier.fillMaxSize(), lista, contentPadding = PaddingValues(bottom = 24.dp)) {
                        item { Escolher() }
                        item { RegrasEditor(e) }
                        previa(e)
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).background(Brush.verticalGradient(listOf(fundo.copy(alpha = 0f), fundo))))
                }
                // Se nenhum muda, mostra por que não
                val i = e.ordem.firstOrNull(e::muda) ?: e.ordem.firstOrNull { e.propostas.getOrNull(it)?.problema != null }
                if (i != null && !vePrevia) Exemplo(e, i, ::irParaPrevia)
            }
        }
    }
}

/** Posição do título da prévia na lista: antes dele vêm os botões de escolher e as regras. */
private const val PREVIA = 2

/** O que acontece com um arquivo, sempre à vista enquanto a pessoa mexe nas regras. */
@Composable
private fun Exemplo(e: EstadoRenomear, i: Int, aoTocar: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Ver a prévia", onClick = aoTocar).padding(horizontal = 24.dp).padding(top = 10.dp)) {
        Text(e.nomeNovo(i), fontSize = 16.sp, color = cs.onBackground, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        val erro = if (e.muda(i)) null else e.propostas.getOrNull(i)?.problema
        Text(erro ?: "antes: ${e.itens[i].nome}", fontSize = 13.sp, color = if (erro != null) cs.error else cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
}

private enum class Campo { TROCAR, ANTES, NOVO, DEPOIS }

@Composable
private fun RegrasEditor(e: EstadoRenomear) {
    val r = e.regras
    val cs = MaterialTheme.colorScheme
    var campo by remember { mutableStateOf(Campo.ANTES) }
    fun foco(c: Campo) = Modifier.onFocusChanged { if (it.hasFocus) campo = c }
    fun incluir(t: String) = e.mudar(when (campo) {
        Campo.TROCAR -> r.copy(trocar = r.trocar + t); Campo.ANTES -> r.copy(antes = r.antes + t)
        Campo.NOVO -> r.copy(novo = r.novo + t); Campo.DEPOIS -> r.copy(depois = r.depois + t)
    })

    val dados = remember(cs.primary) { corDosCampos(cs.primary) }

    Column {
        RotuloSecao("Nome")
        Cartao {
            Column(Modifier.padding(top = 6.dp)) {
                LinhaCampo("Prefixo", r.antes, { e.mudar(r.copy(antes = it)) }, foco(Campo.ANTES), "Antes do nome", transformacao = dados)
                Divisoria(12.dp)
                LinhaCampo("Nome", r.novo, { e.mudar(r.copy(novo = it)) }, foco(Campo.NOVO), "Manter o atual", transformacao = dados)
                Divisoria(12.dp)
                LinhaCampo("Sufixo", r.depois, { e.mudar(r.copy(depois = it)) }, foco(Campo.DEPOIS), "Depois do nome", transformacao = dados)
                Divisoria(12.dp)
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Renomear.CAMPOS) { (campo, nome) -> Pilula("+ $nome", false) { incluir(campo) } }
                }
            }
        }
        if (r.numera) {
            RotuloSecao("Numeração")
            Cartao {
                Column(Modifier.padding(vertical = 6.dp)) {
                    var inicio by remember { mutableStateOf("${r.inicio}") }
                    LinhaCampo("Começar em", inicio, { v -> inicio = v.filter { it in '0'..'9' }.take(6); e.mudar(r.copy(inicio = inicio.toIntOrNull() ?: 1)) },
                        dica = "1", teclado = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Divisoria(12.dp)
                    LinhaEscolha("Dígitos", (1..4).map { it to "${r.inicio}".padStart(it, '0') }, r.casas, 12.dp, 17) { e.mudar(r.copy(casas = it)) }
                    Divisoria(12.dp)
                    LinhaEscolha("Ordem", listOf(false to "Pelo nome", true to "Pela data"), r.porData, 12.dp, 17) { e.mudar(r.copy(porData = it)) }
                }
            }
        }
        RotuloSecao("Trocar texto")
        Cartao {
            Column(Modifier.padding(vertical = 6.dp)) {
                LinhaCampo("Procurar", r.procurar, { e.mudar(r.copy(procurar = it)) }, dica = "Texto do nome atual", erro = e.erro)
                Divisoria(12.dp)
                LinhaCampo("Trocar por", r.trocar, { e.mudar(r.copy(trocar = it)) }, foco(Campo.TROCAR), "Vazio para apagar", transformacao = dados)
                Divisoria(12.dp)
                LinhaChave("Expressão regular", "Use \$1, \$2 para o que está entre parênteses", r.regex) { e.mudar(r.copy(regex = it)) }
                Divisoria(12.dp)
                LinhaChave("Diferenciar maiúsculas", null, r.maiusculas) { e.mudar(r.copy(maiusculas = it)) }
            }
        }
        RotuloSecao("Mais opções")
        Cartao {
            Column(Modifier.padding(vertical = 6.dp)) {
                LinhaEscolha("Letras", Letras.entries.map { it to it.rotulo }, r.letras, 12.dp, 17) { e.mudar(r.copy(letras = it)) }
                if (e.pasta != null) {
                    Divisoria(12.dp)
                    LinhaEscolha("Separar em subpastas", Separar.entries.map { it to it.rotulo }, r.separar, 12.dp, 17) { e.mudar(r.copy(separar = it)) }
                }
            }
        }
    }
}

/** Destaca {n}, {data} e os outros dados no meio do que foi escrito. */
private fun corDosCampos(cor: Color) = VisualTransformation { t ->
    TransformedText(buildAnnotatedString {
        append(t)
        Renomear.CAMPO.findAll(t.text).forEach { addStyle(SpanStyle(color = cor), it.range.first, it.range.last + 1) }
    }, OffsetMapping.Identity)
}

/** O nome novo em cima e o atual embaixo. Tocar tira o arquivo da troca. */
private fun LazyListScope.previa(e: EstadoRenomear) {
    val problemas = e.propostas.count { it.problema != null }
    item {
        RotuloSecao(buildString {
            append("Prévia")
            if (problemas > 0) append(if (problemas == 1) "  ·  1 fica como está" else "  ·  $problemas ficam como estão")
        })
    }
    items(e.ordem.filter { it < e.itens.size }, key = { e.itens[it].uri.toString() }) { i ->
        val cs = MaterialTheme.colorScheme
        val a = e.itens[i]; val p = e.propostas.getOrNull(i); val dentro = a.muda && a.uri !in e.fora
        val mudou = dentro && e.muda(i)
        Row(
            Modifier.fillMaxWidth().toggleable(dentro, a.muda, Role.Checkbox) { e.marcar(i) }.padding(horizontal = 24.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Marca(dentro)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(e.nomeNovo(i), fontSize = 17.sp, color = if (dentro) cs.onBackground else cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                val erro = p?.problema?.takeIf { a.uri !in e.fora }
                if (erro != null) Text(erro, fontSize = 13.sp, color = cs.error)
                else if (mudou) Text(a.nome, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
        }
    }
}
