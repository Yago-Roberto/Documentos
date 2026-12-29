// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.lerp
import com.docs.yrrc.ui.theme.tipografia
import org.junit.Test

class TemaTest {
    /** Os campos com rótulo animam entre estes dois estilos; unidades misturadas fechavam o app no Dividir. */
    @Test fun rotuloDoCampoAnimaSemErro() {
        val t = tipografia(FontFamily.Default)
        lerp(t.bodyLarge, t.bodySmall, 0.5f)
    }
}
