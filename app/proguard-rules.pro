# MuPDF: as classes Java são usadas pelo código nativo (JNI) por nome
-keep class com.artifex.mupdf.fitz.** { *; }

# ONNX Runtime: classes criadas pelo código nativo
-keep class ai.onnxruntime.** { *; }

# LibreOfficeKit: classes chamadas pelo código nativo
-keep class org.libreoffice.** { *; }
