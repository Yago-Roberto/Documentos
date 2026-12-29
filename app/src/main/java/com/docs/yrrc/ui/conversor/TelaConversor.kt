// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.conversor

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.docs.yrrc.conv.Fmt
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.common.Bolinha
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.Divisoria
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.Glyph
import com.docs.yrrc.ui.common.GrupoOpcoes
import com.docs.yrrc.ui.common.Linha
import com.docs.yrrc.ui.common.LinhaChave
import com.docs.yrrc.ui.common.RotuloSecao
import com.docs.yrrc.ui.common.compartilharUris
import com.docs.yrrc.ui.common.coresDoTipo
import com.docs.yrrc.ui.tools.Esqueleto
import com.docs.yrrc.ui.tools.gravarEm
import com.docs.yrrc.ui.tools.gravarNaPasta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Conversor de arquivos: escolhe um ou vários arquivos, mostra cada formato possível numa
 * bolinha e converte com um toque.
 */
@Composable
fun TelaConversor(vm: AppViewModel) {
    val e = vm.conversor
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) e.adicionar(l) }
    val abrirSeletor = { escolher.launch(arrayOf("*/*")) }
    BackHandler(enabled = e.alvo != null) { e.voltarAosFormatos() }
    AnimatedContent(e.alvo, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "conversor") { alvo ->
        if (alvo == null) EscolherFormato(vm, e, abrirSeletor) else Resultado(vm, e, alvo)
    }
}

// ---------------- Escolha do formato ----------------

@Composable
private fun EscolherFormato(vm: AppViewModel, e: EstadoConversor, abrirSeletor: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Esqueleto("Converter", null, { vm.voltar() }, null, true, {}) {
        // Os arquivos ainda estão sendo lidos
        if (e.itens.isEmpty()) return@Esqueleto

        Cartao {
            Column(Modifier.padding(vertical = 6.dp)) {
                e.itens.forEach { i ->
                    val (fundo, frente) = coresDoTipo(Tipo.de(i.nome))
                    Linha(i.nome, Arquivos.tamanhoLegivel(i.tamanho), aoTocar = abrirSeletor, margem = 12.dp,
                        inicio = { Bolinha(fundo, frente, 40.dp, etiqueta = Formatos.extensao(i.nome).uppercase().take(4)) },
                        fim = { BotaoIcone(G.Close, { if (e.itens.size == 1) vm.voltar() else e.tirar(i) }, tamanho = 40.dp, tint = cs.onSurfaceVariant, descricao = "Tirar ${i.nome}") })
                    Divisoria()
                }
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = abrirSeletor).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Glyph(G.Plus, cs.primary, size = 20.dp) }
                    Spacer(Modifier.width(16.dp))
                    Text("Adicionar arquivos", color = cs.primary, fontSize = 17.sp)
                }
            }
        }

        val alvos = e.alvos
        if (alvos.isEmpty()) {
            Text(
                if (e.itens.size == 1) "Este tipo de arquivo ainda não pode ser convertido." else "Estes arquivos não têm um formato em comum. Converta cada tipo separadamente.",
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp), color = cs.onSurfaceVariant, fontSize = 16.sp, textAlign = TextAlign.Center,
            )
            return@Esqueleto
        }
        RotuloSecao(if (e.itens.size > 1) "Converter os ${e.itens.size} para" else "Converter para")
        val colunas = if (with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp) 5 else 3
        Cartao {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
                alvos.chunked(colunas).forEach { l ->
                    Row {
                        l.forEach { f -> Formato(f, Modifier.weight(1f)) { e.escolher(f) } }
                        repeat(colunas - l.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Bolinha com o desenho do formato e a extensão embaixo, como nas dicas das Configurações da One UI. */
@Composable
private fun Formato(f: Fmt, modifier: Modifier, aoTocar: () -> Unit) {
    val (fundo, frente) = coresDo(f)
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = "Converter para ${f.nome}", onClick = aoTocar)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Bolinha(fundo, frente, 52.dp, glyph = iconeDo(f.id))
        Spacer(Modifier.height(10.dp))
        Text(".${f.id}", fontSize = 15.sp, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
    }
}

@Composable
private fun Folha(p: Previa?, modifier: Modifier, letra: Int) {
    val forma = RoundedCornerShape(8.dp)
    Box(modifier.shadow(6.dp, forma).clip(forma).background(Color.White)) {
        val img = p?.imagem
        when {
            img != null -> Image(img.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = if (img.width > img.height) ContentScale.Fit else ContentScale.Crop,
                alignment = if (img.width > img.height) Alignment.Center else Alignment.TopCenter)
            p?.texto != null -> Text(p.texto, Modifier.padding((letra * 2).dp), color = Color(0xFF2B2E34), fontSize = letra.sp, lineHeight = (letra * 1.45f).sp, overflow = TextOverflow.Clip)
            // Sem prévia: linhas de texto desenhadas
            else -> Column(Modifier.padding((letra * 2.5f).dp), verticalArrangement = Arrangement.spacedBy((letra * 1.6f).dp)) {
                listOf(0.7f, 1f, 0.95f, 1f, 0.6f, 1f, 0.9f, 0.4f).forEach { Box(Modifier.fillMaxWidth(it).height((letra * 0.8f).dp).background(Color(0xFFD9DCE1), CircleShape)) }
            }
        }
    }
}

// ---------------- Resultado ----------------

@Composable
private fun Resultado(vm: AppViewModel, e: EstadoConversor, f: Fmt) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val escopo = rememberCoroutineScope()
    var salvando by remember { mutableStateOf(false) }
    val prontos = e.prontos
    val falhas = e.itens.count { it.andamento is Andamento.Falhou }
    fun uriDe(a: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", a)

    val salvarUm = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { dest ->
        val a = e.prontos.singleOrNull()
        if (dest != null && a != null) escopo.launch {
            salvando = true
            val ok = runCatching { withContext(Dispatchers.IO) { gravarEm(ctx, a, dest) } }.isSuccess
            salvando = false
            if (ok) vm.avisar("${f.sigla} salvo", "Abrir") { vm.abrir(dest, persistir = true) } else vm.avisar("Não foi possível salvar neste lugar")
        }
    }
    val salvarVarios = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { arv ->
        val l = e.prontos
        if (arv != null && l.isNotEmpty()) escopo.launch {
            salvando = true
            val n = withContext(Dispatchers.IO) { l.count { a -> runCatching { gravarNaPasta(ctx, arv, a, f.mime) }.getOrNull() != null } }
            salvando = false
            vm.avisar(if (n == l.size) "$n arquivos salvos na pasta" else "$n de ${l.size} arquivos salvos")
        }
    }

    Esqueleto(
        "Converter para ${f.nome}", null, { e.voltarAosFormatos() }, null, true, {},
        pe = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                val alt = Modifier.weight(1f).height(54.dp)
                when {
                    e.convertendo -> FilledTonalButton({ e.voltarAosFormatos() }, alt) { Text("Cancelar", fontSize = 16.sp) }
                    e.mudou || prontos.isEmpty() -> Button({ e.converter() }, alt) { Text(if (prontos.isEmpty()) "Tentar de novo" else "Converter de novo", fontSize = 16.sp) }
                    else -> {
                        BotaoIcone(G.Share, { compartilharUris(ctx, prontos.map(::uriDe), f.mime) }, tamanho = 54.dp, fundo = cs.surfaceContainerHigh, descricao = "Compartilhar")
                        if (prontos.size == 1) FilledTonalButton({ vm.abrir(uriDe(prontos[0]), registrar = false) }, alt) { Text("Abrir", fontSize = 16.sp) }
                        Button({ if (prontos.size == 1) salvarUm.launch(prontos[0].name) else salvarVarios.launch(null) }, alt, enabled = !salvando) {
                            if (salvando) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text(if (prontos.size == 1) "Salvar" else "Salvar ${prontos.size} arquivos", fontSize = 16.sp, maxLines = 1)
                        }
                    }
                }
            }
        },
    ) {
        // Cartaz com o resultado de verdade
        Box(
            Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(310.dp).clip(RoundedCornerShape(26.dp)).background(Color(f.cor))
                .then(if (prontos.size == 1 && !e.convertendo) Modifier.clickable(onClickLabel = "Abrir") { vm.abrir(uriDe(prontos[0]), registrar = false) } else Modifier),
        ) {
            Text(f.sigla, Modifier.padding(start = 20.dp, top = 14.dp), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
            Folha(if (e.convertendo) e.previa else e.previaPronta ?: e.previa,
                Modifier.align(Alignment.BottomCenter).offset(y = 18.dp).size(178.dp, 236.dp), letra = 7)
            if (e.convertendo) Row(
                Modifier.align(Alignment.Center).offset(y = 34.dp).shadow(8.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)).background(cs.surfaceContainer)
                    .padding(horizontal = 18.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(e.itens.firstNotNullOfOrNull { (it.andamento as? Andamento.Fazendo)?.passo } ?: "Terminando", color = cs.onBackground, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(10.dp))

        Cartao {
            Column(Modifier.padding(vertical = 6.dp)) {
                e.itens.forEachIndexed { n, i ->
                    if (n > 0) Divisoria()
                    val a = i.andamento
                    val arqs = (a as? Andamento.Pronto)?.arquivos
                    val (fundo, frente) = coresDoTipo(Tipo.de(arqs?.firstOrNull()?.name ?: i.nome))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Bolinha(fundo, frente, 40.dp, etiqueta = Formatos.extensao(arqs?.firstOrNull()?.name ?: i.nome).uppercase().take(4))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(arqs?.singleOrNull()?.name ?: i.nome, fontSize = 17.sp, color = cs.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when (a) {
                                    Andamento.Espera -> "Na fila"
                                    is Andamento.Fazendo -> a.passo
                                    is Andamento.Falhou -> a.motivo
                                    is Andamento.Pronto -> {
                                        val t = Arquivos.tamanhoLegivel(a.arquivos.sumOf { it.length() })
                                        val era = Arquivos.tamanhoLegivel(i.tamanho)
                                        (if (a.arquivos.size > 1) "${a.arquivos.size} arquivos  ·  $t" else t) + if (era.isNotEmpty()) "  ·  era $era" else ""
                                    }
                                },
                                fontSize = 13.sp, color = if (a is Andamento.Falhou) cs.error else cs.onSurfaceVariant,
                            )
                        }
                        when (a) {
                            is Andamento.Fazendo -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            is Andamento.Pronto -> Glyph(G.Check, cs.primary, Modifier.semantics { contentDescription = "Pronto" }, size = 20.dp)
                            else -> {}
                        }
                    }
                }
            }
        }
        if (falhas > 0 && prontos.isNotEmpty() && !e.convertendo)
            Text("$falhas ${if (falhas == 1) "arquivo não foi convertido" else "arquivos não foram convertidos"}. Os outros estão prontos para salvar.",
                Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)

        // Escolhas que valem para este formato
        if (f.id == "pdf" && e.itens.size > 1) {
            Spacer(Modifier.height(10.dp))
            Cartao { LinhaChave("Juntar num PDF só", "Na ordem da lista, em vez de um PDF por arquivo", e.juntar) { e.juntar = it } }
        }
        if (e.itens.any { Formatos.usaDpi(Formatos.origem(it.nome), f.id) }) {
            RotuloSecao("Resolução")
            GrupoOpcoes(listOf(100 to "Tela (100 dpi)", 150 to "Normal (150 dpi)", 300 to "Impressão (300 dpi)"), e.opcoes.dpi) { e.opcoes = e.opcoes.copy(dpi = it) }
        }
        if (Formatos.usaQualidade(f.id)) {
            RotuloSecao("Qualidade")
            GrupoOpcoes(listOf(95 to "Alta", 90 to "Normal", 70 to "Arquivo menor"), e.opcoes.qualidade) { e.opcoes = e.opcoes.copy(qualidade = it) }
        }
        if (f.id == "csv") {
            RotuloSecao("Separador")
            GrupoOpcoes(listOf(';' to "Ponto e vírgula, para o Excel em português", ',' to "Vírgula, para outros sistemas"), e.opcoes.separador) { e.opcoes = e.opcoes.copy(separador = it) }
        }
        if (e.itens.any { Formatos.usaOcr(Formatos.origem(it.nome), f.id) }) {
            Spacer(Modifier.height(10.dp))
            Cartao { LinhaChave("Reconhecer texto", "Lê fotos e páginas digitalizadas no próprio aparelho", e.opcoes.ocr) { e.opcoes = e.opcoes.copy(ocr = it) } }
        }
        val dePdf = e.itens.any { Formatos.extensao(it.nome) == "pdf" }
        if (dePdf && f.id in setOf("docx", "odt", "rtf", "xlsx", "html", "epub", "md")) Text(
            "O PDF não guarda parágrafos nem tabelas. O app os reconstrói pela posição do texto, então confira páginas com layout elaborado.",
            Modifier.padding(horizontal = 24.dp, vertical = 14.dp), color = cs.onSurfaceVariant, fontSize = 13.sp,
        )
    }
}
