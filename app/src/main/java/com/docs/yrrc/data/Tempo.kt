// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val PT = Locale.forLanguageTag("pt-BR")

/** Data curta em português: "Agora", "Há 5 min", "Hoje, 14:30", "Ontem, 09:10", "12 de mar." ou "12/03/2024". */
fun quandoFoi(t: Long, agora: Long = System.currentTimeMillis()): String {
    if (t <= 0) return ""
    val passou = agora - t
    if (passou in 0 until 60_000) return "Agora"
    if (passou in 0 until 3_600_000) return "Há ${passou / 60_000} min"
    val a = Calendar.getInstance().apply { timeInMillis = agora }
    val d = Calendar.getInstance().apply { timeInMillis = t }
    fun mesmoDia(x: Calendar, y: Calendar) = x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
    val hora = SimpleDateFormat("HH:mm", PT).format(t)
    if (mesmoDia(a, d)) return "Hoje, $hora"
    val ontem = (a.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (mesmoDia(ontem, d)) return "Ontem, $hora"
    return SimpleDateFormat(if (a.get(Calendar.YEAR) == d.get(Calendar.YEAR)) "d 'de' MMM" else "dd/MM/yyyy", PT).format(t)
}
