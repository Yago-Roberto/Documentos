// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.docs.yrrc.JanelaActivity

/** Abre a folha de compartilhar do Android com um ou mais arquivos. */
fun compartilharUris(ctx: Context, uris: List<Uri>, mime: String = "*/*") {
    if (uris.isEmpty()) return
    val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    i.type = mime
    i.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Abre o arquivo em outro app, pela escolha do Android. */
fun abrirComOutro(ctx: Context, uri: Uri, mime: String?) {
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Manda um trecho de texto para outro app. */
fun enviarTexto(ctx: Context, texto: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto)
    runCatching { ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Abre o documento em outra janela. Numa tela larga ou dividida, ela fica ao lado desta. */
fun abrirEmJanela(ctx: Context, uri: Uri) {
    val i = Intent(ctx, JanelaActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
    runCatching { ctx.startActivity(i) }
}

/** Etiqueta que acompanha o dedo enquanto o texto é levado para outro app. */
private class Etiqueta(v: View, texto: String) : View.DragShadowBuilder(v) {
    private val d = v.resources.displayMetrics.density
    private val letra = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15 * d; color = Color.WHITE }
    private val fundo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6202226.toInt() }
    private val t = TextUtils.ellipsize(texto.replace('\n', ' '), letra, 220 * d, TextUtils.TruncateAt.END).toString()
    private val w = letra.measureText(t) + 28 * d
    private val h = 40 * d

    override fun onProvideShadowMetrics(tamanho: Point, toque: Point) { tamanho.set(w.toInt(), h.toInt()); toque.set((w / 2).toInt(), (h * 1.4f).toInt()) }

    override fun onDrawShadow(c: Canvas) {
        c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, fundo)
        c.drawText(t, 14 * d, h / 2 - (letra.ascent() + letra.descent()) / 2, letra)
    }
}

/** Começa a arrastar um trecho de texto, que pode ser solto em outro app na tela dividida. */
fun levarTexto(v: View, texto: String) {
    v.startDragAndDrop(ClipData.newPlainText("texto", texto), Etiqueta(v, texto), DO_APP, View.DRAG_FLAG_GLOBAL)
}

/** Marca o que saiu do próprio app, para ele não se oferecer a abrir o que acabou de soltar. */
private const val DO_APP = "documentos"
