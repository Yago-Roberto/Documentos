// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.docs.yrrc.data.Fixados
import com.docs.yrrc.data.Recentes
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.Miniaturas
import com.docs.yrrc.widget.Aparencia
import com.docs.yrrc.widget.Atalho
import com.docs.yrrc.widget.ConfigurarWidget
import com.docs.yrrc.widget.CorWidget
import com.docs.yrrc.widget.WidgetAtalhos
import com.docs.yrrc.widget.WidgetFixados
import com.docs.yrrc.widget.WidgetScanner
import com.docs.yrrc.widget.Widgets
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Põe os widgets numa tela inicial de teste, em cada tamanho, e toca neles. */
@RunWith(AndroidJUnit4::class)
class WidgetTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private lateinit var host: AppWidgetHost
    private lateinit var tela: ActivityScenario<MainActivity>
    private lateinit var palco: FrameLayout
    private lateinit var vista: AppWidgetHostView
    private lateinit var arquivos: List<Uri>
    private var id = 0

    private fun <T> main(f: () -> T): T { var r: Result<T>? = null; inst.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }

    private fun espera(msg: String, cond: () -> Boolean) {
        val fim = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < fim) { if (main(cond)) return; Thread.sleep(150) }
        if (::vista.isInitialized && main { vista.width > 0 }) print("falhou")
        error("Esperei demais: $msg. Na tela: ${main { if (::vista.isInitialized) textos().map { it.text } else null }}")
    }

    private fun limpar() = runBlocking { Fixados.desafixar(ctx, Recentes(ctx).fixadosAgora().map { it.uri }) }

    @Before fun prepara() {
        limpar()
        val d = File(ctx.filesDir, "teste_widget").apply { mkdirs() }
        arquivos = listOf(
            Amostras.pdf(File(d, "Contrato de locação.pdf"), 2, "Contrato de locação"),
            Amostras.pdf(File(d, "Boletim de sondagem do terreno da obra.pdf"), 3),
            Amostras.jpg(File(d, "Planta baixa.jpg"), 900, 700, Color.rgb(60, 110, 190)),
            Amostras.texto(File(d, "Notas da obra.txt")),
            Amostras.pdf(File(d, "Orçamento.pdf"), 1, "Orçamento"),
        ).map { Uri.fromFile(it) }
        arquivos.forEach { Miniaturas.arquivo(ctx, it).delete() }
        tela = ActivityScenario.launch(MainActivity::class.java)
        main { host = AppWidgetHost(ctx, 77); host.startListening() }
    }

    @After fun arruma() {
        main { host.deleteHost(); host.stopListening() }
        limpar(); tela.close()
    }

    /** O widget vai para a janela da tela, que é onde a lista cria as linhas dela. */
    private fun poe(c: Class<*>) {
        inst.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.BIND_APPWIDGET)
        main {
            id = host.allocateAppWidgetId()
            val m = AppWidgetManager.getInstance(ctx)
            assertTrue(m.bindAppWidgetIdIfAllowed(id, ComponentName(ctx, c)))
            vista = host.createView(ctx, id, m.getAppWidgetInfo(id))
        }
        inst.uiAutomation.dropShellPermissionIdentity()
        tela.onActivity { a ->
            palco = FrameLayout(a).apply { addView(vista) }
            a.addContentView(palco, ViewGroup.LayoutParams(-1, -1))
        }
    }

    private fun tamanho(w: Float, h: Float) = main {
        val d = ctx.resources.displayMetrics.density
        vista.setPadding(0, 0, 0, 0)
        vista.updateAppWidgetSize(Bundle(), listOf(SizeF(w, h)))
        vista.layoutParams = FrameLayout.LayoutParams((w * d).toInt(), (h * d).toInt()).apply { topMargin = (100 * d).toInt() }
    }

    private fun aparencia(c: Class<*>, a: Aparencia) { Aparencia.guardar(ctx, id, a); runBlocking { Widgets.desenhar(ctx, c) }; Thread.sleep(1500) }

    private fun textos(v: View = vista): List<TextView> = when {
        !v.isShown -> emptyList()
        v is TextView -> listOf(v)
        v is ViewGroup -> (0 until v.childCount).flatMap { textos(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun visiveis(id: Int, v: View = vista): List<View> = (if (v.id == id && v.isShown) listOf(v) else emptyList()) +
        ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { visiveis(id, g.getChildAt(it)) } } ?: emptyList())

    /** Botões e nomes inteiros dentro do widget e fundo translúcido, de onde a tela inicial da Samsung tira o desfoque. */
    private fun confere(nome: String) = main {
        val lista = visiveis(R.id.arquivos).firstOrNull()
        for (v in textos() + visiveis(R.id.escanear) + visiveis(R.id.galeria) + visiveis(R.id.botao) + visiveis(R.id.fixar)) {
            // As linhas da lista rolam, então podem passar da borda
            if (lista != null && generateSequence(v.parent) { it.parent }.any { it === lista }) continue
            val r = Rect(); v.getDrawingRect(r); vista.offsetDescendantRectToMyCoords(v, r)
            assertTrue("cortado em $nome: $r de ${vista.width}x${vista.height}", r.left >= 0 && r.top >= 0 && r.right <= vista.width && r.bottom <= vista.height)
        }
        val tinta = vista.findViewById<View>(android.R.id.background).backgroundTintList!!.defaultColor ushr 24
        assertTrue("tinta $tinta", tinta in 1..254)
    }

    private fun print(nome: String) = main {
        val b = Bitmap.createBitmap(vista.width, vista.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, b.width.toFloat(), b.height.toFloat(), intArrayOf(0xFF2B2E7A.toInt(), 0xFFE0568F.toInt(), 0xFFF2B263.toInt()), null, Shader.TileMode.CLAMP) })
        vista.draw(c)
        val pasta = File(ctx.getExternalFilesDir(null), "prints").apply { mkdirs() }
        File(pasta, "widget_$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Todos os [casos] nas duas cores; [pronto] diz quando o desenho certo daquele tamanho chegou. */
    private fun percorre(c: Class<*>, base: Aparencia, sufixo: String, casos: List<Triple<String, Pair<Float, Float>, () -> Boolean>>) {
        for (cor in listOf(CorWidget.Claro, CorWidget.Escuro)) {
            aparencia(c, base.copy(cor = cor))
            for ((nome, t, pronto) in casos) {
                tamanho(t.first, t.second)
                val n = "${nome}_$sufixo${cor.name.lowercase()}"
                espera(n) { !vista.isLayoutRequested && vista.width > 0 && pronto() }
                Thread.sleep(400); confere(n); print(n)
            }
        }
    }

    private fun naTela(msg: String, f: (Tela?) -> Boolean) {
        val fim = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < fim) { var ok = false; tela.onActivity { ok = f(it.vm.pilha.lastOrNull()) }; if (ok) return; Thread.sleep(200) }
        error("Não abriu: $msg")
    }

    private fun toca(r: Rect) {
        val t = SystemClock.uptimeMillis()
        for ((k, acao) in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).withIndex())
            inst.uiAutomation.injectInputEvent(MotionEvent.obtain(t, t + 60L * k, acao, r.exactCenterX(), r.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, true)
    }

    /** Espera o texto ou a descrição aparecer na tela e toca nele. */
    private fun toca(alvo: String) {
        fun acha(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? = n?.let {
            if (it.isVisibleToUser && (it.text?.toString() == alvo || it.contentDescription?.toString() == alvo)) it else (0 until it.childCount).firstNotNullOfOrNull { k -> acha(it.getChild(k)) }
        }
        val fim = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < fim) {
            acha(inst.uiAutomation.rootInActiveWindow)?.let { n -> toca(Rect().also(n::getBoundsInScreen)); Thread.sleep(1200); return }
            Thread.sleep(300)
        }
        foto("falhou"); error("Não achei na tela: $alvo")
    }

    private fun foto(nome: String) {
        val pasta = File(ctx.getExternalFilesDir(null), "prints").apply { mkdirs() }
        File(pasta, "tela_$nome.png").outputStream().use { inst.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun configurar(nome: String, passos: () -> Unit): Aparencia {
        ActivityScenario.launchActivityForResult<ConfigurarWidget>(Intent(ctx, ConfigurarWidget::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)).use { c ->
            Thread.sleep(3000); passos(); Thread.sleep(3000); foto("config_$nome")
            toca("Salvar")
            assertEquals(Activity.RESULT_OK, c.result.resultCode)
        }
        return Aparencia.de(ctx, id)
    }

    @Test fun telaDeAparencia() {
        runBlocking { Fixados.fixar(ctx, arquivos) }
        espera("miniaturas") { arquivos.count { Miniaturas.arquivo(ctx, it).exists() } == 4 }
        poe(WidgetFixados::class.java); tamanho(304f, 156f)
        val f = configurar("fixados") {
            foto("config_fixados_lista")
            toca("Mostrar arquivos em"); toca("Miniaturas"); toca("Cores"); toca("Escuro")
            toca("Arquivo no tamanho 2x2"); toca("Planta baixa.jpg")
        }
        assertEquals(Aparencia(CorWidget.Escuro, 1, true, arquivos[2].toString()), f)
        espera("grade na tela inicial") { visiveis(R.id.arquivos).firstOrNull() is GridView }
        main { palco.removeAllViews() }
        poe(WidgetAtalhos::class.java)
        val a = configurar("ferramentas") { toca("Tirar Escanear"); toca("Descer Pesquisar") }
        assertEquals(Atalho.PADRAO.drop(1).toMutableList().apply { add(1, removeAt(0)) }, a.atalhos)
        main { palco.removeAllViews() }
        poe(WidgetScanner::class.java)
        assertEquals(Aparencia(), configurar("scanner") {})
    }

    @Test fun scanner() {
        poe(WidgetScanner::class.java)
        fun tem(vararg i: Int, nao: Int = 0): () -> Boolean = { i.all { visiveis(it).isNotEmpty() } && (nao == 0 || visiveis(nao).isEmpty()) }
        percorre(WidgetScanner::class.java, Aparencia(), "", listOf(
            Triple("scanner1x1", 55f to 63f, tem(R.id.escanear, nao = R.id.titulo)),
            Triple("scanner2x1", 138f to 63f, tem(R.id.escanear, R.id.titulo, nao = R.id.galeria)),
            Triple("scanner2x2", 138f to 156f, tem(R.id.escanear, R.id.titulo, R.id.galeria)),
        ))
        main { visiveis(R.id.escanear).first().performClick() }
        naTela("câmera") { it is Tela.Scanner && !it.galeria }
    }

    @Test fun ferramentas() {
        poe(WidgetAtalhos::class.java)
        fun botoes(n: Int, nomes: Boolean): () -> Boolean = { visiveis(R.id.botao).size == n && visiveis(R.id.nome).size == if (nomes) n else 0 }
        percorre(WidgetAtalhos::class.java, Aparencia(), "", listOf(
            Triple("ferramentas2x1", 138f to 63f, botoes(2, false)), Triple("ferramentas4x1", 304f to 63f, botoes(5, false)),
            Triple("ferramentas2x2", 138f to 156f, botoes(4, false)), Triple("ferramentas3x2", 221f to 156f, botoes(6, true)),
            Triple("ferramentas4x2", 304f to 156f, botoes(8, true)),
        ))
        // A ordem escolhida é a que aparece
        aparencia(WidgetAtalhos::class.java, Aparencia(atalhos = listOf(Atalho.ORGANIZAR, Atalho.JUNTAR, Atalho.BUSCAR)))
        espera("três escolhidas") { visiveis(R.id.botao).map { it.contentDescription.toString() } == listOf(Atalho.ORGANIZAR.titulo, Atalho.JUNTAR.titulo, Atalho.BUSCAR.titulo) }
        main { visiveis(R.id.botao)[1].performClick() }
        naTela("juntar") { it == Tela.Ferr(Ferramenta.JUNTAR) }
        main { visiveis(R.id.botao)[2].performClick() }
        naTela("busca") { it == Tela.Pesquisa }
    }

    @Test fun fixados() {
        poe(WidgetFixados::class.java); tamanho(304f, 156f)
        espera("vazio") { textos().any { it.text.startsWith("Toque em +") } }
        print("fixados_vazio")
        assertEquals(5, runBlocking { Fixados.fixar(ctx, arquivos) })
        // Fixar também desenha as miniaturas, menos a do texto
        espera("miniaturas") { arquivos.count { Miniaturas.arquivo(ctx, it).exists() } == 4 }
        fun linhas(min: Int): () -> Boolean = {
            visiveis(R.id.nome).size >= min && visiveis(R.id.miniatura).take(min).all { (it as ImageView).drawable != null }
        }
        val um = { visiveis(R.id.arquivos).isEmpty() && textos().any { it.text == "Contrato de locação" } }
        percorre(WidgetFixados::class.java, Aparencia(), "lista_", listOf(
            Triple("fixados4x2", 304f to 156f, linhas(2)), Triple("fixados4x3", 304f to 249f, linhas(3)), Triple("fixados2x2", 138f to 156f, um),
        ))
        percorre(WidgetFixados::class.java, Aparencia(miniaturas = true), "grade_", listOf(
            Triple("fixados4x2", 304f to 156f, linhas(3)), Triple("fixados4x3", 304f to 249f, linhas(3)), Triple("fixados2x3", 138f to 249f, linhas(2)),
        ))
        aparencia(WidgetFixados::class.java, Aparencia()); tamanho(304f, 341f)
        espera("lista inteira") { visiveis(R.id.nome).size == 5 }
        // Toque de verdade: numa lista, quem responde é ela e não a linha
        main { Rect().also { (visiveis(R.id.arquivos).first() as AbsListView).getChildAt(1).run { val xy = IntArray(2); getLocationOnScreen(xy); it.set(xy[0], xy[1], xy[0] + width, xy[1] + height) } } }.let(::toca)
        naTela("arquivo fixado") { it is Tela.Leitor && it.uri == arquivos[1] }
        runBlocking { Fixados.desafixar(ctx, listOf(arquivos[0].toString())) }
        espera("desafixado") { visiveis(R.id.nome).size == 4 && textos().none { it.text == "Contrato de locação.pdf" } }
    }

    /** Sem acesso que dure, o arquivo sumiria do widget depois; o app recusa em vez de fixar algo que não abre. */
    @Test fun recusaArquivoSemAcesso() {
        assertEquals(0, runBlocking { Fixados.fixar(ctx, listOf(Uri.parse("content://outro.app/arquivo.pdf"))) })
        assertFalse(runBlocking { Recentes(ctx).fixadosAgora() }.any())
    }
}
