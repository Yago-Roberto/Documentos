// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class Recente(
    val uri: String,
    val nome: String,
    val tamanho: Long,
    val aberto: Long,
)

private val Context.store by preferencesDataStore(name = "documentos")

/** Lista de arquivos abertos, guardada no aparelho. */
class Recentes(private val ctx: Context) {
    private val chave = stringPreferencesKey("recentes")
    private val chaveFixados = stringPreferencesKey("fixados")
    private val chaveNoturno = stringPreferencesKey("noturno")
    private val chaveDuas = stringPreferencesKey("duas_paginas")
    private val chaveBuscas = stringPreferencesKey("buscas")

    val lista: Flow<List<Recente>> = ctx.store.data.map { decodificar(it[chave]) }
    val fixados: Flow<List<Recente>> = ctx.store.data.map { decodificar(it[chaveFixados]) }
    val noturno: Flow<Boolean> = ctx.store.data.map { it[chaveNoturno] == "1" }
    val duasPaginas: Flow<Boolean> = ctx.store.data.map { it[chaveDuas] == "1" }
    val buscas: Flow<List<String>> = ctx.store.data.map { p ->
        runCatching { JSONArray(p[chaveBuscas] ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } } }
            .getOrDefault(emptyList())
    }

    /** Guarda uma pesquisa feita, no topo da lista, sem repetir e com no máximo 10. */
    suspend fun registrarBusca(q: String) {
        val t = q.trim(); if (t.isEmpty()) return
        ctx.store.edit { p ->
            val atual = runCatching { JSONArray(p[chaveBuscas] ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } } }
                .getOrDefault(emptyList()).filterNot { it.equals(t, ignoreCase = true) }
            p[chaveBuscas] = JSONArray((listOf(t) + atual).take(10)).toString()
        }
    }

    suspend fun apagarBusca(q: String) {
        ctx.store.edit { p ->
            val atual = runCatching { JSONArray(p[chaveBuscas] ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } } }
                .getOrDefault(emptyList()).filterNot { it == q }
            p[chaveBuscas] = JSONArray(atual).toString()
        }
    }

    suspend fun limparBuscas() { ctx.store.edit { it.remove(chaveBuscas) } }

    suspend fun registrar(r: Recente) {
        ctx.store.edit { p ->
            val atual = decodificar(p[chave]).filterNot { it.uri == r.uri }
            p[chave] = codificar((listOf(r) + atual).take(300))
            // O fixado acompanha o nome e o tamanho de quando foi aberto por último
            val fixos = decodificar(p[chaveFixados])
            if (fixos.any { it.uri == r.uri }) p[chaveFixados] = codificar(fixos.map { if (it.uri == r.uri) r else it })
        }
    }

    suspend fun remover(uri: String) {
        ctx.store.edit { p -> p[chave] = codificar(decodificar(p[chave]).filterNot { it.uri == uri }) }
    }

    /** Um arquivo mudou de nome ou de pasta: o endereço antigo deixou de valer. O mesmo arquivo pode ter vindo por outro caminho. */
    suspend fun trocar(de: Uri, para: Uri, nome: String) {
        fun id(u: Uri) = runCatching { DocumentsContract.getDocumentId(u) }.getOrNull()
        val alvo = id(de)
        fun ehEle(s: String): Boolean { val u = Uri.parse(s); return u == de || alvo != null && u.authority == de.authority && id(u) == alvo }
        ctx.store.edit { p ->
            for (c in listOf(chave, chaveFixados)) {
                val l = decodificar(p[c])
                if (l.any { ehEle(it.uri) }) p[c] = codificar(l.map { if (ehEle(it.uri)) it.copy(uri = para.toString(), nome = nome) else it })
            }
        }
    }

    suspend fun definirNoturno(v: Boolean) {
        ctx.store.edit { p -> p[chaveNoturno] = if (v) "1" else "0" }
    }

    suspend fun definirDuasPaginas(v: Boolean) {
        ctx.store.edit { p -> p[chaveDuas] = if (v) "1" else "0" }
    }

    suspend fun agora(): List<Recente> = lista.first()
    suspend fun fixadosAgora(): List<Recente> = fixados.first()

    /** Põe [novos] no fim dos fixados, até [Fixados.MAXIMO], e devolve quantos deles estão fixados. */
    suspend fun fixar(novos: List<Recente>): Int {
        var n = 0
        ctx.store.edit { p ->
            val atual = decodificar(p[chaveFixados])
            val l = (atual + novos.filter { x -> atual.none { it.uri == x.uri } }).take(Fixados.MAXIMO)
            n = novos.count { x -> l.any { it.uri == x.uri } }
            p[chaveFixados] = codificar(l)
        }
        return n
    }

    suspend fun desafixar(uris: List<String>) {
        ctx.store.edit { p -> p[chaveFixados] = codificar(decodificar(p[chaveFixados]).filterNot { it.uri in uris }) }
    }

    private fun codificar(l: List<Recente>): String = JSONArray().apply {
        l.forEach {
            put(JSONObject().put("u", it.uri).put("n", it.nome).put("t", it.tamanho).put("a", it.aberto))
        }
    }.toString()

    private fun decodificar(s: String?): List<Recente> {
        if (s.isNullOrEmpty()) return emptyList()
        return runCatching {
            val a = JSONArray(s)
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Recente(o.getString("u"), o.getString("n"), o.optLong("t", -1), o.optLong("a", 0))
            }
        }.getOrDefault(emptyList())
    }
}
