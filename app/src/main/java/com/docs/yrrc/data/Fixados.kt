// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.Mu
import com.docs.yrrc.ui.common.Miniaturas
import com.docs.yrrc.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Arquivos fixados no alto dos Recentes e no widget. */
object Fixados {
    const val MAXIMO = 20
    private val escopo = MainScope()

    /** Um arquivo que veio pelo "Abrir com" costuma perder o acesso quando o app fecha; fixado, ele não abriria mais. */
    private fun acessoGuardado(ctx: Context, u: Uri): Boolean {
        if (u.scheme == "file" || u.authority?.startsWith(ctx.packageName) == true) return true
        val r = Intent.FLAG_GRANT_READ_URI_PERMISSION; val w = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { ctx.contentResolver.takePersistableUriPermission(u, r or w) }
            .onFailure { runCatching { ctx.contentResolver.takePersistableUriPermission(u, r) } }
        return ctx.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission }
    }

    /** Fixa os que o app vai conseguir abrir depois e devolve quantos foram. */
    suspend fun fixar(ctx: Context, uris: List<Uri>): Int {
        val recentes = Recentes(ctx)
        val bons = withContext(Dispatchers.IO) {
            uris.distinct().filter { acessoGuardado(ctx, it) }.map { u -> Arquivos.info(ctx, u).let { Recente(u.toString(), it.nome, it.tamanho, System.currentTimeMillis()) } }
        }
        val n = recentes.fixar(bons)
        Widgets.fixadosMudaram(ctx)
        escopo.launch { bons.take(n).forEach { preparar(ctx, it) } }
        return n
    }

    suspend fun desafixar(ctx: Context, uris: List<String>) { Recentes(ctx).desafixar(uris); Widgets.fixadosMudaram(ctx) }

    /** Desenha a miniatura de um arquivo que ainda não foi aberto. Os do Office ficam com a etiqueta, porque exigem o LibreOffice. */
    private suspend fun preparar(ctx: Context, r: Recente) {
        val u = Uri.parse(r.uri)
        if (!Tipo.de(r.nome).paginado || Miniaturas.arquivo(ctx, u).exists()) return
        runCatching {
            val f = withContext(Dispatchers.IO) { Arquivos.copiaLocal(ctx, u, r.nome) }
            Mu.run { Ferramentas.miniatura(f, 200) }?.let { b -> withContext(Dispatchers.IO) { Miniaturas.guardar(ctx, u, b) } }
        }
    }

    fun resultado(fixados: Int, pedidos: Int) = when {
        fixados == pedidos -> if (fixados == 1) "Arquivo fixado" else "$fixados arquivos fixados"
        fixados == 0 -> "Não foi possível fixar"
        else -> "$fixados de $pedidos arquivos fixados"
    }
}
