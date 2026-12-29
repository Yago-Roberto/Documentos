// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

/** As bibliotecas podem acrescentar permissões sem avisar. O app promete não usar a internet. */
class PermissoesTest {
    @Test fun soPedeACamera() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val l = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().filter { it.startsWith("android.permission.") }
        assertEquals(listOf("android.permission.CAMERA"), l)
    }

    @Test fun semTelemetria() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val l = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PROVIDERS).providers.orEmpty().map { it.name }
        assertEquals(emptyList<String>(), l.filter { "elemetr" in it })
    }
}
