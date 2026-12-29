// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Abre o app com arquivos de exemplo e tira prints das telas principais, nos temas claro e escuro.
 * Os prints ficam na pasta do app e a CI os baixa do emulador.
 */
@RunWith(AndroidJUnit4::class)
class PrintsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = inst.targetContext

    private fun print(nome: String) {
        Thread.sleep(1800)
        inst.waitForIdleSync()
        val b: Bitmap = inst.uiAutomation.takeScreenshot() ?: return
        val pasta = File(ctx.getExternalFilesDir(null), "prints").apply { mkdirs() }
        File(pasta, "$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shell(cmd: String) {
        inst.uiAutomation.executeShellCommand(cmd).close()
        Thread.sleep(1200)
    }

    private fun uri(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", f)

    private fun ver(u: Uri, mime: String) = Intent(Intent.ACTION_VIEW).setDataAndType(u, mime)
        .setClassName(ctx, MainActivity::class.java.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    @Test fun telas() {
        val pasta = File(ctx.cacheDir, "compartilhar").apply { mkdirs() }
        val pdf = Amostras.pdf(File(pasta, "Sondagem SPT.pdf"), 4)
        val livro = Amostras.epub(File(pasta, "Manual de obra.epub"))
        val txt = Amostras.texto(File(pasta, "Notas da obra.md"))
        val csv = Amostras.csv(File(pasta, "Armaduras.csv"))
        val docx = Amostras.docx(File(pasta, "Memorial descritivo.docx"))

        for (tema in listOf("claro", "escuro")) {
            shell("cmd uimode night " + if (tema == "escuro") "yes" else "no")
            val cena = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java))
            cena.onActivity { a -> a.vm.pilha.retainAll(listOf(a.vm.pilha.first())) }
            // Abre os exemplos para encher os recentes
            listOf(csv to "text/csv", txt to "text/markdown", livro to "application/epub+zip").forEach { (f, m) ->
                cena.onActivity { it.vm.tratarIntent(ver(uri(f), m)) }
                Thread.sleep(1500)
                cena.onActivity { it.vm.voltar() }
            }
            cena.onActivity { it.vm.tratarIntent(ver(uri(pdf), "application/pdf")) }
            print("leitor_$tema")
            shell("input swipe 170 510 170 510 900")
            print("texto_selecionado_$tema")
            shell("input keyevent 4")
            shell("input swipe 540 1700 540 1100 400")
            print("leitor_rolado_$tema")
            cena.onActivity { it.vm.voltar() }
            cena.onActivity { it.vm.aba.value = 0 }
            print("inicio_$tema")
            shell("input swipe 540 1500 540 700 400")
            print("inicio_rolado_$tema")
            shell("input swipe 540 700 540 1500 400")
            shell("input swipe 540 1300 540 1300 900")
            print("selecao_$tema")
            shell("input keyevent 4")
            cena.onActivity { it.vm.ir(com.docs.yrrc.ui.Tela.Pesquisa) }
            print("pesquisa_$tema")
            shell("input text obra")
            print("pesquisa_resultados_$tema")
            shell("input keyevent 4")
            cena.onActivity { it.vm.voltar() }
            cena.onActivity { it.vm.ir(com.docs.yrrc.ui.Tela.Sobre) }
            print("sobre_$tema")
            cena.onActivity { it.vm.ir(com.docs.yrrc.ui.Tela.Licencas) }
            print("licencas_$tema")
            cena.onActivity { it.vm.voltar(); it.vm.voltar() }
            cena.onActivity { it.vm.aba.value = 1 }
            print("ferramentas_$tema")
            shell("input swipe 540 1600 540 600 500")
            print("ferramentas_rolado_$tema")
            cena.onActivity { it.vm.ir(com.docs.yrrc.ui.Tela.Ferr(com.docs.yrrc.ui.Ferramenta.SENHA)) }
            print("senha_$tema")
            cena.onActivity { it.vm.voltar() }
            cena.onActivity { a -> a.vm.renomear.escolher(listOf(pdf, livro, txt, csv, docx).map(::uri)); a.vm.ir(com.docs.yrrc.ui.Tela.Ferr(com.docs.yrrc.ui.Ferramenta.RENOMEAR)) }
            print("renomear_$tema")
            cena.onActivity { it.vm.voltar() }
            cena.onActivity { it.vm.abrir(uri(pdf), modo = com.docs.yrrc.ui.ModoLeitor.TARJAR) }
            Thread.sleep(1500)
            shell("input swipe 130 560 700 640 600")
            print("tarja_$tema")
            cena.onActivity { it.vm.voltar() }
            cena.onActivity { it.vm.converter(listOf(uri(pdf))) }
            print("conversor_formatos_$tema")
            shell("input swipe 540 1700 540 700 500")
            print("conversor_mais_$tema")
            cena.onActivity { it.vm.converter(listOf(uri(pdf)), "docx") }
            Thread.sleep(9000)
            print("conversor_word_$tema")
            cena.onActivity { it.vm.converter(listOf(uri(txt), uri(csv), uri(docx)), "pdf") }
            Thread.sleep(12000)
            print("conversor_varios_$tema")
            shell("input swipe 540 1700 540 700 500")
            print("conversor_varios_opcoes_$tema")
            cena.onActivity { it.vm.pilha.retainAll(listOf(it.vm.pilha.first())) }
            cena.onActivity { it.vm.ir(com.docs.yrrc.ui.Tela.Ferr(com.docs.yrrc.ui.Ferramenta.OCR)) }
            print("reconhecer_$tema")
            cena.onActivity { it.vm.voltar() }
            cena.onActivity { it.vm.aba.value = 0; it.vm.tratarIntent(ver(uri(livro), "application/epub+zip")) }
            print("livro_$tema")
            cena.onActivity { it.vm.voltar(); it.vm.tratarIntent(ver(uri(csv), "text/csv")) }
            print("tabela_$tema")
            cena.onActivity { it.vm.voltar(); it.vm.tratarIntent(ver(uri(docx),
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) }
            Thread.sleep(6000)
            print("office_$tema")
            val teste = InstrumentationRegistry.getInstrumentation().context
            teste.assets.list("")?.firstOrNull { it.endsWith(".dwg") }?.let { n ->
                val dwg = File(pasta, "Planta.dwg").apply { teste.assets.open(n).use { i -> outputStream().use { i.copyTo(it) } } }
                cena.onActivity { it.vm.voltar(); it.vm.tratarIntent(ver(uri(dwg), "image/vnd.dwg")) }
                Thread.sleep(8000)
                print("desenho_$tema")
            }
            cena.onActivity { it.vm.voltar() }
            cena.close()
        }
        shell("cmd uimode night no")
        // As mesmas telas num tablet deitado e num dobrável aberto
        val cena = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java))
        cena.onActivity { a -> a.vm.pilha.retainAll(listOf(a.vm.pilha.first())); a.vm.aba.value = 0; a.vm.tratarIntent(ver(uri(pdf), "application/pdf")) }
        Thread.sleep(1500)
        try {
            for ((nome, tamanho) in listOf("tablet" to "1920x1200", "dobravel" to "1203x1203")) {
                shell("wm size $tamanho"); shell("wm density 240")
                print("${nome}_leitor")
            }
            cena.onActivity { it.vm.voltar(); it.vm.aba.value = 1 }
            print("dobravel_ferramentas")
            cena.onActivity { it.vm.ir(com.docs.yrrc.ui.Tela.Ferr(com.docs.yrrc.ui.Ferramenta.ORGANIZAR, uri(pdf), pdf.name)) }
            print("dobravel_organizar")
        } finally {
            shell("wm size reset"); shell("wm density reset")
        }
        cena.close()
    }

}
