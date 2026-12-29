# Avisos de terceiros

O código deste repositório é Copyright (C) 2026 Yago Roberto Reis Costa, sob a GNU GPL versão 3 ou posterior
(GPL-3.0-or-later; ver `LICENSE`). O app usa os componentes abaixo, cada um sob a sua própria licença.

## MuPDF (GNU Affero General Public License 3.0)

- MuPDF e a biblioteca Android `com.artifex.mupdf:fitz` — Copyright (C) Artifex Software, Inc.
  https://mupdf.com — código-fonte: https://github.com/ArtifexSoftware/mupdf
- Versão usada: a de `mupdf` em `gradle/libs.versions.toml`, baixada de https://maven.ghostscript.com.
- A seção 13 da GPL-3.0 e a da AGPL-3.0 permitem combinar os dois num só programa. O código deste repositório continua
  sob a GPL-3.0-or-later e o MuPDF sob a AGPL-3.0; a exigência da seção 13 da AGPL-3.0, sobre uso pela rede, vale para
  a combinação. Por isso o APK só pode ser distribuído nos termos da versão 3 dessas licenças.
- Quem distribui o APK precisa oferecer o código-fonte correspondente completo: este repositório, com os scripts de
  compilação, mais o do MuPDF, o da LibreDWG e o do LibreOffice, nas versões usadas.
- Texto da licença: `app/src/main/assets/licencas/agpl-3.0.txt`
- O MuPDF inclui bibliotecas de terceiros (FreeType, HarfBuzz, libjpeg, OpenJPEG, jbig2dec, zlib, LCMS2, Gumbo,
  MuJS e outras), cada uma com sua licença, listadas no repositório do MuPDF.

## LibreDWG (GNU GPL 3.0 ou posterior)

- LibreDWG 0.13.3, leitura dos desenhos DWG — Copyright (C) Free Software Foundation, Inc. e colaboradores.
  https://www.gnu.org/software/libredwg/ — código-fonte: https://ftp.gnu.org/gnu/libredwg/, compilado por
  `scripts/libredwg.sh` junto com a ponte `app/src/main/cpp/dwg_jni.c`.

## Bibliotecas do app (Apache License 2.0)

- Kotlin standard library e kotlinx.coroutines — JetBrains s.r.o. e colaboradores
- AndroidX: Core, Activity, Lifecycle, DataStore, CameraX, Window — The Android Open Source Project
- Jetpack Compose (UI, Foundation, Material 3) — The Android Open Source Project
- Haze (vidro fosco das barras) — Chris Banes e colaboradores, https://github.com/chrisbanes/haze

Texto da Apache License 2.0: `app/src/main/assets/licencas/apache-2.0.txt` e https://www.apache.org/licenses/LICENSE-2.0

## Reconhecimento de texto (OCR)

- ONNX Runtime (`com.microsoft.onnxruntime:onnxruntime-android`) — Copyright (c) Microsoft Corporation. MIT License.
  https://github.com/microsoft/onnxruntime
- Modelos PP-OCRv6 — PaddlePaddle Authors, https://github.com/PaddlePaddle/PaddleOCR. Apache License 2.0. No formato
  ONNX do projeto RapidOCR (https://github.com/RapidAI/RapidOCR, Apache-2.0), baixados por `scripts/ocr.sh`.

## Desfoque dos widgets (MIT)

- Nomes e valores dos atributos da One UI Home em `app/src/main/res/values/attrs.xml`, vindos do Blur Widget Demo —
  Copyright (c) 2026 Josh Skinner (thatjoshguy), https://github.com/thatjoshguy67/blur-widget-demo
  Texto da licença: `app/src/main/assets/licencas/mit-blur-widget-demo.txt`

## Ícones

- Os ícones da interface, dos widgets e do app são desenho próprio, sob a licença deste projeto. Saem de
  `scripts/icones.py` (interface e widgets) e de `app/src/main/res/drawable-nodpi/ic_launcher_foreground.webp` (app).

## Ferramentas de build (não vão dentro do app)

- Gradle Wrapper (`gradle/wrapper/gradle-wrapper.jar`) — Gradle Inc. Apache License 2.0.
- Android Gradle Plugin e plugins do Kotlin — Google e JetBrains. Apache License 2.0.

## LibreOffice (motor de leitura e conversão do Office)

- Projeto: The Document Foundation e colaboradores, https://www.libreoffice.org
- Licença: Mozilla Public License 2.0 (MPL-2.0). Partes de terceiros dentro do LibreOffice têm
  as próprias licenças, listadas no arquivo de licenças do LibreOffice.
- O que entra no app: as bibliotecas nativas e os arquivos de dados do LibreOffice Viewer 26.2.7.3,
  compilado a partir do código-fonte pelo F-Droid (pacote org.documentfoundation.libreoffice),
  copiados no CI por `scripts/libreoffice.sh`, e os arquivos Java de `org.libreoffice.kit`
  (MPL-2.0), com uma alteração marcada em `LibreOfficeKit.java`.
- Código-fonte: https://git.libreoffice.org/core/+/refs/tags/libreoffice-26.2.7.3
  e a receita de compilação do F-Droid: https://gitlab.com/fdroid/fdroiddata/-/blob/master/metadata/org.documentfoundation.libreoffice.yml
- A MPL-2.0 permite usar o LibreOffice junto com software sob a GPL; os arquivos do LibreOffice
  continuam sob a MPL-2.0.
- Texto da licença: `app/src/main/assets/licencas/mpl-2.0.txt`

### Fontes que vêm com o LibreOffice

- Carlito, Gentium Basic, Gentium Book Basic, Liberation Sans, Liberation Serif e Liberation Mono: SIL Open Font
  License 1.1. Avisos de direitos autorais e texto em `app/src/main/assets/licencas/ofl-1.1.txt`
- Caladea — Copyright (c) 2012 Huerta Tipografia. Apache License 2.0.
- Liberation Sans Narrow — Copyright 2010 Oracle and/or its affiliates. GNU GPL 2 com a exceção para fontes, nos termos
  da Liberation Fonts License: https://fedoraproject.org/wiki/Licensing/LiberationFontLicense
- OpenSymbol — Sun Microsystems e colaboradores do LibreOffice, distribuída com o LibreOffice.
