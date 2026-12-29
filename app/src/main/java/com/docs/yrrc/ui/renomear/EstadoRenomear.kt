// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.renomear

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Metadados
import com.docs.yrrc.data.Mover
import com.docs.yrrc.data.Nomear
import com.docs.yrrc.data.ParaRenomear
import com.docs.yrrc.data.Passo
import com.docs.yrrc.data.Proposta
import com.docs.yrrc.data.Recentes
import com.docs.yrrc.data.Regras
import com.docs.yrrc.data.Renomear
import com.docs.yrrc.data.Separar
import com.docs.yrrc.ui.common.Miniaturas
import com.docs.yrrc.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Um arquivo escolhido. [muda] diz se o lugar onde ele está deixa trocar o nome. */
class ItemRenomear(val uri: Uri, val nome: String, val alterado: Long, val muda: Boolean) {
    var dentro: Metadados? = null
}

/** Uma mudança já feita, com o que é preciso para voltar atrás. */
private class Feito(val i: Int, val nomeAntes: String?, val pai: Uri?)

/** Os arquivos, as regras e a prévia do renomeador. Fica no modelo do app para sair da tela não parar no meio. */
class EstadoRenomear(private val app: Application, private val escopo: CoroutineScope, private val recentes: Recentes) {
    val itens = mutableStateListOf<ItemRenomear>()
    /** Os que a pessoa desmarcou na prévia. */
    val fora = mutableStateListOf<Uri>()
    var regras by mutableStateOf(Regras()); private set
    var propostas by mutableStateOf<List<Proposta>>(emptyList()); private set
    /** Em que ordem a prévia mostra os arquivos: a mesma em que eles são numerados. */
    var ordem by mutableStateOf<List<Int>>(emptyList()); private set
    var ocupado by mutableStateOf<String?>(null); private set
    /** Pasta escolhida; nula quando os arquivos foram escolhidos um a um. */
    var pasta by mutableStateOf<Uri?>(null); private set
    var nomePasta by mutableStateOf(""); private set

    /** Nomes na pasta que não estão na lista, e as subpastas que já existem nela. */
    private var outros = emptySet<String>()
    private var subpastas = emptyMap<String, Uri>()
    private val nasSubpastas = HashMap<String, Set<String>>()
    private var conta: Job? = null
    private var executando = false

    val erro get() = Renomear.erroRegex(regras)
    val quantos get() = itens.indices.count { muda(it) }
    fun muda(i: Int): Boolean { val p = propostas.getOrNull(i) ?: return false; return itens[i].uri !in fora && p.problema == null && (p.pasta != null || p.nome != itens[i].nome) }

    /** O nome que o arquivo [i] vai ter, com a subpasta na frente quando ele muda de lugar. */
    fun nomeNovo(i: Int): String = if (!muda(i)) itens[i].nome else propostas[i].let { p -> (p.pasta?.let { "$it / " } ?: "") + p.nome }

    fun limpar() {
        if (executando) return
        conta?.cancel(); itens.clear(); fora.clear(); regras = Regras(); propostas = emptyList(); ordem = emptyList(); pasta = null; ocupado = null
        outros = emptySet(); subpastas = emptyMap(); nasSubpastas.clear()
    }

    fun mudar(r: Regras) { regras = r; calcular() }
    fun marcar(i: Int) { val u = itens[i].uri; if (!fora.remove(u)) fora += u; calcular() }

    fun escolher(uris: List<Uri>) {
        escopo.launch {
            ocupado = "Lendo"
            val l = withContext(Dispatchers.IO) { uris.map { u -> (if (DocumentsContract.isDocumentUri(app, u)) um(u) else null) ?: ItemRenomear(u, Arquivos.info(app, u).nome, 0, false) } }
            if (pasta != null) limpar()
            itens += l.filter { n -> itens.none { it.uri == n.uri } }
            ocupado = null; calcular()
        }
    }

    fun escolherPasta(arvore: Uri) {
        escopo.launch {
            limpar(); ocupado = "Lendo a pasta"
            runCatching { app.contentResolver.takePersistableUriPermission(arvore, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            val raiz = DocumentsContract.buildDocumentUriUsingTree(arvore, DocumentsContract.getTreeDocumentId(arvore))
            val r = withContext(Dispatchers.IO) { runCatching { nomePasta = um(raiz)?.nome.orEmpty(); filhos(raiz) } }.getOrNull()
            ocupado = null
            if (r == null) return@launch
            pasta = raiz
            itens += r.first.filter { !it.nome.startsWith(".") }
            outros = r.first.filter { it.nome.startsWith(".") }.map { it.nome.lowercase() }.toSet() + r.second.keys
            subpastas = r.second
            calcular()
        }
    }

    private val colunas = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS, Document.COLUMN_MIME_TYPE)

    private fun um(u: Uri): ItemRenomear? = runCatching {
        app.contentResolver.query(u, colunas, null, null, null)?.use { c ->
            if (c.moveToFirst()) ItemRenomear(u, c.getString(1), c.getLong(2), c.getInt(3) and Document.FLAG_SUPPORTS_RENAME != 0) else null
        }
    }.getOrNull()

    /** Os arquivos de uma pasta e, pelo nome em minúsculas, as pastas que há nela. */
    private fun filhos(pai: Uri): Pair<List<ItemRenomear>, Map<String, Uri>> {
        val arqs = ArrayList<ItemRenomear>(); val pastas = HashMap<String, Uri>()
        app.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(pai, DocumentsContract.getDocumentId(pai)), colunas, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val u = DocumentsContract.buildDocumentUriUsingTree(pai, c.getString(0)); val nome = c.getString(1) ?: continue
                if (c.getString(4) == Document.MIME_TYPE_DIR) pastas[nome.lowercase()] = u
                else arqs += ItemRenomear(u, nome, c.getLong(2), c.getInt(3) and Document.FLAG_SUPPORTS_RENAME != 0)
            }
        }
        return arqs to pastas
    }

    /** Refaz a prévia. Abre os arquivos só se alguma regra depender do que há dentro deles. */
    private fun calcular() {
        if (executando) return
        conta?.cancel(); ocupado = null
        conta = escopo.launch {
            delay(120) // enquanto a pessoa digita
            val r = regras
            if (r.lerDentro) {
                val faltam = itens.filter { it.dentro == null }
                faltam.forEachIndexed { k, i -> if (faltam.size > 3) ocupado = "Lendo ${k + 1} de ${faltam.size}"; i.dentro = Metadados.ler(app, i.uri, i.nome) }
                ocupado = null
            }
            val lista = itens.map { i ->
                ParaRenomear(i.nome, i.dentro?.data ?: Renomear.dataNoNome(i.nome) ?: i.alterado.takeIf { it > 0 }, i.dentro?.titulo, i.dentro?.autor)
            }
            val dentro = itens.indices.filter { itens[it].uri !in fora && itens[it].muda }
            val parados = (itens.indices - dentro.toSet()).map { itens[it].nome.lowercase() }
            suspend fun propor(cheios: Set<String>) = withContext(Dispatchers.Default) { Renomear.propor(dentro.map { lista[it] }, r, cheios) }
            // Arquivos escolhidos um a um podem ser de pastas diferentes: aí não dá para saber quem é vizinho de quem
            val aqui = if (pasta != null) outros + parados else emptySet()
            var p = propor(aqui)
            if (r.separar != Separar.NAO && pasta != null) {
                val alvos = p.mapNotNull { it.pasta?.lowercase() }.toSet()
                withContext(Dispatchers.IO) {
                    for (a in alvos) if (a !in nasSubpastas) subpastas[a]?.let { u -> nasSubpastas[a] = runCatching { filhos(u).let { f -> f.first.map { it.nome.lowercase() }.toSet() + f.second.keys } }.getOrDefault(emptySet()) }
                }
                p = propor(aqui + nasSubpastas.flatMap { (d, ns) -> ns.map { "$d/$it" } })
            }
            ordem = withContext(Dispatchers.Default) { Renomear.ordenar(lista, r.numera && r.porData) }
            val de = dentro.withIndex().associate { (k, i) -> i to p[k] }
            propostas = itens.indices.map { i ->
                when {
                    i in de -> de.getValue(i)
                    !itens[i].muda -> Proposta(itens[i].nome, null, if (pasta == null) "Aberto por aqui, não muda de nome. Escolha a pasta dele." else "Este lugar não deixa mudar o nome")
                    else -> Proposta(itens[i].nome)
                }
            }
        }
    }

    /** Faz as mudanças da prévia. [aoTerminar] recebe quantos arquivos mudaram, quantos falharam e como desfazer. */
    fun executar(aoTerminar: (Int, Int, () -> Unit) -> Unit) {
        val alvo = itens.indices.filter(::muda)
        if (executando || alvo.isEmpty()) return
        executando = true; conta?.cancel()
        val nomes = alvo.map { itens[it].nome }; val props = alvo.map { propostas[it] }; val uris = alvo.map { itens[it].uri }.toTypedArray()
        val cheios = if (pasta != null) outros + (itens.indices - alvo.toSet()).map { itens[it].nome.lowercase() } else emptySet()
        val raiz = pasta; val pastas = HashMap(subpastas); val subpastasAntes = subpastas.keys
        escopo.launch {
            val passos = Renomear.passos(nomes, props, cheios)
            val feitos = ArrayList<Feito>(); val falhas = HashSet<Int>()
            withContext(Dispatchers.IO) {
                val agora = nomes.toMutableList(); val antes = uris.clone()
                passos.forEachIndexed { k, s ->
                    ocupado = "Renomeando ${k * alvo.size / passos.size + 1} de ${alvo.size}"
                    if (s.i in falhas) return@forEachIndexed
                    runCatching { feitos += fazer(s, uris, agora, raiz, pastas) }.onFailure { falhas += s.i }
                }
                // Quem parou no meio volta ao nome de antes, e não fica com um provisório
                falhas.forEach { i -> if (agora[i] != nomes[i]) runCatching { uris[i] = renomear(uris[i], nomes[i]); agora[i] = nomes[i] } }
                alvo.indices.forEach { i -> if (uris[i] != antes[i]) acertarRecentes(antes[i], uris[i], agora[i]) }
                Widgets.fixadosMudaram(app)
            }
            executando = false; ocupado = null
            val n = alvo.size - falhas.size
            val p = raiz
            limpar()
            aoTerminar(n, falhas.size) { desfazer(uris, feitos, falhas, nomes, p, (pastas - subpastasAntes).values) }
        }
    }

    private fun fazer(s: Passo, uris: Array<Uri>, agora: MutableList<String>, raiz: Uri?, pastas: MutableMap<String, Uri>): Feito = when (s) {
        is Nomear -> { val velho = agora[s.i]; uris[s.i] = renomear(uris[s.i], s.nome); agora[s.i] = s.nome; Feito(s.i, velho, null) }
        is Mover -> {
            val de = raiz!!
            val para = pastas.getOrPut(s.pasta.lowercase()) { DocumentsContract.createDocument(app.contentResolver, de, Document.MIME_TYPE_DIR, s.pasta) ?: error("pasta") }
            uris[s.i] = DocumentsContract.moveDocument(app.contentResolver, uris[s.i], de, para) ?: error("mover")
            Feito(s.i, null, para)
        }
    }

    private fun renomear(u: Uri, nome: String): Uri = DocumentsContract.renameDocument(app.contentResolver, u, nome) ?: u

    /** Volta cada mudança, da última para a primeira: assim cada nome já está livre quando chega a vez dele. */
    private fun desfazer(uris: Array<Uri>, feitos: List<Feito>, falhas: Set<Int>, nomes: List<String>, raiz: Uri?, novas: Collection<Uri>) {
        if (executando) return
        executando = true
        escopo.launch(Dispatchers.IO) {
            ocupado = "Desfazendo"
            val antes = uris.clone()
            feitos.asReversed().filter { it.i !in falhas }.forEach { f ->
                runCatching {
                    uris[f.i] = if (f.nomeAntes != null) renomear(uris[f.i], f.nomeAntes) else DocumentsContract.moveDocument(app.contentResolver, uris[f.i], f.pai!!, raiz!!) ?: uris[f.i]
                }
            }
            // As pastas que nasceram aqui saem, se continuam vazias
            novas.forEach { u -> runCatching { filhos(u).let { if (it.first.isEmpty() && it.second.isEmpty()) DocumentsContract.deleteDocument(app.contentResolver, u) } } }
            nomes.indices.forEach { i -> if (uris[i] != antes[i]) acertarRecentes(antes[i], uris[i], nomes[i]) }
            Widgets.fixadosMudaram(app)
            executando = false; ocupado = null
        }
    }

    /** O endereço de um arquivo muda junto com o nome: sem isto, ele sumiria dos recentes e dos fixados. */
    private suspend fun acertarRecentes(de: Uri, para: Uri, nome: String) {
        runCatching { app.contentResolver.takePersistableUriPermission(para, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        // Se o nome já existia num lugar que o app não enxerga, o Android põe um número: vale o que ficou
        recentes.trocar(de, para, um(para)?.nome ?: nome)
        runCatching { Miniaturas.arquivo(app, de).renameTo(Miniaturas.arquivo(app, para)) }
    }
}
