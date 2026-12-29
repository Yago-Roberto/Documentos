#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Baixa os modelos de reconhecimento de texto PP-OCRv6 (Apache-2.0), que vêm no pacote rapidocr do PyPI,
# e coloca em app/src/ocr/assets/ocr.
set -euo pipefail
VERSAO="3.10.1"
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
DESTINO="$RAIZ/app/src/ocr/assets/ocr"
DET="PP-OCRv6_det_small.onnx"; DET_SHA="090f04abcd9d9a7498bc4ebf677e4cb9bdce1fe4197ddb7e529f1ef44e1ff94f"
REC="PP-OCRv6_rec_small.onnx"; REC_SHA="6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884"
confere() { [ -s "$1" ] && echo "$2  $1" | sha256sum -c --status; }
if confere "$DESTINO/deteccao.onnx" "$DET_SHA" && confere "$DESTINO/leitura.onnx" "$REC_SHA"; then echo "Modelos do OCR já estão aqui"; exit 0; fi
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
python3 -m pip download -q --no-deps --only-binary=:all: -d "$TMP" "rapidocr==$VERSAO"
unzip -qj "$TMP"/rapidocr-*.whl "rapidocr/models/$DET" "rapidocr/models/$REC" -d "$TMP"
mkdir -p "$DESTINO"
confere "$TMP/$DET" "$DET_SHA" || { echo "::error title=OCR::SHA-256 diferente do esperado: $DET"; exit 1; }
confere "$TMP/$REC" "$REC_SHA" || { echo "::error title=OCR::SHA-256 diferente do esperado: $REC"; exit 1; }
mv "$TMP/$DET" "$DESTINO/deteccao.onnx"; mv "$TMP/$REC" "$DESTINO/leitura.onnx"
ls -lh "$DESTINO"
