// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.tools

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.doc.Comparar
import com.docs.yrrc.doc.Escrita
import com.docs.yrrc.doc.Escritor
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.Limpar
import com.docs.yrrc.doc.Mu
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.common.CampoLinha
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.Divisoria
import com.docs.yrrc.ui.common.GrupoOpcoes
import com.docs.yrrc.ui.common.LinhaChave
import com.docs.yrrc.ui.common.Pilula
import com.docs.yrrc.ui.common.RotuloSecao
import com.docs.yrrc.ui.common.botaoLargo
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Grava o arquivo feito onde a pessoa escolher e oferece abrir. */
@Composable
private fun rememberSalvar(vm: AppViewModel, arquivo: () -> File?): (String) -> Unit {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val l = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = arquivo()
        if (dest != null && f != null) escopo.launch {
            runCatching { withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) } }
                .onSuccess { vm.voltar(); vm.avisar("PDF salvo", "Abrir") { vm.abrir(dest, persistir = true) } }
                .onFailure { vm.avisar("Não foi possível salvar.") }
        }
    }
    return { l.launch(it) }
}

/** O que a marca-d'água e o cabeçalho têm em comum: escolher o PDF, ver como a página fica e gravar uma cópia. */
@Composable
private fun Escrever(vm: AppViewModel, inicial: Escolhido?, f: Ferramenta, sufixo: String, /** Nula enquanto não há o que escrever. */ o: (nome: String) -> Escrita?,
                     /** Muda a cada escolha da pessoa, para a prévia acompanhar. */ chave: Any, opcoes: @Composable ColumnScope.() -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var arq by remember { mutableStateOf(inicial) }
    var local by remember { mutableStateOf<File?>(null) }
    var total by remember { mutableIntStateOf(0) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    var previa by remember { mutableStateOf<Bitmap?>(null) }
    val escolher = rememberEscolher(arrayOf("application/pdf")) { arq = it }
    val salvar = rememberSalvar(vm) { pronto }
    LaunchedEffect(arq) {
        val a = arq ?: return@LaunchedEffect
        local = null; previa = null; ocupado = "Lendo"
        runCatching {
            val x = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, a.nome) }
            total = Mu.run { Ferramentas.contarPaginas(x) }
            local = x
        }.onFailure { vm.avisar(motivo(it, "Não foi possível abrir o arquivo.")) }
        ocupado = null
    }
    val escrita = arq?.let { o(nomeBase(it.nome)) }
    LaunchedEffect(local, chave) {
        val x = local ?: return@LaunchedEffect
        delay(250) // espera a pessoa terminar de digitar
        try {
            // Com a capa de fora, a prévia mostra a página seguinte
            val pagina = if (escrita is Escrita.Cabecalho && escrita.pularCapa && total > 1) 1 else 0
            val tmp = pastaTemp(ctx)
            previa = Mu.run { Ferramentas.previa(x, escrita ?: Escrita.Cabecalho(), pagina, 720, tmp) }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { vm.avisar(motivo(e, "Não foi possível mostrar a prévia.")) }
    }
    Esqueleto(f.titulo, f.descricao, { vm.voltar() }, "Salvar cópia", local != null && escrita != null, {
        val x = local ?: return@Esqueleto
        val a = arq ?: return@Esqueleto
        val e = escrita ?: return@Esqueleto
        escopo.launch {
            ocupado = "Escrevendo nas páginas"
            val r = runCatching {
                val tmp = pastaTemp(ctx)
                File(tmp, nomeBase(a.nome) + " ($sufixo).pdf").also { s -> Mu.run { Ferramentas.escrever(x, e, s, tmp) } }
            }
            ocupado = null
            r.onSuccess { pronto = it; salvar(it.name) }.onFailure { vm.avisar(motivo(it, "Não foi possível escrever neste PDF.")) }
        }
    }, ocupado) {
        ArquivoEscolhido(arq, escolher, "Escolher PDF")
        if (local != null) {
            previa?.let {
                Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                    Image(it.asImageBitmap(), "Prévia da página", Modifier.heightIn(max = 300.dp).clip(RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)), contentScale = ContentScale.Fit)
                }
            }
            opcoes()
        }
    }
}

private val cores = listOf(floatArrayOf(0.4f, 0.4f, 0.4f) to "Cinza", floatArrayOf(0.82f, 0.13f, 0.13f) to "Vermelho", floatArrayOf(0.12f, 0.31f, 0.75f) to "Azul")
private val forcas = listOf(0.12f to "Fraca", 0.22f to "Média", 0.45f to "Forte")
private val tamanhos = listOf(0.4f to "Pequena", 0.7f to "Média", 0.95f to "Grande")

@Composable
private fun Pilulas(nomes: List<String>, escolhida: Int, aoEscolher: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        nomes.forEachIndexed { i, n -> Pilula(n, i == escolhida) { aoEscolher(i) } }
    }
}

@Composable
internal fun PorMarca(vm: AppViewModel, inicial: Escolhido?) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var texto by remember { mutableStateOf("CÓPIA") }
    var imagem by remember { mutableStateOf<ByteArray?>(null) }
    var comImagem by remember { mutableIntStateOf(0) }
    var cor by remember { mutableIntStateOf(0) }
    var forca by remember { mutableIntStateOf(1) }
    var tamanho by remember { mutableIntStateOf(1) }
    var inclinada by remember { mutableStateOf(true) }
    val escolherImagem = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) escopo.launch {
            runCatching { withContext(Dispatchers.IO) { pngDe(ctx, u) } }.onSuccess { imagem = it }.onFailure { vm.avisar("Não foi possível abrir a imagem.") }
        }
    }
    val problema = if (comImagem == 0) Escritor.problema(texto) else null
    Escrever(vm, inicial, Ferramenta.MARCA, "marca-d'água", {
        val m = Escrita.Marca(texto, if (comImagem == 1) imagem else null, inclinada, tamanhos[tamanho].first, forcas[forca].first, cores[cor].first)
        if (problema != null || comImagem == 1 && imagem == null || m.vazia) null else m
    }, listOf(texto, imagem, comImagem, cor, forca, tamanho, inclinada)) {
        Spacer(Modifier.height(16.dp))
        GrupoOpcoes(listOf(0 to "Texto", 1 to "Imagem"), comImagem) { comImagem = it }
        Spacer(Modifier.height(14.dp))
        if (comImagem == 0) {
            CampoLinha(texto, { texto = it }, Modifier.padding(horizontal = 24.dp), dica = "Texto da marca", erro = problema)
            RotuloSecao("Cor")
            Pilulas(cores.map { it.second }, cor) { cor = it }
        } else FilledTonalButton({ escolherImagem.launch(arrayOf("image/*")) }, Modifier.padding(horizontal = 24.dp).botaoLargo().height(52.dp)) {
            Text(if (imagem == null) "Escolher imagem" else "Trocar imagem")
        }
        RotuloSecao("Tamanho")
        Pilulas(tamanhos.map { it.second }, tamanho) { tamanho = it }
        RotuloSecao("Força")
        Pilulas(forcas.map { it.second }, forca) { forca = it }
        Spacer(Modifier.height(16.dp))
        Cartao { LinhaChave("Inclinada", "De um canto ao outro da página", inclinada) { inclinada = it } }
    }
}

/** A imagem em PNG, para a transparência dela continuar, com no máximo [lado] pixels. */
private fun pngDe(ctx: android.content.Context, u: Uri, lado: Int = 1600): ByteArray {
    val b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(ctx.contentResolver, u)) { d, i, _ ->
        val m = maxOf(i.size.width, i.size.height)
        if (m > lado) d.setTargetSize((i.size.width * lado / m).coerceAtLeast(1), (i.size.height * lado / m).coerceAtLeast(1))
        d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}

private val lugares = listOf("Alto, à esquerda", "Alto, no meio", "Alto, à direita", "Pé, à esquerda", "Pé, no meio", "Pé, à direita")

@Composable
internal fun PorCabecalho(vm: AppViewModel, inicial: Escolhido?) {
    // Começa com o que mais se usa: o número da página no pé
    val textos = remember { mutableStateListOf("", "", "", "", "{página} de {total}", "") }
    var lugar by remember { mutableIntStateOf(4) }
    var letra by remember { mutableIntStateOf(1) }
    var capa by remember { mutableStateOf(false) }
    val hoje = remember { LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)) }
    val problema = textos.firstNotNullOfOrNull { Escritor.problema(it) }
    Escrever(vm, inicial, Ferramenta.CABECALHO, "numerado", { nome ->
        val c = Escrita.Cabecalho(textos.take(3), textos.drop(3), listOf(8f, 10f, 13f)[letra], capa, hoje, nome)
        // Uma letra que a fonte não tem no nome do arquivo não pode derrubar a prévia inteira
        val semNome = Escritor.problema(nome) != null && textos.any { "{arquivo}" in it }
        if (c.vazio || problema != null || semNome) null else c
    }, listOf(textos.toList(), letra, capa)) {
        RotuloSecao("Lugar")
        // Um ponto mostra em quais lugares já há texto
        Pilulas(lugares.mapIndexed { i, n -> if (textos[i].isBlank()) n else "$n •" }, lugar) { lugar = it }
        Spacer(Modifier.height(14.dp))
        CampoLinha(textos[lugar], { textos[lugar] = it }, Modifier.padding(horizontal = 24.dp), dica = "Texto deste lugar", erro = problema)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Escrita.CAMPOS.zip(listOf("+ Número", "+ Total", "+ Data", "+ Nome do arquivo")).forEach { (campo, nome) ->
                Pilula(nome, false) { textos[lugar] = (textos[lugar] + " " + campo).trim() }
            }
        }
        RotuloSecao("Letra")
        Pilulas(listOf("Pequena", "Média", "Grande"), letra) { letra = it }
        Spacer(Modifier.height(16.dp))
        Cartao { LinhaChave("Pular a capa", "A primeira página fica sem cabeçalho nem número", capa) { capa = it } }
    }
}

@Composable
internal fun LimparDados(vm: AppViewModel, inicial: Escolhido?) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var arq by remember { mutableStateOf(inicial) }
    var o by remember { mutableStateOf(Limpar()) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    var resultado by remember { mutableStateOf<String?>(null) }
    val escolher = rememberEscolher(arrayOf("application/pdf")) { arq = it; pronto = null; resultado = null }
    val salvar = rememberSalvar(vm) { pronto }
    fun mudar(n: Limpar) { o = n; pronto = null; resultado = null }
    Esqueleto(Ferramenta.LIMPAR.titulo, Ferramenta.LIMPAR.descricao, { vm.voltar() }, if (pronto == null) "Limpar" else "Salvar cópia limpa",
        arq != null && (o.dados || o.comentarios || o.anexos), {
            val a = arq ?: return@Esqueleto
            val p = pronto
            if (p != null) salvar(p.name) else escopo.launch {
                ocupado = "Procurando"
                val r = runCatching {
                    val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, a.nome) }
                    val s = File(pastaTemp(ctx), nomeBase(a.nome) + " (limpo).pdf")
                    Mu.run { Ferramentas.limpar(f, o, s) } to s
                }
                ocupado = null
                r.onSuccess { (achados, s) -> resultado = achados.frase() + "."; if (!achados.vazio) pronto = s }
                    .onFailure { vm.avisar(motivo(it, "Não foi possível limpar este PDF.")) }
            }
        }, ocupado) {
        ArquivoEscolhido(arq, escolher, "Escolher PDF")
        Spacer(Modifier.height(16.dp))
        Cartao {
            androidx.compose.foundation.layout.Column {
                LinhaChave("Autor, datas e programa", "Também os dados da câmera nas fotos, como o lugar", o.dados) { mudar(o.copy(dados = it)) }
                Divisoria(12.dp)
                LinhaChave("Comentários e marcações", "Sai também a assinatura desenhada à mão. A assinatura em imagem e o texto posto na página ficam.", o.comentarios) { mudar(o.copy(comentarios = it)) }
                Divisoria(12.dp)
                LinhaChave("Anexos e scripts", "Arquivos guardados dentro do PDF", o.anexos) { mudar(o.copy(anexos = it)) }
            }
        }
        resultado?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 14.dp), color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp) }
        Text(
            "O arquivo original não muda. Para apagar o que aparece na página, use Tarjar trechos.",
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        )
    }
}

@Composable
internal fun CompararVersoes(vm: AppViewModel, antigaInicial: Escolhido? = null, novaInicial: Escolhido? = null) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var antiga by remember { mutableStateOf(antigaInicial) }
    var nova by remember { mutableStateOf(novaInicial) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<File?>(null) }
    var r by remember { mutableStateOf<Comparar.Resultado?>(null) }
    val escolherAntiga = rememberEscolher(tiposDoc) { antiga = it; r = null; pronto = null }
    val escolherNova = rememberEscolher(tiposDoc) { nova = it; r = null; pronto = null }
    val salvar = rememberSalvar(vm) { pronto }
    val cs = MaterialTheme.colorScheme
    Esqueleto(Ferramenta.COMPARAR.titulo, Ferramenta.COMPARAR.descricao, { vm.voltar() }, if (pronto == null) "Comparar" else "Salvar PDF com as mudanças",
        antiga != null && nova != null && (r == null || pronto != null), {
            val a = antiga ?: return@Esqueleto
            val n = nova ?: return@Esqueleto
            val p = pronto
            if (p != null) salvar(p.name) else escopo.launch {
                ocupado = "Comparando"
                val x = runCatching {
                    val tmp = pastaTemp(ctx)
                    // As duas versões podem ter o mesmo nome
                    val (fa, fn) = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, a.uri, "antiga_" + a.nome) to Arquivos.copiaLocal(ctx, n.uri, "nova_" + n.nome) }
                    val s = File(tmp, nomeBase(n.nome) + " (mudanças).pdf")
                    Mu.run { Ferramentas.comparar(fa, fn, s, tmp) { i, t -> escopo.launch { if (ocupado != null) ocupado = "Comparando, ${i * 100 / t}%" } } } to s
                }
                ocupado = null
                x.onSuccess { (res, s) -> r = res; if (res.mudancas.isNotEmpty()) pronto = s }
                    .onFailure { vm.avisar(motivo(it, "Não foi possível comparar os arquivos.")) }
            }
        }, ocupado) {
        RotuloSecao("Versão antiga")
        ArquivoEscolhido(antiga, escolherAntiga)
        RotuloSecao("Versão nova")
        ArquivoEscolhido(nova, escolherNova)
        val res = r ?: return@Esqueleto
        val n = res.mudancas.size
        Text(if (n == 0) "Nenhuma mudança encontrada." else if (n == 1) "1 mudança" else "$n mudanças",
            Modifier.padding(horizontal = 24.dp, vertical = 14.dp), color = cs.onBackground, fontSize = 18.sp)
        if (res.correram.isNotEmpty()) Text(
            (if (res.correram.size == 1) "Na página ${res.correram[0] + 1}" else "Em ${res.correram.size} páginas") + " o texto mudou de lugar, e ali os desenhos não foram comparados.",
            Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp), color = cs.onSurfaceVariant, fontSize = 14.sp,
        )
        if (n > 0) Cartao {
            androidx.compose.foundation.layout.Column(Modifier.padding(vertical = 6.dp)) {
                res.mudancas.take(MAX_NA_LISTA).forEachIndexed { i, m ->
                    if (i > 0) Divisoria(16.dp)
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("${m.tipo.nome}  ·  página ${m.pagina + 1}", color = cs.onSurfaceVariant, fontSize = 13.sp)
                        if (m.antes.isNotEmpty()) Text(m.antes, color = cs.onBackground, fontSize = 16.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, textDecoration = TextDecoration.LineThrough)
                        if (m.agora.isNotEmpty()) Text(m.agora, color = cs.onBackground, fontSize = 16.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (n > MAX_NA_LISTA) Text("As outras ${n - MAX_NA_LISTA} estão no PDF com as mudanças.", Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
        if (n > 0) Text("No PDF, cada mudança fica marcada. Toque nela para ver o texto de antes.", Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = cs.onSurfaceVariant, fontSize = 13.sp)
    }
}

private const val MAX_NA_LISTA = 100
