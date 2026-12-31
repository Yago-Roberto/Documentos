// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Parcel
import com.docs.yrrc.data.Arquivos
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Família de um documento aberto pelo LibreOffice. */
enum class Familia { TEXTO, PLANILHA, APRESENTACAO, DESENHO, OUTRO }

/**
 * Motor do LibreOffice (LibreOfficeKit, MPL-2.0), usado para abrir e converter arquivos do Office.
 * O motor roda em outro processo, em [MotorLibreOffice]: se ele cair, o app continua aberto.
 */
object LibreOffice {
    private class Ligacao : ServiceConnection {
        val ponte = CompletableDeferred<IBinder?>()
        override fun onServiceConnected(nome: ComponentName?, b: IBinder?) { ponte.complete(b) }
        override fun onServiceDisconnected(nome: ComponentName?) { ponte.complete(null) }
        override fun onNullBinding(nome: ComponentName?) { ponte.complete(null) }
    }

    private val vez = Mutex()
    private var ligacao: Ligacao? = null

    private fun desligar(app: Context) {
        ligacao?.let { runCatching { app.unbindService(it) } }
        ligacao = null
    }

    private suspend fun ligar(app: Context): IBinder {
        val l = ligacao ?: Ligacao().also {
            ligacao = it
            // Executor direto: a resposta não depende da thread principal estar livre
            app.bindService(Intent(app, MotorLibreOffice::class.java), Context.BIND_AUTO_CREATE, { r -> r.run() }, it)
        }
        return withTimeoutOrNull(30_000) { l.ponte.await() } ?: run {
            desligar(app)
            throw IllegalStateException("O motor do LibreOffice não respondeu.")
        }
    }

    private fun chamar(b: IBinder, codigo: Int, entrada: File, saida: File): Bundle {
        val dados = Parcel.obtain(); val resposta = Parcel.obtain()
        try {
            dados.writeInterfaceToken(MotorLibreOffice.NOME)
            dados.writeString(entrada.absolutePath)
            dados.writeString(saida.absolutePath)
            b.transact(codigo, dados, resposta, 0)
            return resposta.readBundle(javaClass.classLoader) ?: Bundle()
        } finally { dados.recycle(); resposta.recycle() }
    }

    private suspend fun pedir(ctx: Context, codigo: Int, entrada: File, saida: File): Bundle =
        withContext(Dispatchers.IO) { vez.withLock { tentar(ctx.applicationContext, codigo, entrada, saida) } }

    /** Pede ao motor. Se o processo dele caiu, liga de novo e repete uma vez. */
    private suspend fun tentar(app: Context, codigo: Int, entrada: File, saida: File): Bundle {
        var quedas = 0
        while (true) {
            val b = ligar(app)
            try {
                val r = chamar(b, codigo, entrada, saida)
                r.getString(MotorLibreOffice.ERRO)?.let { throw IllegalStateException(it) }
                return r
            } catch (e: DeadObjectException) {
                desligar(app)
                if (++quedas == 2) {
                    // Um arquivo pela metade não pode ser tomado por pronto na próxima abertura
                    if (saida.isFile) saida.delete()
                    throw IllegalStateException("O LibreOffice parou ao converter este arquivo.", e)
                }
            }
        }
    }

    /**
     * Converte [entrada] para [saida]; o formato sai da extensão dela. Devolve a família do documento.
     * Lança uma exceção com uma mensagem para a pessoa se não der.
     */
    suspend fun converter(ctx: Context, entrada: File, saida: File): Familia =
        Familia.valueOf(pedir(ctx, MotorLibreOffice.CONVERTER, entrada, saida).getString(MotorLibreOffice.FAMILIA)!!)

    /**
     * Exporta cada planilha do arquivo como CSV (vírgula, UTF-8, valores como aparecem na tela).
     * Devolve o nome de cada planilha e o arquivo dela, na ordem do original.
     */
    suspend fun planilhaParaCsv(ctx: Context, entrada: File, pasta: File): List<Pair<String, File>> {
        val r = pedir(ctx, MotorLibreOffice.CSV, entrada, pasta)
        return r.getStringArray(MotorLibreOffice.NOMES)!!.zip(r.getStringArray(MotorLibreOffice.ARQUIVOS)!!) { n, f -> n to File(f) }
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
