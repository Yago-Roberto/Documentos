// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.content.Context
import android.net.Uri
import com.docs.yrrc.data.Arquivos
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.libreoffice.kit.Document
import org.libreoffice.kit.LibreOfficeKit
import org.libreoffice.kit.Office
import java.io.File
import java.util.concurrent.Executors

/** Família de um documento aberto pelo LibreOffice. */
enum class Familia { TEXTO, PLANILHA, APRESENTACAO, DESENHO, OUTRO }

/**
 * Motor do LibreOffice (LibreOfficeKit, MPL-2.0), usado para abrir e converter arquivos do Office.
 * O LibreOffice não aceita chamadas de mais de uma thread, então tudo passa por uma thread só.
 */
object LibreOffice {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(null, r, "libreoffice", 64L shl 20) }
    private val disp: CoroutineDispatcher = thread.asCoroutineDispatcher()
    private var office: Office? = null
    @Volatile private var falhou: String? = null

    private fun iniciar(ctx: Context): Office {
        office?.let { return it }
        falhou?.let { throw IllegalStateException(it) }
        val o = runCatching {
            desempacotar(ctx)
            if (!LibreOfficeKit.init(ctx)) error("O motor do LibreOffice não iniciou.")
            val h = LibreOfficeKit.getLibreOfficeKitHandle() ?: error("O motor do LibreOffice não respondeu.")
            Office(h)
        }.getOrElse { e ->
            val m = when (e) {
                is UnsatisfiedLinkError -> "O motor do LibreOffice não está neste APK."
                else -> e.message ?: "O motor do LibreOffice não iniciou."
            }
            falhou = m
            throw IllegalStateException(m)
        }
        office = o
        return o
    }

    private fun url(f: File): String = Uri.fromFile(f).toString()

    /**
     * Copia assets/unpack para a pasta de dados do app, uma vez por versão, como o app do
     * LibreOffice faz: são os arquivos que o LibreOffice lê fora do APK (tipos UNO e fontes).
     */
    private fun desempacotar(ctx: Context) {
        val dados = File(ctx.applicationInfo.dataDir)
        val marca = File(dados, "program/.documentos-versao")
        val versao = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode }.getOrDefault(0L).toString()
        if (marca.exists() && marca.readText() == versao) return
        fun copiar(caminho: String, destino: File) {
            val filhos = ctx.assets.list(caminho).orEmpty()
            if (filhos.isEmpty()) {
                destino.parentFile?.mkdirs()
                ctx.assets.open(caminho).use { i -> destino.outputStream().use { i.copyTo(it) } }
            } else {
                destino.mkdirs()
                filhos.forEach { copiar("$caminho/$it", File(destino, it)) }
            }
        }
        ctx.assets.list("unpack").orEmpty().forEach { copiar("unpack/$it", File(dados, it)) }
        marca.parentFile?.mkdirs(); marca.writeText(versao)
    }

    /**
     * Converte [entrada] para [saida]; o formato sai da extensão dela. Devolve a família do documento.
     * Lança uma exceção com uma mensagem para a pessoa se não der.
     */
    suspend fun converter(ctx: Context, entrada: File, saida: File): Familia = withContext(disp) {
        val o = iniciar(ctx)
        saida.parentFile?.mkdirs(); saida.delete()
        val d: Document = o.documentLoad(url(entrada))
            ?: throw IllegalStateException("O LibreOffice não conseguiu abrir este arquivo." +
                (o.error?.takeIf { it.isNotBlank() }?.let { "\n$it" } ?: ""))
        try {
            val familia = when (d.documentType) {
                Document.DOCTYPE_TEXT -> Familia.TEXTO
                Document.DOCTYPE_SPREADSHEET -> Familia.PLANILHA
                Document.DOCTYPE_PRESENTATION -> Familia.APRESENTACAO
                Document.DOCTYPE_DRAWING -> Familia.DESENHO
                else -> Familia.OUTRO
            }
            d.saveAs(url(saida), saida.extension, "")
            if (!saida.exists() || saida.length() == 0L) throw IllegalStateException("O LibreOffice não gerou o arquivo convertido.")
            familia
        } finally {
            runCatching { d.destroy() }
        }
    }

    /**
     * Exporta cada planilha do arquivo como CSV (vírgula, UTF-8, valores como aparecem na tela).
     * Devolve o nome de cada planilha e o arquivo dela, na ordem do original.
     */
    suspend fun planilhaParaCsv(ctx: Context, entrada: File, pasta: File): List<Pair<String, File>> = withContext(disp) {
        val o = iniciar(ctx)
        pasta.mkdirs()
        val d: Document = o.documentLoad(url(entrada)) ?: throw IllegalStateException("O LibreOffice não conseguiu abrir este arquivo.")
        try {
            val nomes = runCatching { (0 until d.parts).map { d.getPartName(it) ?: "" } }.getOrDefault(emptyList())
            // O último número (-1) pede todas as planilhas, cada uma em "planilha-Nome.csv"
            runCatching { d.saveAs(url(File(pasta, "planilha.csv")), "csv", "44,34,76,1,,0,false,true,false,false,false,-1") }
            val feitos = pasta.listFiles().orEmpty().filter { it.extension == "csv" && it.length() > 0 }
            val porNome = feitos.map { f -> f.nameWithoutExtension.removePrefix("planilha").removePrefix("-") to f }
            val r = porNome.sortedBy { (n, _) -> nomes.indexOf(n).let { if (it < 0) Int.MAX_VALUE else it } }.map { (n, f) -> n.ifEmpty { nomes.firstOrNull().orEmpty() } to f }
            if (r.isNotEmpty()) return@withContext r
            // Sem suporte a todas de uma vez, vai pelo menos a primeira
            val um = File(pasta, "unica.csv")
            d.saveAs(url(um), "csv", "44,34,76,1")
            if (um.exists()) listOf(nomes.firstOrNull().orEmpty() to um) else emptyList()
        } finally { runCatching { d.destroy() } }
    }

    /**
     * PDF para mostrar um arquivo do Office no leitor. Fica guardado no cache e só é refeito
     * quando o arquivo muda.
     */
    suspend fun pdfParaLeitura(ctx: Context, local: File): File {
        val pasta = File(ctx.cacheDir, "office").apply { mkdirs() }
        // A chave junta a pasta do arquivo aberto (feita do endereço dele) e o conteúdo
        val chave = local.parentFile?.name.orEmpty() + "_" + withContext(Dispatchers.IO) { Arquivos.soma(local) }
        val pdf = File(pasta, chave + "_" + Arquivos.semExtensao(local.name).take(60) + ".pdf")
        if (pdf.exists() && pdf.length() > 0) return pdf
        pasta.listFiles()?.filter { it.name.startsWith(local.parentFile?.name.orEmpty() + "_") }?.forEach { it.delete() }
        converter(ctx, local, pdf)
        return pdf
    }
}
