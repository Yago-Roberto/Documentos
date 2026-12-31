// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docs.yrrc.ui.common.BotaoIcone
import com.docs.yrrc.ui.common.G
import com.docs.yrrc.ui.common.vidro

/** Campo de busca do leitor, no alto da tela. */
@Composable
fun BarraBusca(texto: String, mudar: (String) -> Unit, fechar: () -> Unit, dica: String = "Pesquisar nos recentes") {
    val cs = MaterialTheme.colorScheme
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
    Row(
        Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().height(52.dp)
            .vidro(RoundedCornerShape(26.dp), tom = cs.surfaceContainerHigh, opacidade = 0.8f).padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotaoIcone(G.Back, fechar, tamanho = 40.dp)
        Box(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            if (texto.isEmpty()) Text(dica, color = cs.onSurfaceVariant, fontSize = 16.sp)
            BasicTextField(
                texto, mudar, singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = cs.onBackground, fontSize = 16.sp),
                cursorBrush = SolidColor(cs.primary),
                modifier = Modifier.fillMaxWidth().focusRequester(foco),
            )
        }
        if (texto.isNotEmpty()) BotaoIcone(G.Close, { mudar("") }, tamanho = 40.dp)
    }
}
