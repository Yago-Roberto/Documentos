#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Compila a LibreDWG (GPL-3.0-or-later) para Android com o NDK e junta com a ponte JNI do app,
# gerando app/src/libredwg/jniLibs/<abi>/libdocdwg.so.
# Código-fonte: https://ftp.gnu.org/gnu/libredwg/
set -euo pipefail
VERSAO="0.13.3"
HASH_ESPERADO="${LIBREDWG_SHA:-83f1f6e78a744777a481ff4520e4cef3f8ac4b2c1c25671077ca12fe81e8816e}"
API=35
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="${LO_CACHE:-$RAIZ/.libreoffice-cache}"
DESTINO="$RAIZ/app/src/libredwg/jniLibs"
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-}}"
[ -d "$NDK" ] || { echo "::error title=LibreDWG::NDK não encontrado"; exit 1; }
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p "$CACHE"; rm -rf "$DESTINO"; mkdir -p "$DESTINO"

tar="$CACHE/libredwg-$VERSAO.tar.xz"
if [ ! -s "$tar" ]; then
  curl -fsSL --retry 4 --retry-delay 10 -o "$tar.part" "https://ftp.gnu.org/gnu/libredwg/libredwg-$VERSAO.tar.xz" \
    || curl -fsSL --retry 4 --retry-delay 10 -o "$tar.part" "https://ftpmirror.gnu.org/libredwg/libredwg-$VERSAO.tar.xz"
  mv "$tar.part" "$tar"
fi
soma=$(sha256sum "$tar" | cut -d' ' -f1)
echo "LibreDWG $VERSAO: $soma"
if [ -n "$HASH_ESPERADO" ] && [ "$HASH_ESPERADO" != "$soma" ]; then
  echo "::error title=LibreDWG::SHA-256 diferente do esperado"; exit 1
fi
SRC="$(mktemp -d)"
tar -xJf "$tar" -C "$SRC"
SRC="$SRC/libredwg-$VERSAO"

# Um desenho de exemplo da própria LibreDWG para os testes no emulador
mkdir -p "$RAIZ/app/src/libredwg/testes"
for ex in example_2000.dwg example_2007.dwg; do
  achado="$(find "$SRC" -name "$ex" | head -1)"
  [ -n "$achado" ] && cp "$achado" "$RAIZ/app/src/libredwg/testes/"
done
ls "$RAIZ/app/src/libredwg/testes" || true

declare -A TRIPLA=( [arm64-v8a]=aarch64-linux-android [x86_64]=x86_64-linux-android )
for abi in arm64-v8a x86_64; do
  t="${TRIPLA[$abi]}"
  CC="$TC/${t}${API}-clang"
  B="$(mktemp -d)"
  ( cd "$B" && "$SRC/configure" --host="$t" --disable-shared --enable-static --with-pic \
      --disable-bindings --disable-python --disable-werror --disable-json --enable-release \
      CC="$CC" AR="$TC/llvm-ar" RANLIB="$TC/llvm-ranlib" STRIP="$TC/llvm-strip" \
      CFLAGS="-O2 -fPIC" > configure.log 2>&1 ) || { tail -40 "$B/configure.log"; exit 1; }
  make -C "$B/src" -j"$(nproc)" > "$B/make.log" 2>&1 || { tail -60 "$B/make.log"; exit 1; }
  lib="$(find "$B/src" -name 'libredwg.a' | head -1)"
  mkdir -p "$DESTINO/$abi"
  "$CC" -shared -fPIC -O2 -I"$SRC/include" -I"$SRC/src" -I"$B/src" \
    "$RAIZ/app/src/main/cpp/dwg_jni.c" "$lib" -o "$DESTINO/$abi/libdocdwg.so" \
    -lm -llog -Wl,-z,max-page-size=16384 -Wl,--gc-sections
  "$TC/llvm-strip" --strip-unneeded "$DESTINO/$abi/libdocdwg.so"
  echo "LibreDWG $abi: $(du -h "$DESTINO/$abi/libdocdwg.so" | cut -f1)"
  rm -rf "$B"
done
