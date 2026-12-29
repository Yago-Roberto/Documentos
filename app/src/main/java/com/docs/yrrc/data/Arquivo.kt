// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.data

import android.content.Context
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

/** Tipo de arquivo, pela extensão e, se faltar, pelo tipo MIME. */
enum class Tipo(val rotulo: String, val etiqueta: String) {
    PDF("PDF", "PDF"),
    LIVRO("Livros", "EPUB"),
    XPS("XPS", "XPS"),
    QUADRINHO("Quadrinhos", "CBZ"),
    IMAGEM("Imagens", "IMG"),
    TEXTO("Texto", "TXT"),
    OFFICE("Office", "DOC"),
    DESENHO("Desenhos", "DWG"),
    OUTRO("Outros", "•••");

    /** Abre no leitor de páginas (MuPDF). */
    val paginado get() = this == PDF || this == LIVRO || this == XPS || this == QUADRINHO || this == IMAGEM

    companion object {
        private val ext = mapOf(
            "pdf" to PDF,
            "epub" to LIVRO, "mobi" to LIVRO, "fb2" to LIVRO,
            "xps" to XPS, "oxps" to XPS,
            "cbz" to QUADRINHO, "cbt" to QUADRINHO,
            "jpg" to IMAGEM, "jpeg" to IMAGEM, "png" to IMAGEM, "webp" to IMAGEM, "gif" to IMAGEM,
            "bmp" to IMAGEM, "tif" to IMAGEM, "tiff" to IMAGEM, "heic" to IMAGEM, "heif" to IMAGEM,
            "avif" to IMAGEM, "jxl" to IMAGEM,
            "txt" to TEXTO, "md" to TEXTO, "markdown" to TEXTO, "csv" to TEXTO, "tsv" to TEXTO, "log" to TEXTO,
            "json" to TEXTO, "xml" to TEXTO, "html" to TEXTO, "htm" to TEXTO, "ini" to TEXTO, "cfg" to TEXTO,
            "yaml" to TEXTO, "yml" to TEXTO, "toml" to TEXTO, "kt" to TEXTO, "java" to TEXTO, "py" to TEXTO,
            "js" to TEXTO, "ts" to TEXTO, "c" to TEXTO, "h" to TEXTO, "cpp" to TEXTO, "rs" to TEXTO,
            "sh" to TEXTO, "bas" to TEXTO, "srt" to TEXTO, "vtt" to TEXTO, "tex" to TEXTO, "bib" to TEXTO,
            "doc" to OFFICE, "docx" to OFFICE, "xls" to OFFICE, "xlsx" to OFFICE, "ppt" to OFFICE,
            "pptx" to OFFICE, "odt" to OFFICE, "ods" to OFFICE, "odp" to OFFICE, "rtf" to OFFICE,
            // Outros formatos que o LibreOffice abre
            "docm" to OFFICE, "dot" to OFFICE, "dotx" to OFFICE, "fodt" to OFFICE, "ott" to OFFICE, "wpd" to OFFICE,
            "wps" to OFFICE, "pages" to OFFICE, "abw" to OFFICE, "hwp" to OFFICE, "lwp" to OFFICE,
            "xlsm" to OFFICE, "xlsb" to OFFICE, "xlt" to OFFICE, "xltx" to OFFICE, "fods" to OFFICE, "ots" to OFFICE,
            "numbers" to OFFICE, "pptm" to OFFICE, "pps" to OFFICE, "ppsx" to OFFICE, "pot" to OFFICE,
            "potx" to OFFICE, "fodp" to OFFICE, "otp" to OFFICE, "key" to OFFICE, "odg" to OFFICE, "fodg" to OFFICE,
            "vsd" to OFFICE, "vsdx" to OFFICE, "pub" to OFFICE, "cdr" to OFFICE,
            "dwg" to DESENHO, "dxf" to DESENHO,
        )

        fun extensao(nome: String) = nome.substringAfterLast('.', "").lowercase()

        fun de(nome: String, mime: String? = null): Tipo {
            ext[extensao(nome)]?.let { return it }
            val m = mime ?: return OUTRO
            return when {
                m == "application/pdf" -> PDF
                m == "application/epub+zip" -> LIVRO
                m.startsWith("image/") -> IMAGEM
                m.startsWith("text/") -> TEXTO
                m.contains("msword") || m.contains("officedocument") || m.contains("opendocument") ||
                    m.contains("ms-excel") || m.contains("ms-powerpoint") || m == "application/rtf" -> OFFICE
                else -> OUTRO
            }
        }

        fun mime(nome: String): String = when (extensao(nome)) {
            "pdf" -> "application/pdf"
            "epub" -> "application/epub+zip"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "txt", "md", "csv", "log" -> "text/plain"
            "zip" -> "application/zip"
            "doc" -> "application/msword"
            "xls" -> "application/vnd.ms-excel"
            "ppt" -> "application/vnd.ms-powerpoint"
            "rtf" -> "application/rtf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
            "odp" -> "application/vnd.oasis.opendocument.presentation"
            "odg" -> "application/vnd.oasis.opendocument.graphics"
            "dwg" -> "image/vnd.dwg"
            "dxf" -> "image/vnd.dxf"
            else -> "application/octet-stream"
        }
    }
}

data class InfoArquivo(val nome: String, val tamanho: Long, val mime: String?)

object Arquivos {
    fun info(ctx: Context, uri: Uri): InfoArquivo {
        var nome: String? = null
        var tamanho = -1L
        if (uri.scheme == "file") {
            val f = File(uri.path ?: "")
            return InfoArquivo(f.name, f.length(), null)
        }
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val s = c.getColumnIndex(OpenableColumns.SIZE)
                        if (i >= 0) nome = c.getString(i)
                        if (s >= 0 && !c.isNull(s)) tamanho = c.getLong(s)
                    }
                }
        }
        val mime = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
        val n = nome ?: uri.lastPathSegment?.substringAfterLast('/') ?: "documento"
        return InfoArquivo(n, tamanho, mime)
    }

    /** Nome curto e estável para a cópia local de um endereço. */
    fun chave(uri: Uri): String {
        val d = MessageDigest.getInstance("SHA-1").digest(uri.toString().toByteArray())
        return d.take(10).joinToString("") { "%02x".format(it) }
    }

    /**
     * Copia o arquivo para a pasta do app (o MuPDF abre por caminho) e devolve o arquivo local,
     * mantendo a extensão, que o MuPDF usa para reconhecer o formato.
     */
    fun copiaLocal(ctx: Context, uri: Uri, nome: String): File {
        val pasta = File(ctx.cacheDir, "abertos/${chave(uri)}").apply { mkdirs() }
        val destino = File(pasta, nomeLimpo(nome))
        pasta.listFiles()?.forEach { if (it != destino && !it.name.endsWith(".parte")) it.delete() }
        ctx.contentResolver.openInputStream(uri)?.use { entrada ->
            // Troca o arquivo de uma vez: a cópia antiga pode estar aberta em outra janela
            val parte = File(pasta, "${System.nanoTime()}.parte")
            try {
                parte.outputStream().use { entrada.copyTo(it, 1 shl 16) }
                check(parte.renameTo(destino))
            } finally { parte.delete() }
        } ?: error("Não foi possível ler o arquivo")
        return destino
    }

    /**
     * Ao abrir o app, apaga o que sobrou de usos anteriores: os rascunhos das ferramentas, os arquivos gerados para
     * compartilhar há mais de um dia, as cópias de leitura antigas, que são refeitas quando preciso, e as
     * pastas lu*.tmp que o LibreOffice não apaga ao sair. Destas, só as de antes deste processo: as outras estão em uso.
     */
    fun limparTemporarios(ctx: Context) {
        val agora = System.currentTimeMillis(); val dia = 86_400_000L
        fun velhos(pasta: String, idade: Long) = File(ctx.cacheDir, pasta).listFiles().orEmpty()
            .filter { f -> agora - f.walk().maxOf { it.lastModified() } > idade }
        val inicio = agora - (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
        val raiz = ctx.cacheDir.listFiles().orEmpty().filter {
            it.name.startsWith("ocr_") && agora - it.lastModified() > dia / 24 ||
                it.name.startsWith("lu") && it.name.endsWith(".tmp") && it.lastModified() < inicio
        }
        (raiz + velhos("ferramentas", dia / 24) + velhos("compartilhar", dia) + velhos("abertos", 7 * dia) +
            velhos("office", 30 * dia) + velhos("dwg", 30 * dia)).forEach { it.deleteRecursively() }
    }

    /** Soma do conteúdo, para saber se o arquivo mudou mesmo quando o tamanho é igual. */
    fun soma(f: File): String {
        val c = java.util.zip.CRC32()
        f.inputStream().use { e -> val b = ByteArray(1 shl 16); while (true) { val n = e.read(b); if (n < 0) break; c.update(b, 0, n) } }
        return "%08x%x".format(c.value, f.length())
    }

    fun tamanhoLegivel(b: Long): String = when {
        b < 0 -> ""
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> "%.0f KB".format(b / 1024.0)
        b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0).replace('.', ',')
        else -> "%.1f GB".format(b / 1073741824.0).replace('.', ',')
    }

    /** Nome que serve para um arquivo, mesmo vindo de outro app. */
    fun nomeLimpo(nome: String) = nome.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim('.', ' ').ifBlank { "documento" }

    fun semExtensao(nome: String) = nome.substringBeforeLast('.', nome)
}
