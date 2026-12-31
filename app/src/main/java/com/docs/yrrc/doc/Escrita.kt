// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.doc

import com.artifex.mupdf.fitz.Font
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.PDFPage
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** O que é escrito por cima de todas as páginas de um PDF. */
sealed interface Escrita {
    /** Marca-d'água com [texto] ou com os bytes de uma [imagem] PNG, no meio de cada página. */
    class Marca(
        val texto: String, val imagem: ByteArray? = null,
        /** De um canto ao outro da página. */
        val inclinada: Boolean = true,
        /** Que parte da página ela ocupa, de 0 a 1. */
        val tamanho: Float = 0.7f,
        /** De 0, que não aparece, a 1, que cobre a página. */
        val forca: Float = 0.2f,
        val cor: FloatArray = floatArrayOf(0.4f, 0.4f, 0.4f),
    ) : Escrita {
        val vazia get() = imagem == null && texto.isBlank()
    }

    /** Textos à esquerda, no meio e à direita. Os [CAMPOS] são trocados em cada página. */
    data class Cabecalho(
        val alto: List<String> = listOf("", "", ""),
        val pe: List<String> = listOf("", "", ""),
        val letra: Float = 10f,
        /** A primeira página fica sem nada, como a capa de um relatório. */
        val pularCapa: Boolean = false,
        /** O que entra no lugar de {data}. */
        val data: String = "",
        /** O que entra no lugar de {arquivo}. */
        val arquivo: String = "",
    ) : Escrita {
        val vazio get() = (alto + pe).all { it.isBlank() }
    }

    companion object {
        val CAMPOS = listOf("{página}", "{total}", "{data}", "{arquivo}")
    }
}

/** Escreve marca-d'água, cabeçalho e rodapé. Deve ser chamado dentro de [Mu.run]. */
object Escritor {
    /** Distância do texto até as bordas da página. */
    private const val BORDA = 28f

    private const val ALTOS = "€\u0000‚ƒ„…†‡ˆ‰Š‹Œ\u0000Ž\u0000\u0000‘’“”•–—˜™š›œ\u0000žŸ"

    /** O texto nos códigos do Windows, em hexadecimal, que as fontes padrão do PDF entendem. */
    internal fun letras(s: String): String = buildString {
        for (c in s) {
            val n = when {
                c in ' '..'~' || c in '\u00A0'..'\u00FF' -> c.code
                c != '\u0000' && c in ALTOS -> 0x80 + ALTOS.indexOf(c)
                else -> throw IllegalStateException("A letra $c não pode ser usada aqui.")
            }
            append("%02X".format(Locale.ROOT, n))
        }
    }

    /** A primeira letra que as fontes do PDF não têm, ou nulo se o texto serve. */
    fun problema(s: String): String? = runCatching { letras(s); null }.getOrElse { it.message }

    private fun n(v: Float) = "%.4f".format(Locale.ROOT, v)

    /** Quanto o texto ocupa numa letra de tamanho 1. */
    private fun largura(f: Font, s: String): Float = s.sumOf { f.advanceGlyph(f.encodeCharacter(it.code)).toDouble() }.toFloat()

    private fun fonte(d: PDFDocument, nome: String): PDFObject = d.addObject(d.newDictionary().apply {
        put("Type", d.newName("Font")); put("Subtype", d.newName("Type1"))
        put("BaseFont", d.newName(nome)); put("Encoding", d.newName("WinAnsiEncoding"))
    })

    /**
     * Acrescenta o [trecho] ao conteúdo da página. Nele, a origem é o canto de baixo à esquerda de como a página é
     * vista, mesmo girada. Cada recurso tem a categoria, o nome e o objeto.
     */
    private fun por(d: PDFDocument, abre: PDFObject, pg: PDFPage, tipo: String, trecho: String, recursos: List<Triple<String, String, PDFObject>>) {
        val b = pg.bounds
        val h = b.y1 - b.y0
        val v = Matrix.Inverted(pg.transform)
        fun ponto(x: Float, y: Float) = floatArrayOf((b.x0 + x) * v.a + (b.y0 + y) * v.c + v.e, (b.x0 + x) * v.b + (b.y0 + y) * v.d + v.f)
        val o = ponto(0f, h); val dx = ponto(1f, h); val dy = ponto(0f, h - 1f)
        val s = "Q\nq /Artifact <</Type/Pagination/Subtype/$tipo>> BDC " +
            listOf(dx[0] - o[0], dx[1] - o[1], dy[0] - o[0], dy[1] - o[1], o[0], o[1]).joinToString(" ", transform = ::n) + " cm\n$trecho\nEMC Q\n"
        val obj = pg.getObject()
        // Os recursos podem ser os mesmos de outras páginas: cada uma ganha a sua lista
        fun copia(x: PDFObject): PDFObject = d.newDictionary().also { c -> if (x.isDictionary) copiarChaves(x, c) }
        val res = copia(obj.getInheritable("Resources"))
        for ((categoria, nome, x) in recursos) res.put(categoria, copia(res.get(categoria)).apply { put(nome, x) })
        obj.put("Resources", res)
        val l = d.newArray()
        l.push(abre)
        val c = obj.get("Contents")
        if (c.isArray) for (i in 0 until c.size()) l.push(c.get(i)) else if (!c.isNull) l.push(c)
        l.push(d.addStream(s))
        obj.put("Contents", l)
    }

    private fun copiarChaves(de: PDFObject, para: PDFObject) {
        // O iterador de um dicionário devolve as chaves
        for (k in de) if (k.isName) para.put(k, de.get(k))
    }

    private fun marca(d: PDFDocument, m: Escrita.Marca, paginas: List<Int>) {
        val abre = d.addStream("q\n")
        val veu = d.addObject(d.newDictionary().apply { put("Type", d.newName("ExtGState")); put("ca", m.forca); put("CA", m.forca) })
        val texto = m.texto.trim()
        val img = m.imagem?.let(::Image)
        val nomeFonte = "Helvetica-Bold"
        // Na imagem, a proporção; no texto, a largura numa letra de tamanho 1
        val medida: Float; val recurso: Triple<String, String, PDFObject>
        if (img != null) {
            medida = img.height.toFloat() / max(1, img.width)
            recurso = Triple("XObject", "DocMarca", d.addImage(img))
        } else {
            medida = Font(nomeFonte).let { f -> try { largura(f, texto) } finally { f.destroy() } }.coerceAtLeast(0.01f)
            recurso = Triple("Font", "DocMarca", fonte(d, nomeFonte))
        }
        try {
            for (p in paginas) {
                val pg = d.loadPage(p) as PDFPage
                try {
                    val b = pg.bounds; val w = b.x1 - b.x0; val h = b.y1 - b.y0
                    val g = if (m.inclinada) atan2(h, w) else 0f
                    val vao = if (m.inclinada) hypot(w, h) else w
                    var s = "/DocVeu gs " + listOf(cos(g), sin(g), -sin(g), cos(g), w / 2, h / 2).joinToString(" ", transform = ::n) + " cm "
                    if (img != null) {
                        val lado = min(m.tamanho * w, m.tamanho * h / medida.coerceAtLeast(0.001f))
                        s += "${n(lado)} 0 0 ${n(lado * medida)} ${n(-lado / 2)} ${n(-lado * medida / 2)} cm /DocMarca Do"
                    } else {
                        // Uma palavra curta não vira um letreiro mais alto que a página
                        val letra = min(m.tamanho * vao / medida, min(w, h) * 0.4f * m.tamanho)
                        s += m.cor.joinToString(" ", transform = ::n) + " rg BT /DocMarca ${n(letra)} Tf ${n(-medida * letra / 2)} ${n(-letra * 0.35f)} Td <${letras(texto)}> Tj ET"
                    }
                    por(d, abre, pg, "Watermark", s, listOf(Triple("ExtGState", "DocVeu", veu), recurso))
                } finally { pg.destroy() }
            }
        } finally { img?.destroy() }
    }

    private fun cabecalho(d: PDFDocument, c: Escrita.Cabecalho, paginas: List<Int>, total: Int) {
        val abre = d.addStream("q\n")
        val obj = fonte(d, "Helvetica")
        val f = Font("Helvetica")
        try {
            for (p in paginas) {
                if (c.pularCapa && p == 0) continue
                val pg = d.loadPage(p) as PDFPage
                try {
                    val b = pg.bounds; val w = b.x1 - b.x0; val h = b.y1 - b.y0
                    for ((textos, emCima) in listOf(c.alto to true, c.pe to false)) {
                        var s = "0 g"; var tem = false
                        textos.forEachIndexed { lado, cru ->
                            if (cru.isBlank()) return@forEachIndexed
                            val t = cru.trim().replace("{página}", "${p + 1}").replace("{total}", "$total")
                                .replace("{data}", c.data).replace("{arquivo}", c.arquivo)
                            val l = largura(f, t)
                            // Um texto mais largo que a página encolhe até caber
                            val letra = min(c.letra, max(w - 2 * BORDA, 10f) / l.coerceAtLeast(0.01f))
                            val x = when (lado) { 0 -> BORDA; 1 -> (w - l * letra) / 2; else -> w - BORDA - l * letra }
                            val y = if (emCima) h - BORDA - letra * 0.7f else BORDA
                            s += " BT /DocCabecalho ${n(letra)} Tf ${n(x)} ${n(y)} Td <${letras(t)}> Tj ET"
                            tem = true
                        }
                        if (tem) por(d, abre, pg, if (emCima) "Header" else "Footer", s, listOf(Triple("Font", "DocCabecalho", obj)))
                    }
                } finally { pg.destroy() }
            }
        } finally { f.destroy() }
    }

    /** Escreve em todas as páginas de um documento aberto, ou só na [pagina]. */
    fun escrever(d: PDFDocument, o: Escrita, pagina: Int? = null) {
        val total = d.countPages()
        val l = pagina?.let(::listOf) ?: (0 until total).toList()
        when (o) { is Escrita.Marca -> marca(d, o, l); is Escrita.Cabecalho -> cabecalho(d, o, l, total) }
    }
}
