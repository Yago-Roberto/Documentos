// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.widget

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.SizeF
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.docs.yrrc.ui.common.BarraNiveis
import com.docs.yrrc.ui.common.Bolinha
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.Divisoria
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.LinhaEscolha
import com.docs.yrrc.ui.common.RotuloSecao
import com.docs.yrrc.ui.theme.DocTheme
import kotlinx.coroutines.launch

/** Aparência e conteúdo de um widget, com uma amostra do resultado. Serve aos três. */
class ConfigurarWidget : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val resposta = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, resposta)
        val qual = when (AppWidgetManager.getInstance(this)?.getAppWidgetInfo(id)?.provider?.className) {
            WidgetFixados::class.java.name -> WidgetFixados::class.java
            WidgetScanner::class.java.name -> WidgetScanner::class.java
            WidgetAtalhos::class.java.name -> WidgetAtalhos::class.java
            else -> { finish(); return }
        }
        setContent {
            DocTheme {
                TelaAparencia(id, qual, Aparencia.de(this, id), aoCancelar = ::finish) { a ->
                    Aparencia.guardar(this, id, a)
                    setResult(RESULT_OK, resposta)
                    lifecycleScope.launch { Widgets.desenhar(applicationContext, qual); finish() }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }
}

@Composable
private fun TelaAparencia(id: Int, qual: Class<*>, inicial: Aparencia, aoCancelar: () -> Unit, aoSalvar: (Aparencia) -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var a by remember { mutableStateOf(inicial) }
    val fixados by produceState<List<Widgets.Fixado>?>(null) { value = if (qual == WidgetFixados::class.java) Widgets.fixados(ctx) else emptyList() }
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 24.dp, bottom = 120.dp)) {
            Text("Aparência do widget", Modifier.padding(start = 28.dp, end = 28.dp, bottom = 16.dp), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            Amostra(id, qual, a, fixados)
            Spacer(Modifier.height(20.dp))
            Cartao {
                Column {
                    Text("Opacidade", Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp), fontSize = 18.sp, color = cs.onBackground)
                    Row(Modifier.padding(start = 22.dp, end = 34.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Xadrez()
                        Spacer(Modifier.width(20.dp))
                        BarraNiveis(a.nivel, Aparencia.NIVEIS.size, { a = a.copy(nivel = it) }, "Opacidade", Aparencia.NIVEIS[a.nivel], Modifier.weight(1f))
                    }
                    Divisoria(18.dp)
                    LinhaEscolha("Cores", CorWidget.entries.map { it to it.rotulo }, a.cor) { a = a.copy(cor = it) }
                }
            }
            val l = fixados
            if (qual == WidgetFixados::class.java && l != null) {
                Spacer(Modifier.height(16.dp))
                Cartao {
                    Column {
                        LinhaEscolha("Mostrar arquivos em", listOf(false to "Lista", true to "Miniaturas"), a.miniaturas) { a = a.copy(miniaturas = it) }
                        if (l.isNotEmpty()) {
                            Divisoria(18.dp)
                            LinhaEscolha("Arquivo no tamanho 2x2", listOf<Pair<String?, String>>(null to "Primeiro da lista") + l.map { it.r.uri to it.r.nome }, a.unico) { a = a.copy(unico = it) }
                        }
                    }
                }
            }
            if (qual == WidgetAtalhos::class.java) EscolherAtalhos(a.atalhos) { a = a.copy(atalhos = it) }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp)
                .shadow(8.dp, RoundedCornerShape(50)).background(cs.surfaceContainerLowest, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(aoCancelar) { Text("Cancelar", fontSize = 17.sp, color = cs.onBackground) }
            Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(20.dp).background(cs.outlineVariant))
            TextButton({ aoSalvar(a) }) { Text("Salvar", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground) }
        }
    }
}

/** As ferramentas do widget, na ordem em que aparecem nele, e as que ficaram de fora. */
@Composable
private fun EscolherAtalhos(l: List<Atalho>, aoMudar: (List<Atalho>) -> Unit) {
    val cs = MaterialTheme.colorScheme
    @Composable
    fun Item(t: Atalho, primeiro: Boolean, fim: @Composable () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Bolinha(if (primeiro) cs.primary else cs.primaryContainer, if (primeiro) cs.onPrimary else cs.onPrimaryContainer, 38.dp, glyph = t.g)
            Text(t.titulo, Modifier.weight(1f).padding(horizontal = 14.dp), fontSize = 17.sp, color = cs.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            fim()
        }
    }
    RotuloSecao("No widget")
    Cartao {
        Column(Modifier.padding(vertical = 4.dp)) {
            l.forEachIndexed { i, t ->
                if (i > 0) Divisoria()
                Item(t, i == 0) {
                    fun trocar(para: Int) = aoMudar(l.toMutableList().apply { add(para, removeAt(i)) })
                    val apagado = cs.onBackground.copy(alpha = 0.3f)
                    BotaoIcone(G.ChevronUp, { if (i > 0) trocar(i - 1) }, tamanho = 38.dp, tint = if (i > 0) cs.onBackground else apagado, descricao = "Subir ${t.titulo}")
                    BotaoIcone(G.ChevronDown, { if (i < l.lastIndex) trocar(i + 1) }, tamanho = 38.dp, tint = if (i < l.lastIndex) cs.onBackground else apagado, descricao = "Descer ${t.titulo}")
                    BotaoIcone(G.Close, { if (l.size > 1) aoMudar(l - t) }, tamanho = 38.dp, tint = if (l.size > 1) cs.onBackground else apagado, descricao = "Tirar ${t.titulo}")
                }
            }
        }
    }
    Text("A barra 4x1 mostra as cinco primeiras. Aumente o widget para ver até ${Atalho.MAXIMO}, com os nomes.",
        Modifier.padding(horizontal = 28.dp, vertical = 10.dp), fontSize = 13.sp, color = cs.onSurfaceVariant)
    val fora = Atalho.entries - l.toSet()
    if (fora.isEmpty()) return
    RotuloSecao("Outras ferramentas")
    val cheio = l.size >= Atalho.MAXIMO
    Cartao {
        Column(Modifier.padding(vertical = 4.dp)) {
            fora.forEachIndexed { i, t ->
                if (i > 0) Divisoria()
                Item(t, false) {
                    BotaoIcone(G.Plus, { if (!cheio) aoMudar(l + t) }, tamanho = 38.dp, tint = if (cheio) cs.onBackground.copy(alpha = 0.3f) else cs.onBackground, descricao = "Pôr ${t.titulo}")
                }
            }
        }
    }
    if (cheio) Text("Tire uma do widget para pôr outra.", Modifier.padding(horizontal = 28.dp, vertical = 10.dp), fontSize = 13.sp, color = cs.onSurfaceVariant)
}

/** Bolinha quadriculada, o sinal de transparência da One UI. */
@Composable
private fun Xadrez() {
    val cs = MaterialTheme.colorScheme
    Canvas(Modifier.size(22.dp).clip(CircleShape)) {
        drawRect(cs.onBackground.copy(alpha = 0.16f))
        val l = size.width / 5
        for (i in 0 until 5) for (k in 0 until 5) if ((i + k) % 2 == 0) drawRect(cs.onBackground.copy(alpha = 0.3f), Offset(i * l, k * l), Size(l, l))
        drawCircle(cs.onBackground.copy(alpha = 0.45f), size.width / 2 - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
    }
}

/** O widget de verdade sobre um fundo colorido, já que o papel de parede da pessoa exigiria outra permissão. */
@Composable
private fun Amostra(id: Int, qual: Class<*>, a: Aparencia, fixados: List<Widgets.Fixado>?) {
    val ctx = LocalContext.current
    val config = LocalConfiguration.current
    val (w, h) = when (qual) { WidgetScanner::class.java -> 150 to 156; WidgetAtalhos::class.java -> 304 to 64; else -> 304 to 156 }
    Box(
        Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(if (h < 100) 140.dp else 210.dp).clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B2E7A), Color(0xFF7D2BE6), Color(0xFFE0568F), Color(0xFFF2B263)))),
        contentAlignment = Alignment.Center,
    ) {
        val l = fixados ?: return@Box
        AndroidView(::FrameLayout, Modifier.size(w.dp, h.dp)) { q ->
            q.removeAllViews()
            // A lista de arquivos só funciona dentro de uma vista de widget
            q.addView(AppWidgetHostView(ctx.createConfigurationContext(config)).apply {
                setAppWidget(id, AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id))
                setPadding(0, 0, 0, 0)
                updateAppWidgetSize(Bundle(), listOf(SizeF(w.toFloat(), h.toFloat())))
                updateAppWidget(Widgets.vista(ctx, qual, a, l))
            })
        }
        // Só mostra: os botões da amostra não respondem
        Box(Modifier.size(w.dp, h.dp).clickable(interactionSource = null, indication = null) {})
    }
}
