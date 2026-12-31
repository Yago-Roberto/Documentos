// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.ModoLeitor
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.theme.DocTheme
import com.docs.yrrc.ui.tools.CompararVersoes
import com.docs.yrrc.ui.tools.Escolhido
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Abre os menus e os diálogos de vidro sobre várias telas, nos dois temas e em telas de vários tamanhos, e tira prints. */
@RunWith(AndroidJUnit4::class)
class VidroTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = inst.targetContext

    private fun shell(cmd: String) { inst.uiAutomation.executeShellCommand(cmd).close(); Thread.sleep(1200) }

    /** Guarda a tela como ela está, para dar para ver por que o teste parou. */
    private fun falhar(motivo: String): Nothing { guardar("falha_vidro"); throw AssertionError(motivo) }

    private fun esperar(t: String, ms: Long = 60_000) {
        val fim = System.currentTimeMillis() + ms
        while (achar(inst.uiAutomation.rootInActiveWindow, t) == null) {
            if (System.currentTimeMillis() > fim) falhar("Não apareceu \"$t\" na tela")
            Thread.sleep(400)
        }
    }

    /** Fotografa quando [t] já estiver na tela, com um tempo para o desenho acabar em aparelhos lentos. */
    private fun print(nome: String, t: String): Bitmap? {
        esperar(t)
        Thread.sleep(3000)
        return guardar(nome)
    }

    private fun guardar(nome: String): Bitmap? {
        val b = inst.uiAutomation.takeScreenshot() ?: return null
        val pasta = File(ctx.getExternalFilesDir(null), "prints").apply { mkdirs() }
        File(pasta, "$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b.copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun achar(n: AccessibilityNodeInfo?, t: String): AccessibilityNodeInfo? {
        n ?: return null
        if (n.contentDescription?.toString() == t || n.text?.toString() == t) return n
        for (i in 0 until n.childCount) achar(n.getChild(i), t)?.let { return it }
        return null
    }

    /** Rola a lista da tela uma página para baixo. */
    private fun rolar() {
        fun lista(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            n ?: return null
            if (AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN in n.actionList) return n
            for (i in 0 until n.childCount) lista(n.getChild(i))?.let { return it }
            return null
        }
        lista(inst.uiAutomation.rootInActiveWindow)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        Thread.sleep(1500)
    }

    /** Toca no botão ou no item com este nome, na janela que estiver na frente. */
    private fun tocar(t: String) {
        repeat(80) {
            var n = achar(inst.uiAutomation.rootInActiveWindow, t)
            while (n != null && !n.isClickable) n = n.parent
            if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { Thread.sleep(900); return }
            Thread.sleep(500)
        }
        falhar("Não achei \"$t\" na tela")
    }

    /** As telas das funções que escrevem e limpam, a leitura em texto e a grade de páginas. */
    @Test fun funcoes() {
        val pasta = File(ctx.cacheDir, "compartilhar").apply { mkdirs() }
        val u: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", Amostras.pdf(File(pasta, "Relatório.pdf"), 3))
        val ver = Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf").setClassName(ctx, MainActivity::class.java.name)
        val cena = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java))
        fun abrir(f: Ferramenta) = cena.onActivity { a -> a.vm.pilha.retainAll(listOf(Tela.Inicio)); a.vm.ir(Tela.Ferr(f, u, "Relatório.pdf")) }
        try {
            cena.onActivity { it.vm.pilha.retainAll(listOf(Tela.Inicio)); it.vm.aba.value = 1 }
            esperar("Juntar"); rolar(); rolar()
            print("funcoes_lista", "Comparar versões")
            abrir(Ferramenta.MARCA); print("funcoes_marca", "Prévia da página")
            abrir(Ferramenta.CABECALHO); print("funcoes_cabecalho", "Prévia da página")
            abrir(Ferramenta.LIMPAR); tocar("Limpar"); print("funcoes_limpar", "Salvar cópia limpa")
            abrir(Ferramenta.ORGANIZAR); tocar("Página 1, na posição 1"); tocar("Duplicar"); tocar("Inserir página em branco")
            print("funcoes_organizar", "Página em branco, na posição 3")
            cena.onActivity { a -> a.vm.pilha.retainAll(listOf(Tela.Inicio)); a.vm.tratarIntent(ver) }
            esperar("Página 1 de 3")
            tocar("Mais opções"); tocar("Ler como texto")
            print("funcoes_leitura", "Letra maior")
            tocar("Voltar")
            esperar("Mais opções")
            // Segurar uma palavra da página: a posição vem do tamanho da tela
            val m = ctx.resources.displayMetrics
            shell("input swipe ${m.widthPixels / 5} ${(112 * m.density + m.widthPixels / 595f * 120).toInt()} ${m.widthPixels / 5} ${(112 * m.density + m.widthPixels / 595f * 120).toInt()} 1500")
            print("funcoes_selecao", "Sublinhar")
            tocar("Nota"); print("funcoes_nota", "Cancelar")
        } finally { cena.close() }
    }

    /** Comparar duas versões e medir uma planta. */
    @Test fun compararEMedir() {
        val pasta = File(ctx.cacheDir, "compartilhar").apply { mkdirs() }
        fun uri(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", f)
        val a = uri(Amostras.pdf(File(pasta, "Boletim v1.pdf"), 2)); val b = uri(Amostras.pdf(File(pasta, "Boletim v2.pdf"), 2, "Boletim de ensaio"))
        ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java)).use { cena ->
            cena.onActivity { x -> x.setContent { DocTheme { CompararVersoes(x.vm, Escolhido(a, "Boletim v1.pdf", 0), Escolhido(b, "Boletim v2.pdf", 0)) } } }
            tocar("Comparar"); print("funcoes_comparar", "Salvar PDF com as mudanças")
        }
        ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java)).use { cena ->
            cena.onActivity { x -> x.vm.pilha.retainAll(listOf(Tela.Inicio)); x.vm.abrir(a, modo = ModoLeitor.MEDIR, registrar = false) }
            print("funcoes_medir_escala", "Usar")
            esperar("Escala, um para")
            val campo = achar(inst.uiAutomation.rootInActiveWindow, "Escala, um para") ?: throw AssertionError("Sem o campo da escala")
            campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "100") })
            esperar("100"); tocar("Usar"); tocar("Área")
            val m = ctx.resources.displayMetrics
            for ((x, y) in listOf(0.2f to 0.35f, 0.7f to 0.35f, 0.7f to 0.5f, 0.2f to 0.5f)) shell("input tap ${(m.widthPixels * x).toInt()} ${(m.heightPixels * y).toInt()}")
            print("funcoes_medir", "Gravar a medida")
            tocar("Gravar a medida"); print("funcoes_medida_pronta", "Toque nos pontos")
        }
    }

    @Test fun menusEDialogos() {
        val pasta = File(ctx.cacheDir, "compartilhar").apply { mkdirs() }
        val pdf = Amostras.pdf(File(pasta, "Sondagem SPT.pdf"), 4)
        val u: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", pdf)
        val ver = Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf").setClassName(ctx, MainActivity::class.java.name)
        val cena = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java))
        try {
            for (tema in listOf("claro", "escuro")) {
                shell("cmd uimode night " + if (tema == "escuro") "yes" else "no")
                cena.onActivity { a -> a.vm.pilha.retainAll(listOf(a.vm.pilha.first())); a.vm.aba.value = 0; a.vm.tratarIntent(ver) }
                esperar("Página 1 de 4")
                Thread.sleep(2500)
                tocar("Mais opções")
                print("vidro_menu_leitor_$tema", "Compartilhar")
                tocar("Ir para página")
                val b = print("vidro_dialogo_$tema", "Cancelar")
                tocar("Cancelar")
                cena.onActivity { it.vm.pilha.retainAll(listOf(Tela.Inicio)) }
                Thread.sleep(1200)
                tocar("Mais opções")
                print("vidro_menu_recentes_$tema", "Selecionar")
                shell("input keyevent 4")
                assertTrue("Sem print", b != null)
            }
            // Escuro, nos outros tamanhos de tela
            cena.onActivity { it.vm.tratarIntent(ver) }
            for ((nome, tamanho) in listOf("deitado" to "2400x1080", "tablet" to "1920x1200", "dobravel" to "1203x1203")) {
                shell("wm size $tamanho"); if (nome != "deitado") shell("wm density 240")
                Thread.sleep(2500)
                tocar("Mais opções")
                print("vidro_menu_$nome", "Compartilhar")
                tocar("Ir para página")
                print("vidro_dialogo_$nome", "Cancelar")
                tocar("Cancelar")
            }
        } finally {
            shell("wm size reset"); shell("wm density reset"); shell("cmd uimode night no")
            cena.close()
        }
    }
}
