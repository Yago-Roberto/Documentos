// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.createBitmap
import com.docs.yrrc.MainActivity
import com.docs.yrrc.R
import com.docs.yrrc.data.Arquivos
import com.docs.yrrc.data.Recente
import com.docs.yrrc.data.Recentes
import com.docs.yrrc.data.Tipo
import com.docs.yrrc.ui.ACAO_ATALHO
import com.docs.yrrc.ui.ACAO_ESCANEAR
import com.docs.yrrc.ui.ACAO_FIXADO
import com.docs.yrrc.ui.ACAO_GALERIA
import com.docs.yrrc.ui.EXTRA_ALVO
import com.docs.yrrc.ui.common.Miniaturas
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** O que os três widgets têm em comum. */
sealed class WidgetBase : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        // Segura o aviso do sistema até terminar, para o processo não ser encerrado no meio
        val fim = goAsync()
        MainScope().launch { try { Widgets.desenhar(ctx, this@WidgetBase.javaClass) } finally { fim?.finish() } }
    }

    override fun onDeleted(ctx: Context, ids: IntArray) = ids.forEach { Aparencia.esquecer(ctx, it) }
}

class WidgetFixados : WidgetBase()
class WidgetScanner : WidgetBase()
class WidgetAtalhos : WidgetBase()

object Widgets {
    private val escopo = MainScope()
    private var pedido: Job? = null

    private fun ids(ctx: Context, c: Class<*>): IntArray = AppWidgetManager.getInstance(ctx)?.getAppWidgetIds(ComponentName(ctx, c)) ?: IntArray(0)

    /** Os arquivos fixados ou as miniaturas mudaram. Mudanças seguidas viram um desenho só. */
    fun fixadosMudaram(ctx: Context) {
        val app = ctx.applicationContext
        escopo.launch { pedido?.cancel(); pedido = escopo.launch { delay(200); desenhar(app, WidgetFixados::class.java) } }
    }

    suspend fun desenhar(ctx: Context, c: Class<*>) {
        val ids = ids(ctx, c)
        if (ids.isEmpty()) return
        val fixados = if (c == WidgetFixados::class.java) fixados(ctx) else emptyList()
        for (id in ids) try {
            AppWidgetManager.getInstance(ctx).updateAppWidget(id, vista(ctx, c, Aparencia.de(ctx, id), fixados))
        } catch (x: CancellationException) { throw x } catch (_: RuntimeException) {
            // O widget pode ter saído da tela entre a lista e o desenho
        }
    }

    /** Arquivo fixado com a miniatura da primeira página, se ele já foi aberto. */
    class Fixado(val r: Recente, val miniatura: Bitmap?)

    suspend fun fixados(ctx: Context): List<Fixado> = Recentes(ctx).fixadosAgora().let { l ->
        withContext(Dispatchers.IO) { l.map { Fixado(it, runCatching { folha(ctx, Uri.parse(it.uri)) }.getOrNull()) } }
    }

    /** Alto da primeira página na proporção da folha do widget, com os cantos já redondos. */
    private fun folha(ctx: Context, uri: Uri): Bitmap? {
        val f = Miniaturas.arquivo(ctx, uri)
        val b = (if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null) ?: return null
        val w = 168f; val h = 210f
        val k = maxOf(w / b.width, h / b.height)
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        return createBitmap(w.toInt(), h.toInt()).also { s ->
            val c = Canvas(s)
            // Página transparente sobre branco
            tinta.color = Color.WHITE
            c.drawRoundRect(0f, 0f, w, h, 22f, 22f, tinta)
            tinta.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate((w - b.width * k) / 2, 0f) })
            }
            c.drawRoundRect(0f, 0f, w, h, 22f, 22f, tinta)
        }
    }

    /**
     * Um desenho para cada tamanho mínimo: a tela inicial usa, dos que cabem, o mais próximo do espaço do widget. Na grade
     * 4x5 da One UI, 1, 2, 3 e 4 colunas dão 55, 138, 221 e 304 dp; as linhas, 63, 156, 249 e 341.
     */
    fun vista(ctx: Context, c: Class<*>, a: Aparencia, fixados: List<Fixado> = emptyList()): RemoteViews = RemoteViews(when (c) {
        WidgetFixados::class.java -> {
            // Um desenho novo por tamanho: o Android anota o tamanho dentro dele, então o mesmo não serve para dois
            fun varios(grade: Boolean = a.miniaturas) = colecao(ctx, a, fixados, grade)
            mapOf(
                SizeF(100f, 100f) to if (fixados.isEmpty()) varios() else um(ctx, a, fixados),
                SizeF(200f, 100f) to varios(),
                // Estreito e alto: a lista cortaria os nomes
                SizeF(100f, 215f) to varios(grade = true),
                SizeF(200f, 215f) to varios(),
            )
        }
        WidgetScanner::class.java -> mapOf(
            SizeF(40f, 40f) to scanner(ctx, R.layout.widget_scanner_1, a),
            SizeF(118f, 40f) to scanner(ctx, R.layout.widget_scanner_2, a),
            SizeF(118f, 100f) to scanner(ctx, R.layout.widget_scanner_4, a),
        )
        else -> mapOf(
            SizeF(40f, 40f) to atalhos(ctx, a, 1, 1, false),
            SizeF(100f, 40f) to atalhos(ctx, a, 2, 1, false),
            SizeF(200f, 40f) to atalhos(ctx, a, 4, 1, false),
            SizeF(270f, 40f) to atalhos(ctx, a, 5, 1, false),
            SizeF(100f, 110f) to atalhos(ctx, a, 2, 2, false, 52),
            SizeF(200f, 145f) to atalhos(ctx, a, 3, 2, true),
            SizeF(270f, 145f) to atalhos(ctx, a, 4, 2, true),
        )
    })

    // A tela inicial resolve as cores, então "Igual ao telefone" acompanha o modo escuro sem o app rodar
    private fun base(ctx: Context, layout: Int, a: Aparencia) = RemoteViews(ctx.packageName, layout).apply {
        setColorStateList(android.R.id.background, "setBackgroundTintList", a.fundo)
    }

    private fun RemoteViews.botao(circulo: Int, icone: Int, a: Aparencia, principal: Boolean) {
        setColor(circulo, "setColorFilter", if (principal) a.cor.destaque else a.cor.botao)
        setColor(icone, "setColorFilter", if (principal) a.cor.sobre else a.cor.icone)
    }

    private fun scanner(ctx: Context, layout: Int, a: Aparencia) = base(ctx, layout, a).apply {
        val abrir = abrirApp(ctx, Intent(ACAO_ESCANEAR))
        botao(R.id.escanear_circulo, R.id.escanear_icone, a, true)
        setOnClickPendingIntent(android.R.id.background, abrir)
        setOnClickPendingIntent(R.id.escanear, abrir)
        if (layout != R.layout.widget_scanner_1) setColor(R.id.titulo, "setTextColor", a.cor.texto)
        if (layout == R.layout.widget_scanner_4) {
            setColor(R.id.apoio, "setTextColor", a.cor.apoio)
            botao(R.id.galeria_circulo, R.id.galeria_icone, a, false)
            setOnClickPendingIntent(R.id.galeria, abrirApp(ctx, Intent(ACAO_GALERIA)))
        }
    }

    private fun atalhos(ctx: Context, a: Aparencia, colunas: Int, linhas: Int, nomes: Boolean, lado: Int = 46) = base(ctx, R.layout.widget_atalhos, a).apply {
        removeAllViews(R.id.linha1); removeAllViews(R.id.linha2)
        val partes = a.atalhos.take(colunas * linhas).chunked(colunas)
        partes.forEachIndexed { l, parte ->
            // A segunda linha incompleta continua alinhada com a de cima
            for (k in 0 until if (l == 0) parte.size else colunas) {
                val v = RemoteViews(ctx.packageName, R.layout.widget_atalho)
                val t = parte.getOrNull(k)
                if (t == null) v.setViewVisibility(R.id.atalho, View.INVISIBLE) else {
                    v.botao(R.id.botao_circulo, R.id.botao_icone, a, l == 0 && k == 0)
                    v.setImageViewResource(R.id.botao_icone, t.desenho)
                    v.setContentDescription(R.id.botao, t.titulo)
                    v.setOnClickPendingIntent(R.id.botao, abrirApp(ctx, Intent(ACAO_ATALHO).setData(Uri.fromParts("atalho", t.name, null))))
                    v.setTextViewText(R.id.nome, t.rotulo)
                    v.setColor(R.id.nome, "setTextColor", a.cor.texto)
                }
                if (!nomes) v.setViewVisibility(R.id.nome, View.GONE)
                if (lado != 46) { v.setViewLayoutWidth(R.id.botao, lado.toFloat(), TypedValue.COMPLEX_UNIT_DIP); v.setViewLayoutHeight(R.id.botao, lado.toFloat(), TypedValue.COMPLEX_UNIT_DIP) }
                addView(if (l == 0) R.id.linha1 else R.id.linha2, v)
            }
        }
        setViewVisibility(R.id.linha2, if (partes.size > 1) View.VISIBLE else View.GONE)
        setOnClickPendingIntent(android.R.id.background, abrirApp(ctx, Intent(Intent.ACTION_MAIN)))
    }

    private fun RemoteViews.arquivo(f: Fixado, a: Aparencia, semExtensao: Boolean) {
        val ext = Tipo.extensao(f.r.nome).uppercase().take(4).ifEmpty { Tipo.de(f.r.nome).etiqueta }
        setTextViewText(R.id.nome, if (semExtensao) Arquivos.semExtensao(f.r.nome) else f.r.nome)
        setColor(R.id.nome, "setTextColor", a.cor.texto)
        setTextViewText(R.id.tipo, ext)
        setColor(R.id.tipo, "setTextColor", a.cor.icone)
        setColorStateList(R.id.tipo, "setBackgroundTintList", a.cor.botao)
        setImageViewBitmap(R.id.miniatura, f.miniatura)
        setViewVisibility(R.id.tipo, if (f.miniatura == null) View.VISIBLE else View.INVISIBLE)
    }

    private fun apoio(f: Fixado): String {
        val tam = Arquivos.tamanhoLegivel(f.r.tamanho)
        val ext = Tipo.extensao(f.r.nome).uppercase()
        return listOf(ext, tam).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun um(ctx: Context, a: Aparencia, l: List<Fixado>) = base(ctx, R.layout.widget_fixados_um, a).apply {
        val f = l.firstOrNull { it.r.uri == a.unico } ?: l.first()
        arquivo(f, a, true)
        setTextViewText(R.id.apoio, apoio(f)); setColor(R.id.apoio, "setTextColor", a.cor.apoio)
        setOnClickPendingIntent(android.R.id.background, abrirApp(ctx, Intent(ACAO_FIXADO).setData(Uri.fromParts("fixado", Arquivos.chave(Uri.parse(f.r.uri)), null)).putExtra(EXTRA_ALVO, f.r.uri)))
    }

    private fun colecao(ctx: Context, a: Aparencia, l: List<Fixado>, grade: Boolean) = base(ctx, if (grade) R.layout.widget_fixados_grade else R.layout.widget_fixados_lista, a).apply {
        setColor(R.id.titulo, "setTextColor", a.cor.texto)
        setColor(R.id.vazio, "setTextColor", a.cor.apoio)
        botao(R.id.fixar_circulo, R.id.fixar_icone, a, false)
        setOnClickPendingIntent(R.id.fixar, PendingIntent.getActivity(ctx, 0, Intent(ctx, EscolherFixados::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
        setOnClickPendingIntent(android.R.id.background, abrirApp(ctx, Intent(Intent.ACTION_MAIN)))
        setEmptyView(R.id.arquivos, R.id.vazio)
        // Cada item completa este aviso com o seu endereço, por isso ele precisa aceitar mudanças
        setPendingIntentTemplate(R.id.arquivos, PendingIntent.getActivity(ctx, 0, Intent(ACAO_FIXADO).setClass(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val itens = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
        l.forEach { f ->
            itens.addItem(f.r.uri.hashCode().toLong(), RemoteViews(ctx.packageName, if (grade) R.layout.widget_fixado_folha else R.layout.widget_fixado_linha).apply {
                arquivo(f, a, grade)
                if (!grade) {
                    setTextViewText(R.id.apoio, apoio(f)); setColor(R.id.apoio, "setTextColor", a.cor.apoio)
                    setColorStateList(R.id.arquivo, "setBackgroundTintList", a.cor.item)
                }
                setOnClickFillInIntent(R.id.arquivo, Intent().putExtra(EXTRA_ALVO, f.r.uri))
            })
        }
        setRemoteAdapter(R.id.arquivos, itens.build())
    }

    private fun abrirApp(ctx: Context, i: Intent): PendingIntent = PendingIntent.getActivity(ctx, 0,
        i.setClass(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
