// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Diálogo de escolha única, que fecha ao tocar. */
@Composable
fun <T> Escolha(titulo: String, opcoes: List<Pair<T, String>>, atual: T, aoFechar: () -> Unit, aoEscolher: (T) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Dialogo(aoFechar, title = { Text(titulo) }, confirmButton = { TextButton(aoFechar) { Text("Cancelar") } }, text = {
        Column {
            opcoes.forEach { (v, t) ->
                Row(
                    Modifier.fillMaxWidth().selectable(atual == v, role = Role.RadioButton) { aoEscolher(v); aoFechar() }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(atual == v, null)
                    Spacer(Modifier.width(14.dp))
                    Text(t, fontSize = 17.sp, color = cs.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    })
}

/** Linha que abre uma [Escolha]: o título e, embaixo, o que está valendo. */
@Composable
fun <T> LinhaEscolha(titulo: String, opcoes: List<Pair<T, String>>, atual: T, margem: Dp = 18.dp, corpo: Int = 18, aoEscolher: (T) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var aberta by remember { mutableStateOf(false) }
    if (aberta) Escolha(titulo, opcoes, atual, { aberta = false }, aoEscolher)
    Column(Modifier.fillMaxWidth().clickable { aberta = true }.padding(horizontal = margem, vertical = (corpo - 3).dp)) {
        Text(titulo, fontSize = corpo.sp, color = cs.onBackground)
        Text(opcoes.firstOrNull { it.first == atual }?.second ?: opcoes.first().second, fontSize = (corpo - 4).sp, color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
