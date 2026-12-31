// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.viewer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Rect
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.doc.LibreOffice
import com.docs.yrrc.doc.Dwg
import com.docs.yrrc.doc.Acerto
import com.docs.yrrc.doc.Campo
import com.docs.yrrc.doc.DocAberto
import com.docs.yrrc.doc.ItemSumario
import com.docs.yrrc.doc.Reconhecer
import com.docs.yrrc.doc.Selecao
import com.docs.yrrc.doc.Traco
import com.docs.yrrc.doc.Medida
import com.docs.yrrc.doc.Medidor
import com.docs.yrrc.doc.TipoMedida
import com.docs.yrrc.ui.common.Miniaturas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Ferr(val rotulo: String) { MARCAR("Marcar"), CANETA("Caneta"), TEXTO("Texto"), ASSINAR("Assinar"), APAGAR("Excluir"), TARJAR("Tarjar"), MEDIR("Medir") }

data class CorAnot(val nome: String, val cor: Color) {
    val rgb get() = floatArrayOf(cor.red, cor.green, cor.blue)
}

val coresAnotacao = listOf(
    CorAnot("Amarelo", Color(0xFFFFD54A)),
    CorAnot("Verde", Color(0xFF6FD38F)),
    CorAnot("Azul", Color(0xFF2F6FE0)),
    CorAnot("Vermelho", Color(0xFFD1386A)),
    CorAnot("Roxo", Color(0xFF8E5BD8)),
    CorAnot("Preto", Color(0xFF1B1D22)),
)

/** Assinatura solta na página, em pontos, que ainda dá para mover e aumentar. */
data class Posta(val pagina: Int, val x: Float, val y: Float, val largura: Float)

/** Comentário preso à anotação [indice] da [pagina]. */
data class Nota(val pagina: Int, val indice: Int, val texto: String)

/** Estado do leitor de um documento. */
class EstadoLeitor(private val ctx: Context, val uri: Uri, val nome: String, private val escopo: CoroutineScope) {
    var carregando by mutableStateOf(true)
    var erro by mutableStateOf<String?>(null)
    var pedindoSenha by mutableStateOf(false)
    var senhaErrada by mutableStateOf(false)
    var doc by mutableStateOf<DocAberto?>(null)
    var total by mutableIntStateOf(0)
    val versoes = mutableStateMapOf<Int, Int>()

    var ferramenta by mutableStateOf<Ferr?>(null)
    val corPor = mutableStateMapOf(Ferr.MARCAR to 0, Ferr.CANETA to 2, Ferr.TEXTO to 5, Ferr.ASSINAR to 5)
    var espessura by mutableStateOf(2.5f)
    /** A caneta do aparelho está em uso: ela desenha e o dedo passa a rolar a página, para a mão apoiada não riscar. */
    var comStylus by mutableStateOf(false)

    var alterado by mutableStateOf(false)
    /** O que está na tela já não é igual ao arquivo original, mesmo depois de salvar uma cópia. */
    var diferente by mutableStateOf(false)
    /** Houve tarja: o original fica como está e o caminho é sempre salvar uma cópia. */
    var temTarja by mutableStateOf(false)
    /** Há algo que se perderia ao sair: mudanças feitas ou uma assinatura ainda solta. */
    val pendente get() = alterado || posta != null
    var podeDesfazer by mutableStateOf(false)
    var podeRefazer by mutableStateOf(false)
    var ocupado by mutableStateOf<String?>(null)

    var busca by mutableStateOf("")
    var acertos by mutableStateOf<List<Acerto>>(emptyList())
    var acertoAtual by mutableIntStateOf(-1)
    var buscandoProgresso by mutableStateOf<Float?>(null)
    private var buscaJob: Job? = null

    var sumario by mutableStateOf<List<ItemSumario>>(emptyList())

    /** Assinatura desenhada, em coordenadas 0..1 numa caixa com proporção 1 : [PROPORCAO_ASSINATURA]. */
    var assinatura by mutableStateOf<List<List<Offset>>>(emptyList())

    /** Assinatura que veio de uma imagem; quando existe, vale no lugar da desenhada. */
    var assinaturaImagem by mutableStateOf<Bitmap?>(null)
    val temAssinatura get() = assinaturaImagem != null || assinatura.isNotEmpty()
    /** Altura sobre largura da assinatura em uso. */
    val proporcaoAssinatura get() = assinaturaImagem?.let { it.height.toFloat() / it.width } ?: PROPORCAO_ASSINATURA
    var posta by mutableStateOf<Posta?>(null)

    /** Trecho de texto selecionado. */
    var selecao by mutableStateOf<Selecao?>(null)

    /** Campo de formulário à espera de valor. */
    var campo by mutableStateOf<Campo?>(null)

    var local: File? = null; private set
    /** Cópia do arquivo como veio; no Office e no DWG, [local] é o PDF feito dele. */
    private var original: File? = null
    private var protegido = false

    val ehPdf get() = doc?.ehPdf == true

    /** Verdadeiro quando o arquivo é do Office e o leitor mostra o PDF feito pelo LibreOffice. */
    val doOffice: Boolean = Tipo.de(nome) == Tipo.OFFICE || Tipo.de(nome) == Tipo.DESENHO
    var preparando by mutableStateOf<String?>(null)

    fun cor(f: Ferr) = coresAnotacao[corPor[f] ?: 0]

    fun abrir() {
        escopo.launch {
            try {
                val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, uri, nome) }
                // Arquivos do Office (e DXF) viram um PDF para leitura; o original fica intocado
                val aberto = if (doOffice) {
                    preparando = "Preparando o documento"
                    (if (Tipo.de(nome) == Tipo.DESENHO) Dwg.pdfParaLeitura(ctx, f) else LibreOffice.pdfParaLeitura(ctx, f))
                        .also { preparando = null }
                } else f
                original = f
                local = aberto
                val d = DocAberto.abrir(aberto)
                doc = d
                if (d.precisaSenha()) { protegido = true; pedindoSenha = true; carregando = false; return@launch }
                preparar()
            } catch (e: Throwable) {
                preparando = null
                erro = "Não foi possível abrir este arquivo." + (e.message?.let { "\n$it" } ?: "")
                carregando = false
            }
        }
    }

    fun senha(s: String) {
        val d = doc ?: return
        escopo.launch {
            if (d.senha(s)) { pedindoSenha = false; senhaErrada = false; carregando = true; preparar() }
            else senhaErrada = true
        }
    }

    private suspend fun preparar() {
        val d = doc ?: return
        total = d.preparar()
        carregando = false
        sumario = runCatching { d.sumario() }.getOrDefault(emptyList())
        miniatura()
    }

    private suspend fun miniatura() {
        val d = doc ?: return
        runCatching {
            // A primeira página de um arquivo com senha não pode ficar à vista nos recentes e no widget
            if (protegido) { withContext(Dispatchers.IO) { Miniaturas.apagar(ctx, uri) }; return }
            d.limparCache(0)
            val bmp = d.desenhar(0, 200, -1)
            withContext(Dispatchers.IO) { Miniaturas.guardar(ctx, uri, bmp) }
        }
    }

    private fun mudou(pagina: Int) {
        escopo.launch { registrar(pagina) }
    }

    private suspend fun registrar(pagina: Int) {
        val d = doc ?: return
        diferente = true
        selecao = null
        versoes[pagina] = (versoes[pagina] ?: 0) + 1
        alterado = d.alterado() || alterado
        podeDesfazer = d.podeDesfazer()
        podeRefazer = d.podeRefazer()
    }

    private fun tudoMudou() {
        val d = doc ?: return
        d.limparCache()
        diferente = true
        selecao = null
        for (i in 0 until total) versoes[i] = (versoes[i] ?: 0) + 1
        escopo.launch {
            alterado = true
            podeDesfazer = d.podeDesfazer()
            podeRefazer = d.podeRefazer()
        }
    }

    private fun pt(pagina: Int, px: Offset, escala: Float): Point {
        val p = doc!!.paginas[pagina]
        return Point(px.x / escala + p.x0, px.y / escala + p.y0)
    }

    fun caneta(pagina: Int, tracos: List<List<Offset>>, escala: Float) {
        val d = doc ?: return
        val pts = tracos.filter { it.size > 1 }.map { t -> t.map { pt(pagina, it, escala) } }
        if (pts.isEmpty()) return
        escopo.launch { d.tinta(pagina, pts, cor(Ferr.CANETA).rgb, espessura); mudou(pagina) }
    }

    fun marcar(pagina: Int, a: Offset, b: Offset, escala: Float) {
        val d = doc ?: return
        escopo.launch {
            if (d.marcar(pagina, pt(pagina, a, escala), pt(pagina, b, escala), cor(Ferr.MARCAR).rgb)) mudou(pagina)
            else aviso(if (d.textoPagina(pagina).isBlank()) "Esta página não tem texto. Use Reconhecer texto no menu." else "Não há texto para marcar aqui. Use a caneta.")
        }
    }

    fun tarjar(pagina: Int, a: Offset, b: Offset, escala: Float) {
        val d = doc ?: return
        val p = pt(pagina, a, escala); val q = pt(pagina, b, escala)
        val area = Rect(minOf(p.x, q.x), minOf(p.y, q.y), maxOf(p.x, q.x), maxOf(p.y, q.y))
        if (area.x1 - area.x0 < 3f || area.y1 - area.y0 < 3f) return
        escopo.launch {
            runCatching { d.tarjar(pagina, area) }
                .onSuccess {
                    if (!temTarja) aviso("Trecho apagado. Dá para desfazer até salvar a cópia.")
                    temTarja = true; d.limparCache(pagina); mudou(pagina)
                }
                .onFailure { aviso("Não foi possível tarjar aqui.") }
        }
    }

    fun texto(pagina: Int, px: Offset, escala: Float, conteudo: String) {
        val d = doc ?: return
        val p = pt(pagina, px, escala)
        escopo.launch { d.texto(pagina, p.x, p.y, conteudo, cor(Ferr.TEXTO).rgb); mudou(pagina) }
    }

    /** Solta a assinatura com o centro no ponto tocado, ou leva para lá a que já está solta. */
    fun porAssinatura(pagina: Int, px: Offset, escala: Float) {
        val p = doc?.paginas?.get(pagina) ?: return
        if (!temAssinatura) return
        val c = pt(pagina, px, escala)
        val prop = proporcaoAssinatura
        // Uma imagem alta, como um carimbo, começa menor para não cobrir a página
        val larg = posta?.largura ?: minOf(150f, 110f / prop, p.largura * 0.6f)
        moverAssinatura(Posta(pagina, c.x - p.x0 - larg / 2, c.y - p.y0 - larg * prop / 2, larg))
    }

    /** Guarda a posição nova, sem deixar a assinatura sair da página. */
    fun moverAssinatura(n: Posta) {
        val p = doc?.paginas?.get(n.pagina) ?: return
        val prop = proporcaoAssinatura
        val larg = n.largura.coerceIn(24f, minOf(p.largura, p.altura / prop).coerceAtLeast(24f))
        posta = Posta(n.pagina, n.x.coerceIn(0f, (p.largura - larg).coerceAtLeast(0f)), n.y.coerceIn(0f, (p.altura - larg * prop).coerceAtLeast(0f)), larg)
    }

    /** Grava no documento a assinatura que ainda está solta. Chamado também antes de salvar, para ela nunca ficar de fora. */
    private suspend fun fixarSolta() {
        val d = doc ?: return
        val s = posta ?: return
        val p = d.paginas[s.pagina]
        val x0 = s.x + p.x0; val y0 = s.y + p.y0; val alt = s.largura * proporcaoAssinatura
        val img = assinaturaImagem
        posta = null
        if (img != null) d.imagem(s.pagina, img, Rect(x0, y0, x0 + s.largura, y0 + alt))
        else d.tinta(s.pagina, assinatura.map { t -> t.map { Point(x0 + it.x * s.largura, y0 + it.y * alt) } }, cor(Ferr.ASSINAR).rgb, 1.8f * s.largura / 150f)
        registrar(s.pagina)
    }

    fun fixarAssinatura() {
        if (posta == null) return
        escopo.launch { runCatching { fixarSolta() }.onFailure { aviso("Não foi possível colocar a assinatura.") } }
    }

    // ---------- Seleção de texto ----------

    /** Segurar o dedo: seleciona a palavra ou, com três cliques do mouse, o [paragrafo]. Fora do texto, avisa [aoAnotacao] se houver uma anotação ali. */
    fun segurar(pagina: Int, px: Offset, escala: Float, paragrafo: Boolean, aoAnotacao: (Int) -> Unit, aoSelecionar: () -> Unit) {
        val d = doc ?: return
        palavraIni = IntRange.EMPTY // até a página ser lida, arrastar não mexe na seleção de antes
        val p = pt(pagina, px, escala)
        escopo.launch {
            val an = d.anotacaoEm(pagina, p.x, p.y)
            val marca = d.ehMarcacao(pagina, an)
            // Desenho, assinatura ou texto posto por cima: a pessoa quer mexer nele, não no que está embaixo
            if (an >= 0 && !marca) { selecao = null; return@launch aoAnotacao(an) }
            val t = d.letras(pagina)
            val r = t.palavra(p.x, p.y, 12f / escala.coerceAtLeast(0.5f) + 3f)?.let { if (paragrafo) t.paragrafo(it.first) else it }
            when {
                r != null -> { selecao = Selecao(pagina, t, r.first, r.last + 1, an); palavraIni = r; aoSelecionar() }
                an >= 0 -> aoAnotacao(an)
                t.letras.isEmpty() -> aviso(if (ehPdf) "Esta página não tem texto. Use Reconhecer texto no menu." else "Esta página não tem texto")
            }
        }
    }

    private var palavraIni: IntRange = IntRange.EMPTY

    /** Arrastar sem soltar depois de segurar: a seleção cresce de palavra em palavra. */
    fun estender(pagina: Int, px: Offset, escala: Float) {
        val s = selecao ?: return
        if (s.pagina != pagina || palavraIni.isEmpty()) return
        val p = pt(pagina, px, escala)
        val r = s.texto.palavra(p.x, p.y, Float.MAX_VALUE) ?: return
        selecao = s.copy(ini = minOf(palavraIni.first, r.first), fim = maxOf(palavraIni.last, r.last) + 1)
    }

    /** Alça de uma ponta: [fixa] é a outra, que não se move. */
    fun moverPonta(fixa: Int, px: Offset, escala: Float) {
        val s = selecao ?: return
        val p = pt(s.pagina, px, escala)
        selecao = s.comPonta(fixa, s.texto.posicao(p.x, p.y))
    }

    /** Clique com Shift: a seleção vai até ali, a partir da ponta mais longe. */
    fun estenderAte(px: Offset, escala: Float) {
        val s = selecao ?: return
        val p = pt(s.pagina, px, escala)
        moverPonta(if (s.texto.posicao(p.x, p.y) < s.ini) s.fim else s.ini, px, escala)
    }

    /** Se o ponto está em cima do texto selecionado. */
    fun naSelecao(pagina: Int, px: Offset, escala: Float): Boolean {
        val s = selecao?.takeIf { it.pagina == pagina } ?: return false
        val p = pt(pagina, px, escala)
        return s.texto.faixas(s.ini, s.fim).any { f ->
            p.x >= minOf(f[0], f[2], f[4], f[6]) && p.x <= maxOf(f[0], f[2], f[4], f[6]) && p.y >= minOf(f[1], f[3], f[5], f[7]) && p.y <= maxOf(f[1], f[3], f[5], f[7])
        }
    }

    fun selecionarTudo() { selecao?.let { s -> selecao = s.copy(ini = 0, fim = s.texto.letras.size) } }

    /** Ctrl+A sem nada selecionado: pega a página em foco. */
    fun selecionarTudo(pagina: Int) {
        if (selecao != null) return selecionarTudo()
        val d = doc ?: return
        escopo.launch { val t = d.letras(pagina); if (t.letras.isNotEmpty()) selecao = Selecao(pagina, t, 0, t.letras.size) }
    }

    /** Sublinhado e riscado têm cor própria: o amarelo do marca-texto quase não aparece num traço fino. */
    fun marcarSelecao(traco: Traco = Traco.FUNDO, nota: String? = null) {
        val d = doc ?: return
        val s = selecao ?: return
        val c = when (traco) { Traco.FUNDO -> cor(Ferr.MARCAR); Traco.EMBAIXO -> coresAnotacao[2]; Traco.NO_MEIO -> coresAnotacao[3] }
        escopo.launch { d.marcarFaixas(s.pagina, s.texto.faixas(s.ini, s.fim), c.rgb, traco, nota); registrar(s.pagina) }
    }

    // ---------- Medir ----------

    var tipoMedida by mutableStateOf(TipoMedida.DISTANCIA)
    /** Nula até a pessoa dizer a escala: uma medida numa escala inventada engana. */
    var escalaMedida by mutableStateOf<Float?>(null)
    /** A página e os pontos da medida em andamento. */
    var medindo by mutableStateOf<Pair<Int, List<Pair<Float, Float>>>?>(null)
    val medida get() = medindo?.let { Medida(tipoMedida, it.second, escalaMedida ?: 1f) }
    private val linhas = HashMap<Pair<Int, Int>, List<FloatArray>>()

    /** Lê as linhas do desenho antes do primeiro toque, para ele já se prender nelas. */
    fun prepararMedida(pagina: Int) {
        val d = doc ?: return
        val k = pagina to (versoes[pagina] ?: 0)
        if (k in linhas) return
        linhas[k] = emptyList()
        escopo.launch { runCatching { d.linhas(pagina) }.onSuccess { linhas[k] = it } }
    }

    private fun preso(pagina: Int, px: Offset, escala: Float, alcance: Float): Pair<Float, Float> {
        val p = pt(pagina, px, escala)
        return Medidor.prender(linhas[pagina to (versoes[pagina] ?: 0)].orEmpty(), p.x, p.y, alcance / escala) ?: (p.x to p.y)
    }

    /** Mais um ponto. Uma distância com os dois pontos feitos recomeça. */
    fun pontoDaMedida(pagina: Int, px: Offset, escala: Float, alcance: Float) {
        val p = preso(pagina, px, escala, alcance)
        val m = medindo?.takeIf { it.first == pagina && !(tipoMedida == TipoMedida.DISTANCIA && it.second.size >= 2) }
        medindo = pagina to (m?.second.orEmpty() + p)
    }

    /** Leva o último ponto para onde o dedo está. */
    fun moverPontoDaMedida(pagina: Int, px: Offset, escala: Float, alcance: Float) {
        val m = medindo?.takeIf { it.first == pagina && it.second.isNotEmpty() } ?: return
        medindo = pagina to (m.second.dropLast(1) + preso(pagina, px, escala, alcance))
    }

    fun tirarPontoDaMedida() { medindo = medindo?.let { (p, l) -> if (l.size > 1) p to l.dropLast(1) else null } }

    fun mudarTipoMedida(t: TipoMedida) { tipoMedida = t; if (t == TipoMedida.DISTANCIA) medindo = medindo?.let { it.first to it.second.take(2) } }

    fun gravarMedida() {
        val d = doc ?: return
        val pagina = medindo?.first ?: return
        val m = medida?.takeIf { it.pronta && escalaMedida != null } ?: return
        medindo = null
        escopo.launch { runCatching { d.medir(pagina, m) }.onSuccess { mudou(pagina) }.onFailure { aviso("Não foi possível gravar a medida.") } }
    }

    /** Nota aberta para ler ou mudar. */
    var nota by mutableStateOf<Nota?>(null)

    /** Nota solta no ponto tocado, para páginas sem texto ou para um lugar que não é texto. */
    fun porNota(pagina: Int, px: Offset, escala: Float, conteudo: String) {
        val d = doc ?: return
        val p = pt(pagina, px, escala)
        escopo.launch { d.nota(pagina, p.x, p.y, conteudo, coresAnotacao[0].rgb); mudou(pagina) }
    }

    fun mudarNota(n: Nota, texto: String) {
        val d = doc ?: return
        nota = null
        if (texto != n.texto) escopo.launch { d.mudarNota(n.pagina, n.indice, texto); mudou(n.pagina) }
    }

    fun apagarEm(pagina: Int, px: Offset, escala: Float, confirmado: Boolean = true, aoAchar: (Int) -> Unit = {}) {
        val d = doc ?: return
        val p = pt(pagina, px, escala)
        escopo.launch {
            val i = d.anotacaoEm(pagina, p.x, p.y)
            if (i < 0) { if (confirmado) aviso("Toque numa anotação para excluir."); return@launch }
            if (confirmado) { d.apagarAnotacao(pagina, i); mudou(pagina) } else aoAchar(i)
        }
    }

    fun apagarIndice(pagina: Int, i: Int) {
        val d = doc ?: return
        escopo.launch { d.apagarAnotacao(pagina, i); mudou(pagina) }
    }

    /** Toque normal: se cair num campo de formulário, cuida dele. Devolve pelo [aoNada] quando não há campo. */
    fun tocar(pagina: Int, px: Offset, escala: Float, aoNada: () -> Unit) {
        val d = doc ?: return aoNada()
        if (!d.ehPdf) return aoNada()
        val p = pt(pagina, px, escala)
        escopo.launch {
            when (val c = d.tocarCampo(pagina, p.x, p.y)) {
                null -> d.notaEm(pagina, p.x, p.y)?.let { (i, t) -> nota = Nota(pagina, i, t) } ?: aoNada()
                Campo.Alternado -> mudou(pagina)
                else -> campo = c
            }
        }
    }

    fun preencher(valor: String) {
        val d = doc ?: return
        val c = campo ?: return
        campo = null
        escopo.launch {
            when (c) {
                is Campo.Texto -> { d.preencherCampo(c.pagina, c.x, c.y, valor, false); mudou(c.pagina) }
                is Campo.Escolha -> { d.preencherCampo(c.pagina, c.x, c.y, valor, true); mudou(c.pagina) }
                else -> {}
            }
        }
    }

    fun desfazer() { val d = doc ?: return; escopo.launch { d.desfazer(); tudoMudou() } }
    fun refazer() { val d = doc ?: return; escopo.launch { d.refazer(); tudoMudou() } }

    private var ocrJob: Job? = null

    /** Lê as páginas digitalizadas e guarda o texto, invisível, por cima delas. Dá para desfazer. */
    fun reconhecer() {
        val pdf = doc?.pdf ?: return
        if (ocrJob?.isActive == true) return
        ocrJob = escopo.launch {
            try {
                ocupado = "Procurando páginas digitalizadas"
                val r = Reconhecer.pesquisavel(ctx, pdf) { i, n -> ocupado = "Reconhecendo o texto, página $i de $n" }
                if (r.lidas.isNotEmpty()) tudoMudou()
                aviso(when {
                    r.semTexto == 0 -> "Este PDF já tem texto"
                    r.lidas.isEmpty() -> "Não encontrei texto nas páginas"
                    r.lidas.size == 1 -> "Texto reconhecido em 1 página"
                    else -> "Texto reconhecido em ${r.lidas.size} páginas"
                })
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
                android.util.Log.w("Documentos", "OCR", e)
                aviso("Não foi possível reconhecer o texto.")
            } finally { ocupado = null }
        }
    }

    fun buscar(t: String) {
        busca = t
        buscaJob?.cancel()
        acertos = emptyList(); acertoAtual = -1
        val d = doc ?: return
        if (t.isBlank()) { buscandoProgresso = null; return }
        buscaJob = escopo.launch {
            buscandoProgresso = 0f
            val r = d.buscar(t.trim())
            acertos = r
            acertoAtual = if (r.isEmpty()) -1 else 0
            buscandoProgresso = null
        }
    }

    fun limparBusca() { buscaJob?.cancel(); busca = ""; acertos = emptyList(); acertoAtual = -1; buscandoProgresso = null }

    // ---------- Salvar e compartilhar ----------

    private suspend fun gerarTemporario(): File {
        val d = doc!!
        val pasta = File(ctx.cacheDir, "compartilhar").apply { mkdirs() }
        val nomePdf = if (d.ehPdf && !doOffice) nome else Arquivos.semExtensao(nome) + ".pdf"
        val f = File(pasta, Arquivos.nomeLimpo(nomePdf))
        if (d.ehPdf) d.salvarEm(f) else d.converterParaPdf(f)
        return f
    }

    /** Grava por cima do arquivo original. Devolve falso se o app não tiver permissão de escrita. */
    fun salvar(aoTerminar: (Boolean) -> Unit = {}) {
        val d = doc ?: return
        // Nunca grava o PDF por cima do arquivo do Office: aí o caminho é salvar uma cópia
        // e a tarja não apaga o original de quem ainda pode precisar dele
        if (!d.ehPdf || doOffice || temTarja) return aoTerminar(false)
        escopo.launch {
            ocupado = "Salvando"
            val ok = runCatching {
                fixarSolta()
                val tmp = gerarTemporario()
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                    local?.let { tmp.copyTo(it, overwrite = true) }
                }
            }.isSuccess
            ocupado = null
            if (ok) { alterado = false; diferente = false; miniatura(); aviso("Salvo") }
            aoTerminar(ok)
        }
    }

    fun salvarCopia(destino: Uri, aoTerminar: () -> Unit = {}) {
        if (doc == null) return
        escopo.launch {
            ocupado = "Salvando"
            val r = runCatching {
                fixarSolta()
                val tmp = gerarTemporario()
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(destino, "wt")!!.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                }
            }
            ocupado = null
            if (r.isSuccess) { if (ehPdf) alterado = false; aviso("Cópia salva") } else aviso("Não foi possível salvar a cópia.")
            aoTerminar()
        }
    }

    fun compartilhar() {
        if (doc == null) return
        escopo.launch {
            ocupado = "Preparando"
            val f = runCatching {
                fixarSolta()
                // Vai o que está na tela; sem mudanças, o arquivo como veio
                if (alterado || diferente) gerarTemporario()
                else withContext(Dispatchers.IO) {
                    val pasta = File(ctx.cacheDir, "compartilhar").apply { mkdirs() }
                    val dest = File(pasta, Arquivos.nomeLimpo(nome))
                    original!!.copyTo(dest, overwrite = true)
                }
            }.getOrNull()
            ocupado = null
            if (f == null) { aviso("Não foi possível preparar o arquivo."); return@launch }
            val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", f)
            val i = Intent(Intent.ACTION_SEND).apply {
                type = Tipo.mime(f.name)
                putExtra(Intent.EXTRA_STREAM, u)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Prepara um PDF do que está na tela, sem senha, que o serviço de impressão não saberia abrir. */
    fun prepararImpressao(aoTerminar: (File) -> Unit) {
        val d = doc ?: return
        escopo.launch {
            ocupado = "Preparando"
            val f = runCatching {
                fixarSolta()
                val pasta = withContext(Dispatchers.IO) { File(ctx.cacheDir, "ferramentas").apply { mkdirs() } }
                File(pasta, "imprimir_${System.nanoTime()}.pdf").also { if (d.ehPdf) d.salvarEm(it, semSenha = true) else d.converterParaPdf(it) }
            }.getOrNull()
            ocupado = null
            if (f == null) aviso("Não foi possível preparar o arquivo.") else aoTerminar(f)
        }
    }

    fun copiarTexto(pagina: Int, aoTexto: (String) -> Unit) {
        val d = doc ?: return
        escopo.launch { aoTexto(d.textoPagina(pagina)) }
    }

    var aviso: (String) -> Unit = {}

    fun fechar() { doc?.fechar() }

    companion object { const val PROPORCAO_ASSINATURA = 0.4f }
}
