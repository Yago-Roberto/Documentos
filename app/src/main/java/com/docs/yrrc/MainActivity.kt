// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.docs.yrrc.ui.ACAO_ESCANEAR
import com.docs.yrrc.ui.App
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.Tela
import com.docs.yrrc.ui.common.abrirEmJanela
import com.docs.yrrc.ui.theme.DocTheme

open class MainActivity : ComponentActivity() {
    internal val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm.janela = this is JanelaActivity
        // Uma janela à parte que o sistema fechou volta com o documento dela
        if (savedInstanceState == null || vm.janela && vm.atual == Tela.Inicio) vm.tratarIntent(intent)
        ShortcutManagerCompat.pushDynamicShortcut(this, ShortcutInfoCompat.Builder(this, "escanear")
            .setShortLabel("Escanear").setLongLabel("Escanear documento")
            .setIcon(IconCompat.createWithResource(this, R.drawable.ic_atalho_escanear))
            .setIntent(Intent(this, MainActivity::class.java).setAction(ACAO_ESCANEAR)).build())
        setContent { DocTheme { App(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Outro arquivo não pode tomar o lugar de um que tem mudanças por salvar
        val uri = vm.arquivoDe(intent)
        if (!vm.pendente) vm.tratarIntent(intent)
        else if (uri != null) abrirEmJanela(this, uri)
        else vm.avisar("Salve as mudanças deste documento antes.")
    }
}

/** Segunda janela, com um documento só, para ler dois lado a lado. */
class JanelaActivity : MainActivity()
