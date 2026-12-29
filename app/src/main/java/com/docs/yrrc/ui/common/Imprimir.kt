// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.common

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.File
import kotlin.concurrent.thread

/** Abre a impressão do Android com o PDF pronto em [f], que é apagado no fim. [ctx] tem de ser a tela aberta. */
fun imprimir(ctx: Context, f: File, nome: String, paginas: Int) {
    ctx.getSystemService(PrintManager::class.java).print(nome, object : PrintDocumentAdapter() {
        override fun onLayout(antes: PrintAttributes?, novo: PrintAttributes, sinal: CancellationSignal, r: LayoutResultCallback, extras: Bundle?) {
            if (sinal.isCanceled) return r.onLayoutCancelled()
            val info = PrintDocumentInfo.Builder(nome).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(paginas).build()
            r.onLayoutFinished(info, false) // o PDF é sempre o mesmo, qualquer que seja o papel
        }

        override fun onWrite(quais: Array<out PageRange>, destino: ParcelFileDescriptor, sinal: CancellationSignal, r: WriteResultCallback) {
            thread(name = "imprimir") {
                runCatching { f.inputStream().use { e -> ParcelFileDescriptor.AutoCloseOutputStream(destino).use { e.copyTo(it) } } }
                    .onSuccess { r.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }.onFailure { r.onWriteFailed(null) }
            }
        }

        override fun onFinish() { f.delete() }
    }, null)
}
