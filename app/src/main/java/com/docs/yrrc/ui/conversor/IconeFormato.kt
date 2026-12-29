// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.conversor

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.docs.yrrc.conv.Fmt
import com.docs.yrrc.conv.Grupo
import com.docs.yrrc.ui.common.G

/** Um desenho para cada formato de saída. */
internal fun iconeDo(id: String): G = when (id) {
    "pdf" -> G.Pages
    "docx" -> G.Memo
    "odt" -> G.Noticia
    "rtf" -> G.Rico
    "md" -> G.Lista
    "html" -> G.Globo
    "epub" -> G.Livro
    "txt" -> G.Text
    "xlsx" -> G.Grade
    "ods" -> G.Calculo
    "csv" -> G.Dados
    "json" -> G.Colchetes
    "pptx" -> G.Quadro
    "odp" -> G.Slide
    "jpg" -> G.Foto
    "png" -> G.Image
    "webp" -> G.Fotos
    "svg" -> G.Formas
    "dxf" -> G.Planta
    "odg" -> G.Desenho
    "srt" -> G.Legenda
    "vtt" -> G.Fala
    else -> error("Formato sem ícone: $id")
}

/** Fundo e desenho da bolinha: uma cor da paleta do sistema para cada família. */
@Composable
internal fun coresDo(f: Fmt): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (f.grupo) {
        Grupo.DOCUMENTO -> cs.primaryContainer to cs.onPrimaryContainer
        Grupo.IMAGEM -> cs.tertiaryContainer to cs.onTertiaryContainer
        Grupo.TABELA -> cs.primary to cs.onPrimary
        Grupo.DESENHO -> cs.tertiary to cs.onTertiary
        Grupo.APRESENTACAO -> cs.secondary to cs.onSecondary
        Grupo.LEGENDA -> cs.secondaryContainer to cs.onSecondaryContainer
    }
}
