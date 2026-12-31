// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.widget

import androidx.annotation.DrawableRes
import com.docs.yrrc.R
import com.docs.yrrc.ui.Ferramenta
import com.docs.yrrc.ui.common.G

/** O que cabe no widget de ferramentas rápidas. O nome de cada um fica guardado, então não mude. */
enum class Atalho(val rotulo: String, @param:DrawableRes val desenho: Int, val g: G, val ferramenta: Ferramenta? = null) {
    ESCANEAR("Escanear", R.drawable.widget_ic_escanear, G.Camera),
    BUSCAR("Pesquisar", R.drawable.widget_ic_buscar, G.Search),
    JUNTAR("Juntar", R.drawable.widget_ic_juntar, G.Merge, Ferramenta.JUNTAR),
    CONVERTER("Converter", R.drawable.widget_ic_converter, G.Convert),
    ASSINAR("Assinar", R.drawable.widget_ic_assinar, G.Sign, Ferramenta.ASSINAR),
    COMPRIMIR("Comprimir", R.drawable.widget_ic_comprimir, G.Compress, Ferramenta.COMPRIMIR),
    TEXTO("Ler texto", R.drawable.widget_ic_texto, G.Ocr, Ferramenta.OCR),
    FOTOS("Fotos", R.drawable.widget_ic_fotos, G.Image, Ferramenta.IMAGENS_PDF),
    ABRIR("Abrir", R.drawable.widget_ic_abrir, G.Pages),
    DIVIDIR("Dividir", R.drawable.widget_ic_dividir, G.Split, Ferramenta.DIVIDIR),
    ORGANIZAR("Organizar", R.drawable.widget_ic_organizar, G.Reorder, Ferramenta.ORGANIZAR),
    PREENCHER("Preencher", R.drawable.widget_ic_formulario, G.Form, Ferramenta.FORMULARIO);

    /** Nome completo, para a tela de escolha e o leitor de tela. */
    val titulo get() = ferramenta?.titulo ?: when (this) { ABRIR -> "Abrir arquivo"; CONVERTER -> "Converter arquivos"; else -> rotulo }

    companion object {
        /** Quantos cabem no maior tamanho do widget. */
        const val MAXIMO = 8
        val PADRAO = entries.take(MAXIMO)
    }
}
