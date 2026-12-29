// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
//
// Ponte JNI para a LibreDWG (GPL-3.0-or-later): lê um DWG e grava um DXF.
// Compilada no CI por scripts/libredwg.sh junto com a biblioteca estática da LibreDWG.
#include <jni.h>
#include <stdio.h>
#include <string.h>
#include "dwg.h"
#include "bits.h"
#include "out_dxf.h"

JNIEXPORT jint JNICALL
Java_com_docs_yrrc_doc_Dwg_paraDxfNativo(JNIEnv *env, jclass cls, jstring jentrada, jstring jsaida)
{
  (void)cls;
  const char *entrada = (*env)->GetStringUTFChars(env, jentrada, NULL);
  const char *saida = (*env)->GetStringUTFChars(env, jsaida, NULL);
  Dwg_Data dwg;
  Bit_Chain dat;
  memset(&dwg, 0, sizeof(dwg));
  memset(&dat, 0, sizeof(dat));
  dwg.opts = 0;
  int erro = dwg_read_file(entrada, &dwg);
  if (erro < DWG_ERR_CRITICAL)
    {
      dat.version = dwg.header.version;
      dat.from_version = dwg.header.from_version;
      dat.fh = fopen(saida, "wb");
      if (!dat.fh)
        erro = DWG_ERR_IOERROR;
      else
        {
          erro = dwg_write_dxf(&dat, &dwg);
          fclose(dat.fh);
        }
    }
  dwg_free(&dwg);
  (*env)->ReleaseStringUTFChars(env, jentrada, entrada);
  (*env)->ReleaseStringUTFChars(env, jsaida, saida);
  return erro;
}
