// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import com.docs.yrrc.ui.common.BarraTopo
import com.docs.yrrc.ui.common.SombraDoPe
import com.docs.yrrc.ui.common.fonteVidro
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.setValue
import com.docs.yrrc.ui.common.Glyph
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.Bolinha
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.Divisoria
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.RotuloSecao
import com.docs.yrrc.ui.common.CabecalhoTitulo
import com.docs.yrrc.ui.common.margemLateral
import com.docs.yrrc.ui.common.EspacoRolagem
import com.docs.yrrc.ui.common.duasColunas

private data class Grupo(val nome: String, val itens: List<Pair<Ferramenta, G>>)

private val grupos = listOf(
    Grupo("Organizar PDF", listOf(Ferramenta.JUNTAR to G.Merge, Ferramenta.DIVIDIR to G.Split,
        Ferramenta.ORGANIZAR to G.Reorder, Ferramenta.COMPRIMIR to G.Compress, Ferramenta.IMAGENS_PDF to G.Image, Ferramenta.OCR to G.Ocr,
        Ferramenta.MARCA to G.Watermark, Ferramenta.CABECALHO to G.Header)),
    Grupo("Assinar e preencher", listOf(Ferramenta.ASSINAR to G.Sign, Ferramenta.FORMULARIO to G.Form)),
    Grupo("Proteger", listOf(Ferramenta.SENHA to G.Lock, Ferramenta.TARJAR to G.Redact, Ferramenta.LIMPAR to G.Clean)),
    Grupo("Arquivos", listOf(Ferramenta.COMPARAR to G.Compare, Ferramenta.MEDIR to G.Ruler, Ferramenta.RENOMEAR to G.Rename)),
)

/** Abre o seletor de arquivos direto e leva os escolhidos ao conversor. Cancelar não muda de tela. */
@Composable
fun rememberSeletorConversor(vm: AppViewModel): () -> Unit {
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) vm.converter(l) }
    return { escolher.launch(arrayOf("*/*")) }
}

/** Bloco de destaque com o scanner e o conversor. */
@Composable
private fun CartaoPrincipal(vm: AppViewModel) {
    val converter = rememberSeletorConversor(vm)
    Cartao {
        Column(Modifier.padding(vertical = 6.dp)) {
            Principal(G.Camera, "Escanear") { vm.escanear() }
            Divisoria()
            Principal(G.Convert, "Converter arquivos") { converter() }
        }
    }
}

@Composable
private fun Principal(g: G, titulo: String, aoTocar: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = aoTocar).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Bolinha(cs.primary, cs.onPrimary, 40.dp, glyph = g)
        Spacer(Modifier.width(16.dp))
        Text(titulo, Modifier.weight(1f), fontSize = 18.sp, color = cs.onBackground)
        Glyph(G.ChevronRight, cs.onSurfaceVariant, size = 16.dp)
    }
}

@Composable
private fun BlocoGrupo(vm: AppViewModel, gi: Int, rotulo: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val g = grupos[gi]
    val (fundo, frente) = when (gi) {
        0 -> cs.primaryContainer to cs.onPrimaryContainer
        1 -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    if (rotulo) RotuloSecao(g.nome)
    Cartao {
        Column(Modifier.padding(vertical = 6.dp)) {
            g.itens.forEachIndexed { i, (f, ic) ->
                if (i > 0) Divisoria()
                Row(
                    Modifier.fillMaxWidth().clickable { vm.ir(Tela.Ferr(f)) }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Bolinha(fundo, frente, 40.dp, glyph = ic)
                    Spacer(Modifier.width(16.dp))
                    Text(f.titulo, Modifier.weight(1f), fontSize = 18.sp, color = cs.onBackground, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun AbaFerramentas(vm: AppViewModel, aoBuscar: () -> Unit) {
    val estado = rememberLazyListState()
    val lateral = margemLateral()
    val duas = duasColunas()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().fonteVidro(), state = estado, contentPadding = PaddingValues(start = lateral, end = lateral, bottom = 140.dp)) {
        item { CabecalhoTitulo(estado) }
        if (duas) item {
            Row {
                Column(Modifier.weight(1f)) { CartaoPrincipal(vm); BlocoGrupo(vm, 1); BlocoGrupo(vm, 2) }
                // O rótulo do primeiro grupo fica sem a folga de cima, para os dois cartões começarem na mesma altura
                Column(Modifier.weight(1f)) { BlocoGrupo(vm, 0, rotulo = false); BlocoGrupo(vm, 3) }
            }
        } else {
            item { CartaoPrincipal(vm) }
            items(grupos.size) { BlocoGrupo(vm, it) }
        }
        item { EspacoRolagem(estado) }
    }
    SombraDoPe(Modifier.align(Alignment.BottomCenter))
    BarraTopo("Ferramentas", null, estado, aoBuscar = aoBuscar)
    }
}

