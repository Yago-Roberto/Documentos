// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.conv

/** Pedaço de texto com a mesma aparência. */
data class Trecho(
    val texto: String,
    val negrito: Boolean = false,
    val italico: Boolean = false,
    val sublinhado: Boolean = false,
    val riscado: Boolean = false,
    val codigo: Boolean = false,
    val link: String? = null,
    /** Cor RGB, ou null para a cor normal do texto. */
    val cor: Int? = null,
    /** Tamanho em pontos, ou null para o tamanho do estilo. */
    val tamanho: Float? = null,
) {
    fun mesmoEstilo(o: Trecho) = copy(texto = "") == o.copy(texto = "")
}

enum class Alinhar { ESQUERDA, CENTRO, DIREITA }
enum class Lista { MARCADOR, NUMERO }

sealed interface Bloco

data class Paragrafo(
    val trechos: List<Trecho>,
    /** 0 é texto normal; de 1 a 6, título. */
    val nivel: Int = 0,
    val lista: Lista? = null,
    val recuo: Int = 0,
    val alinhar: Alinhar = Alinhar.ESQUERDA,
    val citacao: Boolean = false,
    val codigo: Boolean = false,
    /** Primeiro item de uma lista numerada nova. */
    val iniciaLista: Boolean = false,
) : Bloco {
    val texto get() = trechos.joinToString("") { it.texto }
}

data class Tabela(val linhas: List<List<List<Trecho>>>, val cabecalho: Boolean = false) : Bloco {
    val colunas get() = linhas.maxOfOrNull { it.size } ?: 0
    fun textos(): List<List<String>> = linhas.map { l -> l.map { c -> c.joinToString("") { it.texto }.trim() } }
}

/** Imagem com o tamanho em que aparece, em pontos. */
class Figura(val bytes: ByteArray, val ext: String, val largura: Float, val altura: Float) : Bloco

data object QuebraPagina : Bloco
data object Regua : Bloco

class Doc(val blocos: List<Bloco>, val titulo: String = "", val larguraPt: Float = 595f, val alturaPt: Float = 842f)

/** Junta trechos vizinhos com o mesmo estilo e tira os vazios. */
fun compactar(l: List<Trecho>): List<Trecho> {
    val r = ArrayList<Trecho>()
    for (t in l) {
        if (t.texto.isEmpty()) continue
        val u = r.lastOrNull()
        if (u != null && u.mesmoEstilo(t)) r[r.size - 1] = u.copy(texto = u.texto + t.texto) else r += t
    }
    return r
}

fun aparar(l: List<Trecho>): List<Trecho> {
    val r = compactar(l).toMutableList()
    while (r.isNotEmpty() && r.first().texto.isBlank()) r.removeAt(0)
    while (r.isNotEmpty() && r.last().texto.isBlank()) r.removeAt(r.lastIndex)
    if (r.isNotEmpty()) {
        r[0] = r[0].copy(texto = r[0].texto.trimStart())
        r[r.lastIndex] = r.last().let { it.copy(texto = it.texto.trimEnd()) }
    }
    return r
}

/** Escapa texto para XML e tira os caracteres de controle que o XML 1.0 proíbe. */
fun xml(s: String): String = buildString(s.length + 16) {
    var i = 0
    while (i < s.length) {
        val c = s.codePointAt(i)
        i += Character.charCount(c)
        when {
            c == '&'.code -> append("&amp;")
            c == '<'.code -> append("&lt;")
            c == '>'.code -> append("&gt;")
            c == '"'.code -> append("&quot;")
            c == 9 || c == 10 || c == 13 || c in 0x20..0xD7FF || c in 0xE000..0xFFFD || c in 0x10000..0x10FFFF -> appendCodePoint(c)
        }
    }
}

/** Largura e altura em pixels de um PNG, JPEG, GIF ou BMP, lendo só o cabeçalho. */
fun medirImagem(b: ByteArray): Pair<Int, Int>? {
    fun u(i: Int) = b[i].toInt() and 0xFF
    if (b.size > 24 && u(0) == 0x89 && u(1) == 0x50)
        return ((u(16) shl 24) or (u(17) shl 16) or (u(18) shl 8) or u(19)) to ((u(20) shl 24) or (u(21) shl 16) or (u(22) shl 8) or u(23))
    if (b.size > 10 && u(0) == 0x47 && u(1) == 0x49) return (u(6) or (u(7) shl 8)) to (u(8) or (u(9) shl 8))
    if (b.size > 26 && u(0) == 0x42 && u(1) == 0x4D)
        return (u(18) or (u(19) shl 8) or (u(20) shl 16)) to (u(22) or (u(23) shl 8) or (u(24) shl 16))
    if (b.size > 4 && u(0) == 0xFF && u(1) == 0xD8) {
        var i = 2
        while (i + 9 < b.size) {
            if (u(i) != 0xFF) { i++; continue }
            val m = u(i + 1)
            if (m == 0xFF) { i++; continue }
            if (m in 0xC0..0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC)
                return ((u(i + 7) shl 8) or u(i + 8)) to ((u(i + 5) shl 8) or u(i + 6))
            if (m == 0x01 || m in 0xD0..0xD9) { i += 2; continue }
            i += 2 + ((u(i + 2) shl 8) or u(i + 3))
        }
    }
    return null
}

/** Extensão de uma imagem pelos primeiros bytes, ou null se não for um formato que o Word e os navegadores leem. */
fun extImagem(b: ByteArray): String? = when {
    b.size < 8 -> null
    b[0] == 0x89.toByte() && b[1] == 0x50.toByte() -> "png"
    b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
    b[0] == 0x47.toByte() && b[1] == 0x49.toByte() -> "gif"
    else -> null
}

/** Figura no tamanho natural (96 pixels por polegada), sem passar da largura útil da página. */
fun figuraDe(b: ByteArray, larguraMax: Float = 451f): Figura? {
    val e = extImagem(b) ?: return null
    val (w, h) = medirImagem(b) ?: return null
    if (w <= 0 || h <= 0) return null
    val wp = w * 0.75f
    val k = if (wp > larguraMax) larguraMax / wp else 1f
    return Figura(b, e, wp * k, h * 0.75f * k)
}
