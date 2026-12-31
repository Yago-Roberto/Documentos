// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.scanner

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.docs.yrrc.doc.Conversor
import com.docs.yrrc.scan.Saida
import com.docs.yrrc.ui.AppViewModel
import com.docs.yrrc.ui.common.CampoLinha
import com.docs.yrrc.ui.common.Cartao
import com.docs.yrrc.ui.common.Divisoria
import com.docs.yrrc.ui.common.GrupoOpcoes
import com.docs.yrrc.ui.common.LinhaChave
import com.docs.yrrc.ui.common.RotuloSecao
import com.docs.yrrc.ui.common.compartilharUris
import com.docs.yrrc.ui.tools.Esqueleto
import com.docs.yrrc.ui.tools.gravarEm
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Nome, formato e destino da digitalização. */
@Composable
fun TelaSalvar(vm: AppViewModel) {
    val e = vm.scanner
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val sugerido = remember { "Digitalização " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH'h'mm")) }
    var nome by rememberSaveable { mutableStateOf(sugerido) }
    var saida by rememberSaveable { mutableStateOf(Saida.PDF) }
    var pesquisavel by rememberSaveable { mutableStateOf(false) }
    var a4 by rememberSaveable { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    // O que já foi gerado serve de novo se nada mudou: compartilhar e depois salvar não repete a espera
    var feito by remember { mutableStateOf<Pair<Any, List<File>>?>(null) }
    val limpo = nome.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimEnd('.').take(120).ifBlank { sugerido }

    fun terminar(aviso: String, abrir: Uri?) {
        e.limpar(); vm.sairDoScanner()
        if (abrir != null) vm.avisar(aviso, "Abrir") { vm.abrir(abrir, persistir = true) } else vm.avisar(aviso)
    }

    fun gerar(depois: suspend (List<File>) -> Unit) {
        escopo.launch {
            ocupado = "Preparando"
            try {
                val chave = listOf(limpo, saida, pesquisavel, a4, e.paginas.toList())
                val l = feito?.takeIf { it.first == chave && it.second.all(File::exists) }?.second
                    ?: e.gerar(saida, limpo, pesquisavel, a4) { ocupado = it }.also { feito = chave to it }
                depois(l)
            } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (x: Throwable) {
                vm.avisar(Conversor.mensagem(x))
            } finally { ocupado = null }
        }
    }

    val salvarPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        val f = feito?.second?.singleOrNull()
        if (dest != null && f != null) escopo.launch {
            ocupado = "Salvando"
            val ok = runCatching { withContext(Dispatchers.IO) { gravarEm(ctx, f, dest) } }.isSuccess
            ocupado = null
            if (ok) { vm.registrarSalvo(dest); terminar("PDF salvo", dest) } else vm.avisar("Não foi possível salvar neste lugar")
        }
    }

    Esqueleto("Salvar digitalização", null, { vm.voltar() }, null, true, {}, ocupado, pe = {
        Column(Modifier.imePadding()) {
            ocupado?.let { Text(it, Modifier.padding(horizontal = 24.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val m = Modifier.weight(1f).height(54.dp); val livre = ocupado == null && e.paginas.isNotEmpty()
                FilledTonalButton({
                    gerar { l -> compartilharUris(ctx, l.map { FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", it) }, if (saida == Saida.PDF) "application/pdf" else "image/jpeg") }
                }, m, enabled = livre) { Text("Compartilhar", fontSize = 16.sp, maxLines = 1) }
                Button({
                    gerar { l ->
                        if (saida == Saida.PDF) salvarPdf.launch(l.single().name)
                        else {
                            val n = withContext(Dispatchers.IO) { l.count { salvarNaGaleria(ctx, it) } }
                            if (n == l.size) terminar(if (n == 1) "Imagem salva na galeria" else "$n imagens salvas na galeria", null)
                            else vm.avisar("Só $n de ${l.size} imagens foram salvas")
                        }
                    }
                }, m, enabled = livre) { Text("Salvar", fontSize = 16.sp) }
            }
        }
    }) {
        Cartao {
            CampoLinha(nome, { nome = it }, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp), dica = "Nome do arquivo", nome = "Nome do arquivo")
        }
        val n = e.paginas.size
        RotuloSecao("Formato")
        GrupoOpcoes(listOf(Saida.PDF to if (n > 1) "PDF com $n páginas" else "PDF", Saida.JPEG to if (n > 1) "JPEG, uma imagem por página" else "JPEG"), saida) { saida = it }
        if (saida == Saida.PDF) {
            RotuloSecao("Opções do PDF")
            Cartao {
                Column(Modifier.padding(vertical = 6.dp)) {
                    LinhaChave("Texto pesquisável", "Permite pesquisar e copiar o texto. Demora um pouco mais.", pesquisavel) { pesquisavel = it }
                    Divisoria(12.dp)
                    LinhaChave("Folha A4", "Todas as páginas no tamanho A4. Desligado, cada página fica no formato da folha.", a4) { a4 = it }
                }
            }
        } else Text("As imagens vão para a galeria, na pasta Documentos, em resolução cheia.", Modifier.padding(horizontal = 24.dp, vertical = 14.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun salvarNaGaleria(ctx: Context, f: File): Boolean {
    val r = ctx.contentResolver
    val v = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, f.name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Documentos"); put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val u = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
    return runCatching {
        gravarEm(ctx, f, u)
        r.update(u, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }.onFailure { r.delete(u, null, null) }.isSuccess
}
