# 릴리스 코드 축소(R8) 규칙. 두 라이브러리는 자체 규칙을 싣지 않았다.
# MuPDF와 Tesseract4Android는 네이티브 코드(JNI)가 Java 클래스·필드·메서드를 이름으로 찾으므로 통째로 남긴다.
-keep class com.artifex.mupdf.fitz.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
