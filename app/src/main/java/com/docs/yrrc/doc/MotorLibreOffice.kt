// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import org.libreoffice.kit.Document
import org.libreoffice.kit.LibreOfficeKit
import org.libreoffice.kit.Office
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/**
 * Processo ":libreoffice", onde o motor do LibreOffice roda separado do app.
 *
 * O LibreOffice troca o tratamento de sinais (SIGSEGV, SIGBUS, SIGABRT) do processo inteiro e, em
 * qualquer falha nativa, encerra o processo. Aqui, uma falha dele não fecha o app.
 * Quem chama é [LibreOffice], no processo do app.
 */
class MotorLibreOffice : Service() {
    /** A chamada fica presa até o motor terminar; se este processo cair, quem chamou recebe DeadObjectException. */
    private val ponte = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != CONVERTER && code != CSV) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(NOME)
            val entrada = File(data.readString()!!)
            val saida = File(data.readString()!!)
            val r = Bundle()
            try {
                Motor.naThread {
                    if (code == CONVERTER) r.putString(FAMILIA, Motor.converter(applicationContext, entrada, saida).name)
                    else {
                        val folhas = Motor.planilhaParaCsv(applicationContext, entrada, saida)
                        r.putStringArray(NOMES, folhas.map { it.first }.toTypedArray())
                        r.putStringArray(ARQUIVOS, folhas.map { it.second.path }.toTypedArray())
                    }
                }
            } catch (e: Throwable) {
                r.putString(ERRO, e.message ?: "O LibreOffice não conseguiu converter este arquivo.")
            }
            reply?.writeBundle(r)
            return true
        }
    }

    override fun onBind(intent: Intent?): IBinder = ponte

    companion object {
        const val NOME = "com.docs.yrrc.doc.MotorLibreOffice"
        const val CONVERTER = IBinder.FIRST_CALL_TRANSACTION
        const val CSV = IBinder.FIRST_CALL_TRANSACTION + 1
        const val FAMILIA = "familia"
        const val NOMES = "nomes"
        const val ARQUIVOS = "arquivos"
        const val ERRO = "erro"
    }
}

/** O motor em si. O LibreOffice não aceita chamadas de mais de uma thread, então tudo passa por uma thread só. */
private object Motor {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(null, r, "libreoffice", 64L shl 20) }
    private var office: Office? = null
    private var falhou: String? = null

    fun naThread(f: () -> Unit) {
        try { thread.submit(Callable { f() }).get() } catch (e: ExecutionException) { throw e.cause ?: e }
    }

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

    fun converter(ctx: Context, entrada: File, saida: File): Familia {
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
            return familia
        } finally {
            runCatching { d.destroy() }
        }
    }

    fun planilhaParaCsv(ctx: Context, entrada: File, pasta: File): List<Pair<String, File>> {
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
            if (r.isNotEmpty()) return r
            // Sem suporte a todas de uma vez, vai pelo menos a primeira
            val um = File(pasta, "unica.csv")
            d.saveAs(url(um), "csv", "44,34,76,1")
            return if (um.exists()) listOf(nomes.firstOrNull().orEmpty() to um) else emptyList()
        } finally { runCatching { d.destroy() } }
    }
}
