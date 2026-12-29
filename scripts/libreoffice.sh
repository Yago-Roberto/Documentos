#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copia o motor do LibreOffice (MPL-2.0) para dentro do app: as bibliotecas nativas e os
# arquivos de dados do LibreOffice Viewer compilado pelo F-Droid a partir do código-fonte.
# Código-fonte: https://git.libreoffice.org/core/+/refs/tags/libreoffice-26.2.7.3
set -euo pipefail
VERSAO="26.2.7.3"
BASE="https://f-droid.org/repo/org.documentfoundation.libreoffice"
declare -A CODIGO=( [arm64-v8a]=135 [x86_64]=133 )
# SHA-256 dos APKs do F-Droid; vazio na primeira execução, que só mostra os valores
declare -A HASH=( [arm64-v8a]="${LO_SHA_ARM64:-e921bfb14170824572eb1e33643538803681226427948c245084f5e6356c3775}" [x86_64]="${LO_SHA_X86_64:-4c1162398ce8d96ff9dad91165945892f7f57428f3a59a08085d9dd39c125469}" )
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="${LO_CACHE:-$RAIZ/.libreoffice-cache}"
DESTINO="$RAIZ/app/src/libreoffice"
mkdir -p "$CACHE"
rm -rf "$DESTINO"; mkdir -p "$DESTINO/jniLibs" "$DESTINO/assets"

for abi in arm64-v8a x86_64; do
  apk="$CACHE/lo-$VERSAO-$abi.apk"
  if [ ! -s "$apk" ]; then
    curl -fsSL --retry 4 --retry-delay 10 -o "$apk.part" "${BASE}_${CODIGO[$abi]}.apk"
    mv "$apk.part" "$apk"
  fi
  soma=$(sha256sum "$apk" | cut -d' ' -f1)
  echo "LibreOffice $VERSAO $abi: $soma ($(du -h "$apk" | cut -f1))"
  if [ -n "${HASH[$abi]}" ] && [ "${HASH[$abi]}" != "$soma" ]; then
    echo "::error title=LibreOffice::SHA-256 diferente do esperado para $abi"; exit 1
  fi
  tmp="$(mktemp -d)"
  unzip -q "$apk" "lib/$abi/*" -d "$tmp"
  cp -r "$tmp/lib/$abi" "$DESTINO/jniLibs/"
  if [ "$abi" = "arm64-v8a" ]; then
    unzip -q "$apk" "assets/*" -d "$tmp"
    cp -r "$tmp/assets/." "$DESTINO/assets/"
    # Perfil de otimização do app do LibreOffice, que não serve para este app
    rm -rf "$DESTINO/assets/dexopt"
    if [ "${LO_LISTAR:-0}" = "1" ]; then
      echo "== bibliotecas"; ls -la "$tmp/lib/$abi"
      echo "== assets (pastas)"; (cd "$tmp/assets" && find . -maxdepth 3 -type d | sort | head -80)
      echo "== assets (tamanho)"; du -sh "$tmp/assets"
      echo "== classes Java citadas pelo código nativo"
      { strings "$tmp/lib/$abi/liblo-native-code.so" | grep -E '^org/libreoffice/[A-Za-z/$]+$' | sort -u | head -40; } || true
    fi
  fi
  rm -rf "$tmp"
done
echo "Motor do LibreOffice pronto em app/src/libreoffice ($(du -sh "$DESTINO" | cut -f1))"
