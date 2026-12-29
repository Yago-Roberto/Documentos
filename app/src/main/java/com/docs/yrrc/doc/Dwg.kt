// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import android.content.Context
import com.docs.yrrc.data.Arquivos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Desenhos DWG pela LibreDWG (GPL-3.0-or-later): o DWG vira DXF, e o DXF vai para o LibreOffice,
 * que faz o PDF para o leitor.
 */
object Dwg {
    private val carregada: Boolean by lazy { runCatching { System.loadLibrary("docdwg") }.isSuccess }

    @JvmStatic private external fun paraDxfNativo(entrada: String, saida: String): Int

    /** Converte um DWG para DXF. Lança uma exceção com uma mensagem para a pessoa se não der. */
    suspend fun paraDxf(entrada: File, saida: File): Unit = withContext(Dispatchers.IO) {
        if (!carregada) throw IllegalStateException("A leitura de DWG não está neste APK.")
        saida.parentFile?.mkdirs(); saida.delete()
        val erro = synchronized(this@Dwg) { paraDxfNativo(entrada.absolutePath, saida.absolutePath) }
        // Códigos abaixo de 128 são avisos da LibreDWG; o desenho foi lido
        if (erro >= 128 || !saida.exists() || saida.length() == 0L)
            throw IllegalStateException("Não foi possível ler este DWG (código $erro). Versões muito novas do AutoCAD podem não abrir.")
    }

    /** PDF para mostrar um DWG ou DXF no leitor, guardado no cache. */
    suspend fun pdfParaLeitura(ctx: Context, local: File): File {
        val pasta = File(ctx.cacheDir, "dwg").apply { mkdirs() }
        val chave = local.parentFile?.name.orEmpty() + "_" + withContext(Dispatchers.IO) { Arquivos.soma(local) }
        val dir = File(pasta, chave)
        val dxf = File(dir, Arquivos.semExtensao(local.name).take(60) + ".dxf")
        if (!(dxf.exists() && dxf.length() > 0)) {
            pasta.listFiles()?.filter { it.name.startsWith(local.parentFile?.name.orEmpty() + "_") }?.forEach { it.deleteRecursively() }
            dir.mkdirs()
            val bruto = File(dir, "bruto.dxf")
            if (com.docs.yrrc.data.Tipo.extensao(local.name) == "dwg") paraDxf(local, bruto)
            else withContext(Dispatchers.IO) { local.copyTo(bruto, overwrite = true) }
            withContext(Dispatchers.IO) { coresParaPapel(bruto, dxf); bruto.delete() }
        }
        val pdf = LibreOffice.pdfParaLeitura(ctx, dxf)
        val grosso = File(dir, "leitura.pdf")
        if (grosso.exists() && grosso.length() > 0) return grosso
        return runCatching { Mu.run { engrossar(pdf, grosso) }; grosso }.getOrElse { grosso.delete(); pdf }
    }

    private val traco = Regex("(?m)(^|\\s)(0?\\.[0-9]+|0) w(?=\\s)")

    /** O traço padrão do CAD sai com 0,1 ponto e quase some na tela: aumenta os mais finos, só na cópia de leitura. */
    private fun engrossar(origem: File, destino: File) {
        val d = com.artifex.mupdf.fitz.Document.openDocument(origem.absolutePath) as com.artifex.mupdf.fitz.PDFDocument
        try {
            for (i in 0 until d.countPages()) {
                val c = d.findPage(i).get("Contents")
                if (c.isNull || c.isArray) continue
                val t = String(c.readStream(), Charsets.ISO_8859_1)
                val n = traco.replace(t) { m -> if (m.groupValues[2].toFloat() < 0.6f) m.groupValues[1] + "0.6 w" else m.value }
                val b = com.artifex.mupdf.fitz.Buffer()
                b.writeBytes(n.toByteArray(Charsets.ISO_8859_1))
                c.writeStream(b)
            }
            d.save(destino.absolutePath, "compress")
        } finally { d.destroy() }
    }

    /**
     * O CAD desenha linhas claras em fundo preto, que somem na página branca. Troca as cores claras
     * da paleta (código 62 do DXF) por versões escuras, só na cópia usada para leitura.
     */
    internal fun coresParaPapel(origem: File, destino: File) {
        val l1 = Charsets.ISO_8859_1 // guarda os bytes como estão, qualquer que seja a codificação
        origem.bufferedReader(l1).use { r ->
            destino.bufferedWriter(l1).use { w ->
                if (r.markSupported()) { r.mark(32); val b = CharArray(18); val n = r.read(b); r.reset()
                    if (n > 0 && String(b, 0, n).startsWith("AutoCAD Binary")) { r.copyTo(w); return } }
                while (true) {
                    val codigo = r.readLine() ?: break
                    val valor = r.readLine()
                    w.write(codigo); w.write("\n")
                    if (valor == null) break
                    w.write(if (codigo.trim() == "62") corEscura(valor) else valor); w.write("\n")
                }
            }
        }
    }

    private fun corEscura(v: String): String {
        val n = v.trim().toIntOrNull() ?: return v
        // Camada desligada tem cor negativa; o sinal precisa continuar
        val c = when (kotlin.math.abs(n)) {
            2, 50, 51 -> 54; 3, 90, 91 -> 94; 4, 130, 131 -> 134; 7, 9, 253, 254, 255 -> 250
            else -> return v
        }
        return "%6d".format(if (n < 0) -c else c)
    }
}
