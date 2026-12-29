// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.widget

import android.content.Context
import com.docs.yrrc.R

/** Cores do widget: as do telefone, que mudam com o modo escuro, ou presas em um dos modos. */
enum class CorWidget(
    val rotulo: String, val fundos: List<Int>, val texto: Int, val apoio: Int, val item: Int,
    /** Círculo e ícone dos botões comuns e do principal. */
    val botao: Int, val icone: Int, val destaque: Int, val sobre: Int,
) {
    Telefone("Igual ao telefone", listOf(R.color.widget_fundo0, R.color.widget_fundo1, R.color.widget_fundo2), R.color.widget_texto, R.color.widget_apoio,
        R.color.widget_item, R.color.widget_botao, R.color.widget_icone, R.color.widget_destaque, R.color.widget_sobre),
    Claro("Claro", listOf(R.color.widget_fundo0_claro, R.color.widget_fundo1_claro, R.color.widget_fundo2_claro), R.color.widget_texto_claro, R.color.widget_apoio_claro,
        R.color.widget_item_claro, R.color.widget_botao_claro, R.color.widget_icone_claro, R.color.widget_destaque_claro, R.color.widget_sobre_claro),
    Escuro("Escuro", listOf(R.color.widget_fundo0_escuro, R.color.widget_fundo1_escuro, R.color.widget_fundo2_escuro), R.color.widget_texto_escuro, R.color.widget_apoio_escuro,
        R.color.widget_item_escuro, R.color.widget_botao_escuro, R.color.widget_icone_escuro, R.color.widget_destaque_escuro, R.color.widget_sobre_escuro),
}

/** Escolhas de um widget, feitas ao segurar nele e tocar em configurar. */
data class Aparencia(
    val cor: CorWidget = CorWidget.Telefone,
    val nivel: Int = 1,
    /** Fixados: miniaturas lado a lado em vez da lista. */
    val miniaturas: Boolean = false,
    /** Fixados: endereço do arquivo do tamanho 2x2. Sem escolha, é o primeiro da lista. */
    val unico: String? = null,
    val atalhos: List<Atalho> = Atalho.PADRAO,
) {
    /** Cor do fundo já com a opacidade do nível, que não é a mesma no claro e no escuro. */
    val fundo get() = cor.fundos[nivel.coerceIn(cor.fundos.indices)]

    companion object {
        val NIVEIS = listOf("Baixa", "Média", "Total")
        private val CHAVES = listOf("cor", "nivel", "miniaturas", "unico", "atalhos")
        private fun p(ctx: Context) = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE)

        fun de(ctx: Context, id: Int): Aparencia = p(ctx).run {
            Aparencia(
                CorWidget.entries.firstOrNull { it.name == getString("cor$id", null) } ?: CorWidget.Telefone,
                getInt("nivel$id", 1), getBoolean("miniaturas$id", false), getString("unico$id", null),
                getString("atalhos$id", null)?.split(',')?.mapNotNull { n -> Atalho.entries.firstOrNull { it.name == n } }?.ifEmpty { null } ?: Atalho.PADRAO,
            )
        }

        fun guardar(ctx: Context, id: Int, a: Aparencia) = p(ctx).edit().putString("cor$id", a.cor.name).putInt("nivel$id", a.nivel)
            .putBoolean("miniaturas$id", a.miniaturas).putString("unico$id", a.unico).putString("atalhos$id", a.atalhos.joinToString(",") { it.name }).apply()

        fun esquecer(ctx: Context, id: Int) = p(ctx).edit().apply { CHAVES.forEach { remove(it + id) } }.apply()
    }
}
