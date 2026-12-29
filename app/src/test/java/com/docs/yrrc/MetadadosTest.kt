// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import com.docs.yrrc.data.Metadados
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetadadosTest {
    private val fuso = ZoneOffset.ofHours(-3)
    private fun t(s: String) = Instant.parse(s).toEpochMilli()

    @Test fun datas() {
        assertEquals(t("2024-05-12T13:15:00Z"), Metadados.dataPdf("D:20240512101500-03'00'"))
        assertEquals(t("2024-05-12T10:15:00Z"), Metadados.dataPdf("D:20240512101500Z"))
        assertEquals(t("2024-05-12T13:15:00Z"), Metadados.dataPdf("D:20240512101500", fuso))
        assertEquals(t("2024-01-01T03:00:00Z"), Metadados.dataPdf("D:2024", fuso))
        assertEquals(t("2024-05-12T13:15:09Z"), Metadados.dataExif("2024:05:12 10:15:09", fuso))
        assertEquals(t("2024-05-12T10:15:00Z"), Metadados.dataIso("2024-05-12T10:15:00Z"))
        assertEquals(t("2024-05-12T13:15:00Z"), Metadados.dataIso("2024-05-12T10:15:00", fuso))
        // Câmera sem relógio e datas que não existem
        assertNull(Metadados.dataExif("0000:00:00 00:00:00", fuso)); assertNull(Metadados.dataPdf("D:20241399")); assertNull(Metadados.dataPdf("ontem"))
    }

    @Test fun propriedadesDoOffice() {
        val w = Metadados.doXml("<cp:coreProperties><dc:title>Laudo &amp; fotos</dc:title><dc:creator>Jos&#233;</dc:creator><dcterms:created xsi:type=\"dcterms:W3CDTF\">2024-05-12T10:15:00Z</dcterms:created></cp:coreProperties>")
        assertEquals("Laudo & fotos", w.titulo); assertEquals("José", w.autor); assertEquals(t("2024-05-12T10:15:00Z"), w.data)
        val o = Metadados.doXml("<office:meta><meta:initial-creator>Ana</meta:initial-creator><dc:creator>Bia</dc:creator><dc:title/></office:meta>")
        assertEquals("Ana", o.autor); assertNull(o.titulo); assertNull(o.data)
    }
}
