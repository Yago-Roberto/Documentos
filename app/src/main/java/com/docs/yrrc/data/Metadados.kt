// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.data

import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.SeekableInputStream
import com.artifex.mupdf.fitz.SeekableStream
import com.docs.yrrc.doc.Mu
import java.nio.ByteBuffer
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** O que um arquivo diz de si mesmo: quando foi feito, o título e o autor. */
class Metadados(val data: Long? = null, val titulo: String? = null, val autor: String? = null) {
    companion object {
        /** Lê sem copiar o arquivo. O que não der para saber vem nulo. */
        suspend fun ler(ctx: Context, uri: Uri, nome: String): Metadados = try {
            when (Tipo.de(nome)) {
                Tipo.IMAGEM -> withContext(Dispatchers.IO) { daFoto(ctx, uri) }
                Tipo.PDF, Tipo.LIVRO, Tipo.XPS -> doDocumento(ctx, uri, nome)
                Tipo.OFFICE -> withContext(Dispatchers.IO) { doOffice(ctx, uri) }
                else -> null
            } ?: Metadados()
        } catch (e: CancellationException) { throw e } catch (_: Throwable) { Metadados() }

        private fun daFoto(ctx: Context, uri: Uri) = ctx.contentResolver.openInputStream(uri)?.use { e ->
            val x = ExifInterface(e)
            val d = x.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: x.getAttribute(ExifInterface.TAG_DATETIME)
            Metadados(d?.let(::dataExif), null, x.getAttribute(ExifInterface.TAG_ARTIST))
        }

        private suspend fun doDocumento(ctx: Context, uri: Uri, nome: String): Metadados? {
            val fd = withContext(Dispatchers.IO) { ctx.contentResolver.openFileDescriptor(uri, "r") } ?: return null
            return fd.use {
                Mu.run {
                    val d = Document.openDocument(Fluxo(it), nome)
                    try {
                        fun ler(c: String) = runCatching { d.getMetaData(c) }.getOrNull()?.trim()?.ifEmpty { null }
                        Metadados(ler(Document.META_INFO_CREATIONDATE)?.let(::dataPdf), ler(Document.META_INFO_TITLE), ler(Document.META_INFO_AUTHOR))
                    } finally { d.destroy() }
                }
            }
        }

        /** Word, Excel e PowerPoint guardam isso em docProps/core.xml; o OpenDocument, em meta.xml. */
        private fun doOffice(ctx: Context, uri: Uri): Metadados? = ctx.contentResolver.openInputStream(uri)?.use { e ->
            ZipInputStream(e.buffered()).use { z ->
                val achou = generateSequence { z.nextEntry }.any { it.name == "docProps/core.xml" || it.name == "meta.xml" }
                if (achou) doXml(z.readNBytes(1 shl 20).decodeToString()) else null
            }
        }

        internal fun doXml(x: String): Metadados {
            fun campo(vararg nomes: String) = nomes.firstNotNullOfOrNull { n ->
                Regex("<$n(?:\\s[^>]*)?>([^<]*)</$n>").find(x)?.groupValues?.get(1)?.let(::semEscapes)?.trim()?.ifEmpty { null }
            }
            return Metadados(campo("dcterms:created", "meta:creation-date")?.let(::dataIso), campo("dc:title"), campo("meta:initial-creator", "dc:creator"))
        }

        private fun semEscapes(s: String) = Regex("&(#x?[0-9a-fA-F]+|\\w+);").replace(s) { m ->
            when (val c = m.groupValues[1]) {
                "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"
                else -> runCatching { String(Character.toChars(if (c.startsWith("#x")) c.drop(2).toInt(16) else c.drop(1).toInt())) }.getOrDefault("")
            }
        }

        /** "2024:05:12 10:15:00", na hora de onde a foto foi tirada. */
        internal fun dataExif(s: String, fuso: ZoneId = ZoneId.systemDefault()): Long? = numeros(s)?.atZone(fuso)?.toInstant()?.toEpochMilli()

        /** "D:20240512101500-03'00'". Só o ano é obrigatório. */
        internal fun dataPdf(s: String, fuso: ZoneId = ZoneId.systemDefault()): Long? {
            val m = Regex("^(?:D:)?(\\d{4})(\\d\\d)?(\\d\\d)?(\\d\\d)?(\\d\\d)?(\\d\\d)?\\s*(?:([-+])(\\d\\d)'?(\\d\\d)?'?|Z.*)?$").find(s.trim()) ?: return dataIso(s, fuso)
            val g = m.groupValues
            fun n(i: Int, vazio: Int) = g[i].toIntOrNull() ?: vazio
            return runCatching {
                val t = LocalDateTime.of(n(1, 0), n(2, 1), n(3, 1), n(4, 0), n(5, 0), n(6, 0))
                val z = when {
                    g[7].isNotEmpty() -> (if (g[7] == "-") -1 else 1).let { ZoneOffset.ofHoursMinutes(it * n(8, 0), it * n(9, 0)) }
                    'Z' in s -> ZoneOffset.UTC
                    else -> fuso
                }
                t.atZone(z).toInstant().toEpochMilli()
            }.getOrNull()
        }

        /** "2024-05-12T10:15:00Z", com ou sem fuso, ou só o dia. */
        internal fun dataIso(s: String, fuso: ZoneId = ZoneId.systemDefault()): Long? =
            runCatching { OffsetDateTime.parse(s.trim()).toInstant().toEpochMilli() }.getOrNull() ?: numeros(s)?.atZone(fuso)?.toInstant()?.toEpochMilli()

        private fun numeros(s: String): LocalDateTime? {
            val n = Regex("\\d+").findAll(s).map { it.value.toIntOrNull() ?: 0 }.take(6).toList()
            if (n.size < 3 || n[0] < 1900) return null
            return runCatching { LocalDateTime.of(n[0], n[1], n[2], n.getOrElse(3) { 0 }, n.getOrElse(4) { 0 }, n.getOrElse(5) { 0 }) }.getOrNull()
        }
    }
}

/** Deixa o MuPDF ler direto do arquivo aberto pelo Android. */
private class Fluxo(fd: ParcelFileDescriptor) : SeekableInputStream {
    private val canal = java.io.FileInputStream(fd.fileDescriptor).channel
    override fun read(b: ByteArray): Int = canal.read(ByteBuffer.wrap(b))
    override fun position(): Long = canal.position()
    override fun seek(offset: Long, whence: Int): Long {
        canal.position(when (whence) { SeekableStream.SEEK_CUR -> canal.position() + offset; SeekableStream.SEEK_END -> canal.size() + offset; else -> offset })
        return canal.position()
    }
}
