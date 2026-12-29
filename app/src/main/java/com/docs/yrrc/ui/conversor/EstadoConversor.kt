// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.conversor

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.docs.yrrc.conv.Fmt
import com.docs.yrrc.conv.Formatos
import com.docs.yrrc.conv.GravarTexto
import com.docs.yrrc.conv.LerDocx
import com.docs.yrrc.conv.Origem
import com.docs.yrrc.conv.decodificarTexto
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.doc.Conversor
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.LibreOffice
import com.docs.yrrc.doc.Mu
import com.docs.yrrc.doc.OpcoesConv
import com.docs.yrrc.ui.common.Miniaturas
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** O que aparece na folha em miniatura: a primeira página ou o começo do texto. */
class Previa(val imagem: Bitmap? = null, val texto: String? = null)

sealed interface Andamento {
    data object Espera : Andamento
    data class Fazendo(val passo: String) : Andamento
    data class Pronto(val arquivos: List<File>) : Andamento
    data class Falhou(val motivo: String) : Andamento
}

class ItemConv(val uri: Uri, val nome: String, val tamanho: Long) {
    var andamento by mutableStateOf<Andamento>(Andamento.Espera)
}

/** Estado do conversor. Fica no ViewModel para a conversão continuar se a pessoa sair da tela. */
class EstadoConversor(private val app: Application, private val escopo: CoroutineScope) {
    val itens = mutableStateListOf<ItemConv>()
    var alvo by mutableStateOf<Fmt?>(null)
        private set
    var opcoes by mutableStateOf(OpcoesConv())
    /** Vários arquivos para PDF: um documento só em vez de um por arquivo. */
    var juntar by mutableStateOf(false)
    var previa by mutableStateOf<Previa?>(null)
        private set
    var previaPronta by mutableStateOf<Previa?>(null)
        private set
    var convertendo by mutableStateOf(false)
        private set
    /** As escolhas usadas no resultado que está na tela, para saber se vale converter de novo. */
    var usadas by mutableStateOf<Pair<OpcoesConv, Boolean>?>(null)
        private set
    private var juntado by mutableStateOf<File?>(null)
    private var tarefa: Job? = null
    private var tarefaPrevia: Job? = null

    val alvos get() = Formatos.alvosComuns(itens.map { it.nome })
    val prontos: List<File> get() = juntado?.let(::listOf) ?: itens.flatMap { (it.andamento as? Andamento.Pronto)?.arquivos.orEmpty() }
    val mudou get() = usadas != null && usadas != (opcoes to juntar)

    private val raiz get() = File(app.cacheDir, "compartilhar/conversor")

    fun comecar(uris: List<Uri>, idAlvo: String? = null) {
        voltarAosFormatos()
        itens.clear(); previa = null; opcoes = OpcoesConv(); juntar = false
        // Os resultados antigos saem depois de um tempo: outro app ainda pode estar lendo o que recebeu
        escopo.launch(Dispatchers.IO) { raiz.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.deleteRecursively() } }
        escopo.launch {
            incluir(uris)
            idAlvo?.let { id -> alvos.firstOrNull { it.id == id } }?.let(::escolher)
        }
    }

    fun adicionar(uris: List<Uri>) { escopo.launch { incluir(uris) } }

    private suspend fun incluir(uris: List<Uri>) {
        val novos = withContext(Dispatchers.IO) {
            uris.map { u ->
                val i = Arquivos.info(app, u)
                // Alguns apps mandam o arquivo sem extensão no nome
                val ext = if (Formatos.origem(i.nome) == null) i.mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } else null
                ItemConv(u, if (ext != null) "${i.nome}.$ext" else i.nome, i.tamanho)
            }
        }
        itens += novos.filter { n -> itens.none { it.uri == n.uri } }
        lerPrevia()
    }

    fun tirar(i: ItemConv) { itens.remove(i); lerPrevia() }

    private fun lerPrevia() {
        tarefaPrevia?.cancel()
        val i = itens.firstOrNull()
        if (i == null) { previa = null; return }
        tarefaPrevia = escopo.launch { previa = runCatching { previaRapida(app, i.uri, i.nome) }.getOrNull() }
    }

    fun escolher(f: Fmt) { alvo = f; converter() }

    fun voltarAosFormatos() {
        cancelar()
        alvo = null; previaPronta = null; juntado = null; usadas = null
        itens.forEach { it.andamento = Andamento.Espera }
    }

    fun cancelar() { tarefa?.cancel(); tarefa = null; convertendo = false }

    fun converter() {
        val f = alvo ?: return
        cancelar()
        previaPronta = null; juntado = null
        itens.forEach { it.andamento = Andamento.Espera }
        usadas = opcoes to juntar
        convertendo = true
        val lista = itens.toList()
        val op = opcoes
        val unir = juntar && f.id == "pdf" && lista.size > 1
        tarefa = escopo.launch {
            val eu = coroutineContext[Job]
            try {
                val dir = File(raiz, "${System.nanoTime()}")
                val motor = Conversor(app, op)
                lista.forEachIndexed { k, i ->
                    i.andamento = Andamento.Fazendo("Lendo o arquivo")
                    try {
                        val saidas = File(dir, "$k").apply { mkdirs() }
                        val origem = withContext(Dispatchers.IO) { copiar(i, File(dir, "entrada$k")) }
                        val r = try { motor.converter(origem, f.id, saidas) { p -> i.andamento = Andamento.Fazendo(p) } }
                        finally { origem.parentFile?.deleteRecursively() }
                        i.andamento = Andamento.Pronto(r)
                        if (previaPronta == null && !unir) escopo.launch { runCatching { previaDoResultado(app, r.first()) }.getOrNull()?.let { if (tarefa === eu) previaPronta = it } }
                    } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                        coroutineContext.ensureActive()
                        android.util.Log.w("Documentos", "Conversão para ${f.id}", e)
                        i.andamento = Andamento.Falhou(Conversor.mensagem(e))
                    }
                }
                val feitos = lista.flatMap { (it.andamento as? Andamento.Pronto)?.arquivos.orEmpty() }
                if (unir && feitos.isNotEmpty()) {
                    val s = File(dir, Arquivos.semExtensao(lista[0].nome) + " e outros.pdf")
                    Mu.run { Ferramentas.juntar(feitos, s, dir) }
                    juntado = s
                    previaPronta = runCatching { previaDoResultado(app, s) }.getOrNull()
                }
            } finally { if (tarefa === eu) convertendo = false }
        }
    }

    private fun copiar(i: ItemConv, pasta: File): File {
        pasta.mkdirs()
        val d = File(pasta, i.nome.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
        val e = try { app.contentResolver.openInputStream(i.uri) } catch (_: SecurityException) { throw IllegalStateException("O app perdeu o acesso a este arquivo. Escolha de novo.") }
        catch (_: java.io.FileNotFoundException) { throw IllegalStateException("Este arquivo não existe mais.") }
        e?.use { x -> d.outputStream().use { x.copyTo(it, 1 shl 16) } } ?: throw IllegalStateException("Não foi possível ler o arquivo.")
        return d
    }
}

private const val LARGURA = 420

/** Prévia do arquivo escolhido, sem ligar o LibreOffice para não atrasar a conversão. */
private suspend fun previaRapida(ctx: Context, uri: Uri, nome: String): Previa? {
    val pronta = withContext(Dispatchers.IO) { Miniaturas.arquivo(ctx, uri).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) } }
    if (pronta != null) return Previa(pronta)
    return when (val o = Formatos.origem(nome)) {
        null, Origem.OFFICE_TEXTO, Origem.PLANILHA, Origem.APRESENTACAO, Origem.DESENHO, Origem.DWG -> null
        else -> {
            val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, uri, nome) }
            if (o == Origem.DOCX) withContext(Dispatchers.IO) { Previa(texto = GravarTexto.puro(LerDocx.ler(f)).take(700)) } else previaDoArquivo(ctx, f, o)
        }
    }
}

/** Prévia do arquivo convertido, como ele ficou de verdade. */
private suspend fun previaDoResultado(ctx: Context, f: File): Previa? = when (val o = Formatos.origem(f.name)) {
    null -> null
    Origem.DOCX, Origem.OFFICE_TEXTO, Origem.PLANILHA, Origem.APRESENTACAO, Origem.DESENHO ->
        LibreOffice.pdfParaLeitura(ctx, f).let { p -> Mu.run { Ferramentas.miniatura(p, LARGURA) } }?.let { Previa(it) }
    else -> previaDoArquivo(ctx, f, o)
}

private suspend fun previaDoArquivo(ctx: Context, f: File, o: Origem): Previa? = when (o) {
    Origem.TEXTO, Origem.MARKDOWN, Origem.HTML, Origem.TABELA, Origem.JSON, Origem.LEGENDA -> withContext(Dispatchers.IO) {
        val t = decodificarTexto(f.inputStream().use { it.readNBytes(60_000) })
        Previa(texto = (if (o == Origem.HTML) GravarTexto.puro(com.docs.yrrc.conv.LerHtml.ler(t)) else t).take(700))
    }
    Origem.IMAGEM -> withContext(Dispatchers.IO) {
        val b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f)) { d, i, _ ->
            val k = LARGURA.toFloat() / i.size.width
            if (k < 1f) d.setTargetSize(LARGURA, (i.size.height * k).toInt().coerceAtLeast(1))
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        }
        Previa(b)
    }
    else -> Mu.run { Ferramentas.miniatura(f, LARGURA) }?.let { Previa(it) }
}
