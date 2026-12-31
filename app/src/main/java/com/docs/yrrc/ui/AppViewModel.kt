// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Recente
import com.docs.yrrc.data.Recentes
import com.docs.yrrc.data.Fixados
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.widget.Atalho
import com.docs.yrrc.ui.conversor.EstadoConversor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Ferramenta(val titulo: String, val descricao: String) {
    JUNTAR("Juntar", "Une vários arquivos num PDF só, na ordem que você escolher."),
    DIVIDIR("Dividir", "Tira algumas páginas para um PDF novo, ou separa cada página num arquivo."),
    ORGANIZAR("Organizar páginas", "Muda a ordem, gira, duplica, exclui e insere páginas."),
    COMPRIMIR("Comprimir", "Deixa o PDF menor sem perder qualidade."),
    IMAGENS_PDF("Juntar fotos em PDF", "Junta fotos e imagens num PDF, uma por página."),
    OCR("Reconhecer texto", "Deixa pesquisar, marcar e copiar o texto de um PDF digitalizado ou de uma foto."),
    ASSINAR("Assinar", "Coloca no documento a assinatura que você desenha ou importa de uma imagem."),
    FORMULARIO("Preencher formulário", "Toque nos campos do PDF para preencher."),
    SENHA("Pôr ou tirar senha", "Protege um PDF com senha, ou faz uma cópia sem ela."),
    TARJAR("Tarjar trechos", "Cobre de preto e apaga de verdade o que está embaixo."),
    COMPARAR("Comparar versões", "Mostra o que mudou entre duas versões do mesmo documento."),
    MEDIR("Medir em escala", "Mede distâncias, perímetros e áreas de uma planta em PDF."),
    LIMPAR("Limpar dados ocultos", "Tira do PDF o que não aparece ao ler: autor, comentários, anexos e dados das fotos."),
    MARCA("Marca-d'água", "Põe um texto ou uma imagem no meio de todas as páginas."),
    CABECALHO("Cabeçalho e números", "Escreve no alto e no pé das páginas, com o número de cada uma se quiser."),
    RENOMEAR("Renomear arquivos", "Troca o nome de vários arquivos de uma vez. A prévia mostra tudo antes de mudar."),
}

sealed interface Tela {
    data object Inicio : Tela
    data class Leitor(val uri: Uri, val nome: String, val modo: ModoLeitor = ModoLeitor.NORMAL) : Tela
    data class Texto(val uri: Uri, val nome: String) : Tela
    data class EmBreve(val uri: Uri, val nome: String, val tipo: Tipo) : Tela
    data class Ferr(val f: Ferramenta, val uri: Uri? = null, val nome: String? = null) : Tela
    /** Conversor. Os arquivos escolhidos e o andamento ficam em [AppViewModel.conversor]. */
    data object Conversor : Tela
    data object Sobre : Tela
    data object Pesquisa : Tela
    data object Licencas : Tela
    /** Câmera do scanner. [refazer] é a página que a próxima foto substitui; [galeria] já abre a escolha de fotos. */
    data class Scanner(val refazer: Long? = null, val galeria: Boolean = false) : Tela
    data class ScanPaginas(val pagina: Long? = null) : Tela
    data class ScanCorte(val pagina: Long) : Tela
    data object ScanSalvar : Tela
}

/** Atalho que aparece ao segurar o ícone do app. */
const val ACAO_ESCANEAR = "com.docs.yrrc.ESCANEAR"

// Avisos dos widgets
const val ACAO_GALERIA = "com.docs.yrrc.GALERIA"
const val ACAO_FIXADO = "com.docs.yrrc.FIXADO"
const val ACAO_ATALHO = "com.docs.yrrc.ATALHO"
const val EXTRA_ALVO = "alvo"

/** Seletor de arquivos que um widget ou um aviso pede para a tela abrir. */
enum class Pedido { ABRIR, CONVERTER, FIXAR }

class Aviso(val texto: String, val acao: String? = null, val fazer: () -> Unit = {})

enum class ModoLeitor { NORMAL, ASSINAR, FORMULARIO, TARJAR, MEDIR }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val recentes = Recentes(app)
    val lista = recentes.lista.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val fixados = recentes.fixados.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val noturno = recentes.noturno.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val duasPaginas = recentes.duasPaginas.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val buscas = recentes.buscas.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Verdadeiro enquanto uma aba está no modo de seleção; a barra de abas some nesse tempo. */
    val selecionando = mutableStateOf(false)

    fun registrarBusca(q: String) = viewModelScope.launch { recentes.registrarBusca(q) }
    fun apagarBusca(q: String) = viewModelScope.launch { recentes.apagarBusca(q) }
    fun limparBuscas() = viewModelScope.launch { recentes.limparBuscas() }

    val pilha = mutableStateListOf<Tela>(Tela.Inicio)
    val aba = mutableStateOf(0)
    val aviso = mutableStateOf<Aviso?>(null)
    val pedido = mutableStateOf<Pedido?>(null)
    val conversor = EstadoConversor(app, viewModelScope)
    val renomear by lazy { com.docs.yrrc.ui.renomear.EstadoRenomear(app, viewModelScope, recentes) }
    /** Só nasce quando a câmera é aberta: uma segunda janela não pode mexer nas fotos que a primeira está usando. */
    val scanner by lazy { com.docs.yrrc.scan.EstadoScanner(app, viewModelScope) }

    /** Esta é uma janela à parte, com um documento só: voltar dele fecha a janela. */
    var janela = false
    val fechar = mutableStateOf(false)

    /** O documento na tela tem mudanças que ainda não foram salvas. */
    var pendente = false

    init { viewModelScope.launch(Dispatchers.IO) { Arquivos.limparTemporarios(app) } }

    val atual get() = pilha.last()

    fun voltar(): Boolean {
        if (pilha.size <= 1) { fechar.value = janela; return janela }
        pilha.removeAt(pilha.lastIndex)
        return true
    }

    fun ir(t: Tela) { pilha.add(t) }

    /** Mantém o acesso a um arquivo escolhido no seletor depois de o app fechar. */
    fun guardarAcesso(uri: Uri) {
        val r = getApplication<Application>().contentResolver
        runCatching { r.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { runCatching { r.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
    }

    /** Abre um arquivo escolhido no seletor, num intent "Abrir com" ou pelos recentes. */
    fun abrir(uri: Uri, persistir: Boolean = false, modo: ModoLeitor = ModoLeitor.NORMAL, registrar: Boolean = true) {
        val ctx = getApplication<Application>()
        if (persistir) guardarAcesso(uri)
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { Arquivos.info(ctx, uri) }
            if (registrar) recentes.registrar(Recente(uri.toString(), info.nome, info.tamanho, System.currentTimeMillis()))
            val tipo = Tipo.de(info.nome, info.mime)
            val tela = when {
                tipo.paginado -> Tela.Leitor(uri, info.nome, modo)
                // Office e DXF abrem no leitor, convertidos para PDF pelo motor do LibreOffice
                tipo == Tipo.OFFICE || tipo == Tipo.DESENHO -> Tela.Leitor(uri, info.nome, modo)
                tipo == Tipo.TEXTO -> Tela.Texto(uri, info.nome)
                tipo == Tipo.OUTRO && info.mime?.startsWith("text/") == true -> Tela.Texto(uri, info.nome)
                else -> Tela.EmBreve(uri, info.nome, tipo)
            }
            // Não empilha o mesmo arquivo duas vezes
            if (janela && atual == Tela.Inicio) pilha[0] = tela else if (atual != tela) pilha.add(tela)
        }
    }

    /** Põe nos recentes um arquivo que o próprio app acabou de salvar em [uri], sem abrir. */
    fun registrarSalvo(uri: Uri) {
        val ctx = getApplication<Application>()
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { Arquivos.info(ctx, uri) }
            recentes.registrar(Recente(uri.toString(), info.nome, info.tamanho, System.currentTimeMillis()))
        }
    }

    /** Aviso curto no pé da tela, com no máximo uma ação. */
    fun avisar(t: String, acao: String? = null, fazer: () -> Unit = {}) { aviso.value = Aviso(t, acao, fazer) }

    /** Abre o conversor com [uris] e, se vier [alvo], começando a converter para ele. */
    fun converter(uris: List<Uri>, alvo: String? = null) {
        conversor.comecar(uris, alvo)
        pilha.remove(Tela.Conversor)
        pilha.add(Tela.Conversor)
    }

    fun escanear(galeria: Boolean = false) {
        if (galeria && atual is Tela.Scanner) pilha.removeAt(pilha.lastIndex)
        if (atual is Tela.Scanner || atual is Tela.ScanPaginas || atual is Tela.ScanCorte || atual == Tela.ScanSalvar) return
        // Páginas de uma digitalização que ficou pela metade: a câmera pergunta se é para continuar
        if (scanner.paginas.isNotEmpty()) scanner.deAntes = true
        ir(Tela.Scanner(galeria = galeria))
    }

    /** Fecha as telas do scanner que estiverem abertas. */
    fun sairDoScanner() {
        pilha.removeAll { it is Tela.Scanner || it is Tela.ScanPaginas || it is Tela.ScanCorte || it == Tela.ScanSalvar }
        if (pilha.isEmpty()) pilha.add(Tela.Inicio)
    }

    fun tirarDaLista(uris: List<String>) = viewModelScope.launch {
        uris.forEach { recentes.remover(it) }
        Fixados.desafixar(getApplication(), uris)
    }

    fun fixar(uris: List<Uri>) = viewModelScope.launch {
        val n = Fixados.fixar(getApplication(), uris)
        // Sem acesso guardado: escolher de novo no seletor do sistema resolve
        if (n < uris.size && fixados.value.size < Fixados.MAXIMO)
            avisar(if (uris.size == 1) "Este arquivo veio de outro app. Escolha de novo para fixar." else "Alguns vieram de outro app. Escolha de novo para fixar.", "Escolher") { pedido.value = Pedido.FIXAR }
        else if (n < uris.size) avisar("Dá para fixar até ${Fixados.MAXIMO} arquivos")
        else avisar(Fixados.resultado(n, uris.size))
    }

    fun desafixar(uris: List<String>) = viewModelScope.launch {
        Fixados.desafixar(getApplication(), uris)
        avisar(if (uris.size == 1) "Arquivo desafixado" else "${uris.size} arquivos desafixados")
    }

    /** Abre o que a pessoa tocou no widget de ferramentas rápidas. */
    private fun atalho(a: Atalho) {
        when (a) {
            Atalho.ESCANEAR -> escanear()
            Atalho.BUSCAR -> if (atual != Tela.Pesquisa) ir(Tela.Pesquisa)
            Atalho.ABRIR -> pedido.value = Pedido.ABRIR
            Atalho.CONVERTER -> pedido.value = Pedido.CONVERTER
            else -> a.ferramenta?.let { f -> if ((atual as? Tela.Ferr)?.f != f) ir(Tela.Ferr(f)) }
        }
    }

    fun alternarNoturno() = viewModelScope.launch { recentes.definirNoturno(!noturno.value) }

    fun alternarDuasPaginas() = viewModelScope.launch { recentes.definirDuasPaginas(!duasPaginas.value) }

    /** O arquivo que um "Abrir com" ou um "Compartilhar" trouxe, se for um só. */
    fun arquivoDe(i: Intent): Uri? = when (i.action) {
        Intent.ACTION_VIEW -> i.data
        Intent.ACTION_SEND -> i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }

    fun tratarIntent(i: Intent?) {
        i ?: return
        when (i.action) {
            ACAO_ESCANEAR -> { escanear(); return }
            ACAO_GALERIA -> { escanear(galeria = true); return }
            ACAO_FIXADO -> { i.getStringExtra(EXTRA_ALVO)?.let { abrir(Uri.parse(it)) }; return }
            ACAO_ATALHO -> { Atalho.entries.firstOrNull { it.name == i.data?.schemeSpecificPart }?.let(::atalho); return }
        }
        if (i.action == Intent.ACTION_SEND_MULTIPLE) {
            val l = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            if (l.isNotEmpty()) converter(l)
            return
        }
        val uri = arquivoDe(i)
        if (uri != null) abrir(uri, persistir = (i.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0)
    }
}
