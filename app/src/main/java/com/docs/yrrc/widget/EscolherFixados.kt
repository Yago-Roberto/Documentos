// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.widget

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.docs.yrrc.data.Fixados
import kotlinx.coroutines.launch

/** O + do widget: escolhe arquivos no seletor do sistema e volta para a tela inicial, sem abrir o app. */
class EscolherFixados : ComponentActivity() {
    private val escolher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l ->
        if (l.isEmpty()) finish() else lifecycleScope.launch {
            Toast.makeText(applicationContext, Fixados.resultado(Fixados.fixar(applicationContext, l), l.size), Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) escolher.launch(arrayOf("*/*"))
    }
}
