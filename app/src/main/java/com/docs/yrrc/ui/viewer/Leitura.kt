// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.viewer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.LocalVidro
import com.docs.yrrc.ui.common.fonteVidro
import com.docs.yrrc.ui.common.sombraDoTopo
import com.docs.yrrc.ui.common.vidro
import dev.chrisbanes.haze.rememberHazeState
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Junta as linhas de uma página em trechos para ler. A linha em branco e a tabulação entre colunas viram espaço ou trecho novo. */
internal fun trechos(texto: String): List<String> = texto.lines().map { it.replace('\t', ' ').trim() }.filter { it.isNotEmpty() }

/** O motor de voz recusa textos longos: cada parte acaba num fim de frase ou, sem ele, num espaço. */
internal fun partesParaFalar(t: String, max: Int): List<String> {
    val r = mutableListOf<String>()
    var resto = t.trim()
    while (resto.length > max) {
        val janela = resto.substring(0, max)
        val corte = Regex("[.!?;:]\\s").findAll(janela).lastOrNull()?.let { it.range.first + 1 } ?: janela.lastIndexOf(' ').takeIf { it > 0 } ?: max
        r += resto.substring(0, corte).trim()
        resto = resto.substring(corte).trim()
    }
    if (resto.isNotEmpty()) r += resto
    return r
}

/** Lê os trechos em voz alta, um depois do outro, com as vozes do Android. O texto não sai do aparelho: só valem vozes sem internet. */
private class Voz(ctx: Context, private val escopo: CoroutineScope, private val total: Int, private val texto: suspend (Int) -> List<String>,
                  private val aviso: (String) -> Unit) {
    /** Página e trecho que estão sendo lidos. */
    var onde by mutableStateOf<Pair<Int, Int>?>(null); private set
    var falando by mutableStateOf(false); private set

    private var pronta = false
    private var falhou = false
    private var espera: Pair<Int, Int>? = null
    private var preparo: Job? = null
    // Falas de antes de parar ou de pular ainda avisam que acabaram: só vale o aviso da última rodada
    private var rodada = 0
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val atributos = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(atributos)
        .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) escopo.launch { pausar() } }.build()
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { r -> escopo.launch { ligar(r == TextToSpeech.SUCCESS) } }

    private fun ligar(ok: Boolean) {
        val voz = if (!ok) null else runCatching {
            val l = tts.voices.orEmpty().filter { !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
            val daqui = Locale.getDefault()
            // A língua do aparelho, com o país se houver; depois, português
            l.filter { it.locale.language == daqui.language }.maxByOrNull { (if (it.locale.country == daqui.country) 1000 else 0) + it.quality }
                ?: l.filter { it.locale.language in listOf("pt", "por") }.maxByOrNull { it.quality }
        }.getOrNull()
        if (voz == null) {
            falhou = true; falando = false
            if (espera != null) aviso("Este aparelho não tem uma voz instalada para ler sem internet. Instale em Configurações, Conversão de texto em voz.")
            espera = null
            return
        }
        tts.voice = voz
        tts.setAudioAttributes(atributos)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) { escopo.launch { acabou(id) } }
            @Deprecated("Exigido pela classe") override fun onError(id: String) { escopo.launch { erro(id) } }
            override fun onError(id: String, codigo: Int) { escopo.launch { erro(id) } }
        })
        tts.setSpeechRate(ritmo)
        pronta = true
        espera?.let { (p, t) -> espera = null; falar(p, t) }
    }

    private fun erro(id: String) { if (id.startsWith("$rodada/")) { pausar(); aviso("A voz do aparelho parou.") } }

    private fun acabou(id: String) {
        // Só a última parte do trecho leva ao próximo
        if (id != "$rodada/fim") return
        val (p, t) = onde ?: return
        falar(p, t + 1)
    }

    /** Lê a partir do [trecho] da [pagina]. Passou do último, segue para a página seguinte que tenha texto. */
    fun falar(pagina: Int, trecho: Int) {
        if (falhou) return aviso("Este aparelho não tem uma voz instalada para ler sem internet. Instale em Configurações, Conversão de texto em voz.")
        falando = true
        if (!pronta) { espera = pagina to trecho; onde = espera; return }
        val r = ++rodada
        tts.stop()
        preparo?.cancel()
        preparo = escopo.launch {
            var p = pagina; var t = trecho
            var l = texto(p)
            while (t > l.lastIndex) {
                if (++p >= total) { parar(); return@launch }
                t = 0; l = texto(p)
            }
            if (audio.requestAudioFocus(foco) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) return@launch pausar()
            onde = p to t
            val partes = partesParaFalar(l[t], TextToSpeech.getMaxSpeechInputLength() - 100)
            partes.forEachIndexed { i, s ->
                if (tts.speak(s, TextToSpeech.QUEUE_ADD, null, if (i == partes.lastIndex) "$r/fim" else "$r/$i") == TextToSpeech.ERROR) return@launch erro("$r/")
            }
        }
    }

    fun continuar(pagina: Int) = onde.let { if (it == null) falar(pagina, 0) else falar(it.first, it.second) }

    fun pausar() { rodada++; preparo?.cancel(); espera = null; falando = false; runCatching { tts.stop() }; audio.abandonAudioFocusRequest(foco) }

    private fun parar() { pausar(); onde = null }

    private var ritmo = 1f
    fun velocidade(v: Float) { ritmo = v; if (pronta) runCatching { tts.setSpeechRate(v) }; if (falando) onde?.let { falar(it.first, it.second) } }

    fun fechar() { pausar(); runCatching { tts.shutdown() } }
}

private val letras = listOf(14, 16, 18, 21, 25, 30)
private val velocidades = listOf(0.8f to "0,8×", 1f to "1×", 1.25f to "1,25×", 1.5f to "1,5×", 2f to "2×")

/**
 * O documento em texto corrido, ajustado à largura da tela, para ler sem mexer no zoom ou para ouvir. [aoFechar] recebe a
 * página em que a leitura parou.
 */
@Composable
fun Leitura(e: EstadoLeitor, inicio: Int, aoFechar: (Int) -> Unit) {
    val doc = e.doc ?: return
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val lista = rememberLazyListState(inicio)
    val paginas = remember { mutableStateMapOf<Int, List<String>>() }
    suspend fun ler(i: Int): List<String> = paginas[i] ?: runCatching { doc.letras(i).let { trechos(it.texto(0, it.letras.size)) } }.getOrDefault(emptyList()).also { paginas[i] = it }
    val voz = remember { Voz(ctx, escopo, e.total, ::ler) { e.aviso(it) } }
    DisposableEffect(voz) { onDispose { voz.fechar() } }
    var letra by rememberSaveable { mutableIntStateOf(2) }
    var vel by rememberSaveable { mutableIntStateOf(1) }
    val atual by remember { derivedStateOf { lista.firstVisibleItemIndex } }
    BackHandler { aoFechar(atual) }

    // A página lida em voz alta vem para a tela
    LaunchedEffect(voz.onde?.first) {
        val p = voz.onde?.first ?: return@LaunchedEffect
        if (lista.layoutInfo.visibleItemsInfo.none { it.index == p }) lista.animateScrollToItem(p)
    }

    val haze = rememberHazeState()
    CompositionLocalProvider(LocalVidro provides haze) {
        Box(Modifier.fillMaxSize().background(cs.background).clickable(interactionSource = null, indication = null) {}) {
            LazyColumn(
                Modifier.fillMaxSize().fonteVidro(), lista, PaddingValues(top = 116.dp, bottom = 150.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(e.total, key = { it }) { i ->
                    LaunchedEffect(i) { ler(i) }
                    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 24.dp)) {
                        val l = paginas[i]
                        if (i > 0) Text("Página ${i + 1}", Modifier.padding(top = 20.dp, bottom = 10.dp), fontSize = 13.sp, color = cs.onSurfaceVariant)
                        if (l == null) Spacer(Modifier.height(400.dp)) // segura o lugar até o texto chegar
                        else if (l.isEmpty()) Text(
                            if (e.ehPdf) "Esta página não tem texto. Use Reconhecer texto no menu." else "Esta página não tem texto.",
                            Modifier.padding(vertical = 12.dp), fontSize = 15.sp, color = cs.onSurfaceVariant,
                        )
                        l?.forEachIndexed { k, t ->
                            val lido = voz.onde == i to k
                            val lugar = remember { BringIntoViewRequester() }
                            LaunchedEffect(lido) { if (lido) lugar.bringIntoView() }
                            Text(
                                t,
                                Modifier.fillMaxWidth().bringIntoViewRequester(lugar).clip(RoundedCornerShape(12.dp))
                                    .background(if (lido) cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                                    // Com a voz ligada, tocar num trecho faz ela ir para lá
                                    .clickable(enabled = voz.onde != null, onClickLabel = "Ouvir daqui") { voz.falar(i, k) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                fontSize = letras[letra].sp, lineHeight = (letras[letra] * 1.5f).sp, color = if (lido) cs.onPrimaryContainer else cs.onBackground,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().sombraDoTopo(0.78f, 0.96f).statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoIcone(G.Back, { aoFechar(atual) }, Modifier.vidro(CircleShape))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(e.nome, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground)
                    Text("Página ${atual + 1} de ${e.total}", fontSize = 12.5.sp, color = cs.onSurfaceVariant)
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp).vidro(RoundedCornerShape(33.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Texto("A−", "Letra menor", letra > 0, 18) { letra-- }
                Texto("A+", "Letra maior", letra < letras.lastIndex, 22) { letra++ }
                Spacer(Modifier.width(8.dp))
                BotaoIcone(if (voz.falando) G.Pause else G.Play, { if (voz.falando) voz.pausar() else voz.continuar(atual) }, tint = cs.primary)
                Spacer(Modifier.width(8.dp))
                Texto(velocidades[vel].second, "Velocidade da voz, ${velocidades[vel].second}", true, 17) {
                    vel = (vel + 1) % velocidades.size; voz.velocidade(velocidades[vel].first)
                }
            }
        }
    }
}

@Composable
private fun Texto(t: String, descricao: String, ativo: Boolean, tamanho: Int, aoTocar: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.width(56.dp).height(48.dp).clip(CircleShape).clickable(enabled = ativo, onClickLabel = descricao, onClick = aoTocar)
            .clearAndSetSemantics { contentDescription = descricao; role = Role.Button; onClick { if (ativo) aoTocar(); ativo } },
        contentAlignment = Alignment.Center,
    ) { Text(t, fontSize = tamanho.sp, color = if (ativo) cs.onBackground else cs.outline) }
}
