// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import com.artifex.mupdf.fitz.Buffer
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.PDFPage

/** O que sai do arquivo. */
data class Limpar(
    /** Título, autor, programa, datas e dados da câmera nas fotos. */
    val dados: Boolean = true,
    /** Notas, marcações e desenhos. O texto escrito na página e os carimbos ficam, porque fazem parte dela. */
    val comentarios: Boolean = true,
    /** Arquivos anexados e scripts. */
    val anexos: Boolean = true,
)

/** O que foi encontrado e tirado. */
data class Achados(
    val dados: List<String> = emptyList(), val comentarios: Int = 0, val anexos: Int = 0, val scripts: Int = 0,
    /** Imagens com dados da câmera, como o lugar da foto. */
    val fotos: Int = 0,
) {
    val vazio get() = this == Achados()

    /** "Saiu: título, autor, 2 comentários e 1 anexo". */
    fun frase(): String {
        fun n(n: Int, um: String, varios: String) = if (n == 0) null else if (n == 1) "1 $um" else "$n $varios"
        val l = dados + listOfNotNull(n(fotos, "foto", "fotos")?.let { "dados da câmera de $it" },
            n(comentarios, "comentário", "comentários"), n(anexos, "anexo", "anexos"), n(scripts, "script", "scripts"))
        return when (l.size) {
            0 -> "Não havia nada escondido"
            1 -> "Saiu: ${l[0]}"
            else -> "Saiu: ${l.dropLast(1).joinToString(", ")} e ${l.last()}"
        }
    }
}

/** Tira de um PDF o que não aparece ao ler. Deve ser chamado dentro de [Mu.run]. */
object Limpeza {
    private val INFO = listOf("Title" to "título", "Author" to "autor", "Subject" to "assunto", "Keywords" to "palavras-chave",
        "Creator" to "programa", "Producer" to "programa", "CreationDate" to "datas", "ModDate" to "datas")

    private val ANEXOS = setOf(PDFAnnotation.TYPE_FILE_ATTACHMENT, PDFAnnotation.TYPE_SOUND, PDFAnnotation.TYPE_MOVIE,
        PDFAnnotation.TYPE_RICH_MEDIA, PDFAnnotation.TYPE_SCREEN, PDFAnnotation.TYPE_3D)
    private val FICAM = setOf(PDFAnnotation.TYPE_LINK, PDFAnnotation.TYPE_WIDGET, PDFAnnotation.TYPE_FREE_TEXT, PDFAnnotation.TYPE_STAMP,
        PDFAnnotation.TYPE_POPUP, PDFAnnotation.TYPE_WATERMARK, PDFAnnotation.TYPE_PRINTER_MARK, PDFAnnotation.TYPE_TRAP_NET)

    /** Tira a chave e diz se ela existia. */
    private fun tirar(o: PDFObject, k: String): Boolean = !o.get(k).isNull.also { nulo -> if (!nulo) o.delete(k) }

    /** Uma ação que roda um script ou abre um programa. */
    private fun perigosa(a: PDFObject) = a.isDictionary && a.get("S").let { it.isName && it.asName() in listOf("JavaScript", "Launch") }

    /** Tira de um JPEG os trechos com dados da câmera, da edição e os comentários. A imagem e as cores ficam iguais. Nulo se não havia nada. */
    internal fun jpegSemDados(b: ByteArray): ByteArray? {
        fun u(i: Int) = b[i].toInt() and 0xFF
        if (b.size < 4 || u(0) != 0xFF || u(1) != 0xD8) return null
        val r = java.io.ByteArrayOutputStream(b.size).apply { write(b, 0, 2) }
        var i = 2; var tirou = false
        while (i + 3 < b.size) {
            if (u(i) != 0xFF) return null
            val m = u(i + 1)
            if (m == 0xFF) { i++; continue }
            // Daqui em diante é a imagem
            if (m == 0xDA) { r.write(b, i, b.size - i); return if (tirou) r.toByteArray() else null }
            val fim = i + 2 + (u(i + 2) shl 8 or u(i + 3))
            if (fim > b.size) return null
            // APP1 é Exif e XMP, APP13 é do Photoshop e FE é comentário
            if (m == 0xE1 || m == 0xED || m == 0xFE) tirou = true else r.write(b, i, fim - i)
            i = fim
        }
        return null
    }

    private fun foto(o: PDFObject): Boolean {
        if (!o.isStream || o.get("Subtype").let { !it.isName || it.asName() != "Image" }) return false
        val f = o.get("Filter").let { if (it.isArray && it.size() == 1) it.get(0) else it }
        if (!f.isName || f.asName() != "DCTDecode") return false
        val limpa = jpegSemDados(o.readRawStream()) ?: return false
        o.writeRawStream(Buffer().apply { writeBytes(limpa) })
        return true
    }

    /** Quantos nomes há numa árvore de nomes. */
    private fun contar(o: PDFObject, nivel: Int = 0): Int {
        if (!o.isDictionary) return 0
        var n = o.get("Names").let { if (it.isArray) it.size() / 2 else 0 }
        val l = o.get("Kids")
        if (l.isArray && nivel < 16) for (k in 0 until l.size()) n += contar(l.get(k), nivel + 1)
        return n
    }

    fun limpar(d: PDFDocument, o: Limpar): Achados {
        val dados = mutableListOf<String>()
        var comentarios = 0; var anexos = 0; var scripts = 0; var fotos = 0
        val raiz = d.trailer.get("Root")
        if (o.anexos && !raiz.get("Collection").isNull)
            throw IllegalStateException("Este PDF é um pacote com outros arquivos dentro. Sem eles não sobraria nada.")

        for (i in 0 until d.countPages()) {
            if (d.findPage(i).get("Annots").isNull) continue
            val p = d.loadPage(i) as PDFPage
            try {
                var mudou = false
                for (a in p.annotations.orEmpty()) {
                    val anexo = a.type in ANEXOS
                    if (if (anexo) o.anexos else o.comentarios && a.type !in FICAM) {
                        if (anexo) anexos++ else comentarios++
                        p.deleteAnnotation(a); mudou = true
                    // Quem escreveu e quando. Num campo de formulário, T é o nome dele
                    } else if (o.dados && a.type != PDFAnnotation.TYPE_WIDGET) for (k in listOf("T", "M", "CreationDate", "NM", "Subj")) tirar(a.getObject(), k)
                }
                if (mudou) p.update()
            } finally { p.destroy() }
        }
        if (o.dados) {
            val info = d.trailer.get("Info")
            if (info.isDictionary) {
                for ((k, nome) in INFO) { val v = info.get(k); if (v.isString && v.asString().isNotBlank() && nome !in dados) dados += nome }
                d.trailer.delete("Info")
            }
        }
        if (o.anexos) {
            val n = raiz.get("Names")
            if (n.isDictionary) {
                anexos += contar(n.get("EmbeddedFiles")); scripts += contar(n.get("JavaScript"))
                tirar(n, "EmbeddedFiles"); tirar(n, "JavaScript")
            }
            if (perigosa(raiz.get("OpenAction"))) { scripts++; raiz.delete("OpenAction") }
        }
        var outros = false
        for (i in 1 until d.countObjects()) {
            val x = d.newIndirect(i, 0)
            // Um objeto estragado que ninguém usa não impede a limpeza do resto
            if (!runCatching { x.isDictionary }.getOrDefault(false)) continue
            if (o.dados) {
                for (k in listOf("Metadata", "PieceInfo", "LastModified", "Thumb")) if (tirar(x, k)) outros = true
                if (foto(x)) fotos++
            }
            if (o.anexos) {
                tirar(x, "AF")
                if (tirar(x, "AA")) scripts++
                if (perigosa(x.get("A"))) { x.delete("A"); scripts++ }
            }
        }
        if (outros && dados.isEmpty()) dados += "dados do programa que fez o arquivo"
        return Achados(dados, comentarios, anexos, scripts, fotos)
    }
}
