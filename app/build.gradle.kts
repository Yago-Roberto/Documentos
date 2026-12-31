// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.docs.yrrc"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.docs.yrrc"
        minSdk = 35
        targetSdk = 37
        versionCode = 19
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Um APK por arquitetura: arm64 para o celular e x86_64 para o emulador. O motor do
    // LibreOffice é grande, então separar deixa cada APK com só o que o aparelho usa.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    // Motor do LibreOffice (MPL-2.0), copiado no CI por scripts/libreoffice.sh
    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("src/libreoffice/jniLibs", "src/libredwg/jniLibs")
            assets.srcDirs("src/libreoffice/assets", "src/ocr/assets")
        }
        // Desenhos de exemplo da LibreDWG, só para os testes
        getByName("androidTest") {
            assets.srcDirs("src/libredwg/testes")
        }
    }

    // Assinatura da versão publicada. A chave e as senhas vêm do ambiente e nunca ficam no repositório.
    // Sem elas, o APK de release sai sem assinatura.
    val chave = System.getenv("ASSINATURA_ARQUIVO")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (chave != null) {
            create("release") {
                storeFile = chave
                storePassword = System.getenv("ASSINATURA_SENHA")
                keyAlias = System.getenv("ASSINATURA_ALIAS")
                // o CI passa a variável vazia quando o secret não existe; aí vale a senha do arquivo
                keyPassword = System.getenv("ASSINATURA_SENHA_CHAVE")?.takeIf { it.isNotEmpty() } ?: System.getenv("ASSINATURA_SENHA")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // É este o APK instalado no celular: em modo de depuração o Android roda o código bem mais devagar.
            // Para depurar no Android Studio, troque para true.
            isDebuggable = false
        }
        release {
            if (chave != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // O LibreOffice lê os próprios arquivos de dentro do APK e só aceita arquivos sem compressão
    androidResources {
        noCompress += ""
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
            pickFirsts += "**/libc++_shared.so"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.window)
    implementation(libs.mupdf.fitz)
    implementation(libs.onnxruntime.android)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.compose)
    implementation(libs.haze)
    implementation(libs.haze.blur)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
