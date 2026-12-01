# 제3자 구성 요소와 라이선스

이 앱(AGPL-3.0, `LICENSE`)은 아래 오픈소스 구성 요소를 포함한다.

| 구성 요소 | 용도 | 라이선스 | 출처 |
|---|---|---|---|
| MuPDF 1.28.5 (`com.artifex.mupdf:fitz`) | PDF 렌더링·편집 엔진 | AGPL-3.0 | https://mupdf.com |
| Tesseract OCR | 글자 인식 엔진 | Apache-2.0 | https://github.com/tesseract-ocr/tesseract |
| Tesseract4Android 4.9.0 | Tesseract Android 바인딩 | Apache-2.0 | https://github.com/adaptech-cz/Tesseract4Android |
| Leptonica | 이미지 처리(Tesseract4Android에 포함) | BSD-2-Clause 계열(Leptonica 라이선스) | http://www.leptonica.org |
| libjpeg-turbo | JPEG 입출력(Tesseract4Android에 포함) | IJG·BSD-3-Clause·zlib | https://libjpeg-turbo.org |
| libpng | PNG 입출력(Tesseract4Android에 포함) | PNG Reference Library License v2 | http://www.libpng.org |
| tessdata_fast `kor`, `eng` | 한국어·영어 인식 학습 데이터(`app/src/main/assets/tessdata`) | Apache-2.0 | https://github.com/tesseract-ocr/tessdata_fast |
| `pdf.ttf` (GlyphLessFont) | 검색 가능한 PDF의 보이지 않는 글자 층 글꼴 | Apache-2.0 (Tesseract 일부) | https://github.com/tesseract-ocr/tesseract/tree/main/tessdata |
| AndroidX, Jetpack Compose, Kotlin, kotlinx.coroutines | 앱 프레임워크 | Apache-2.0 | https://developer.android.com, https://kotlinlang.org |

검색 가능한 PDF의 글자 층 구조(빈 글리프 CID 글꼴 + 항등 ToUnicode)는 Tesseract의 PDF 렌더러 방식을 따랐고, 어절 단위로 다시 묶는 방식은 PdfCraft(MIT/Apache-2.0, https://github.com/storytold/pdfcraft)의 OCR 글자 층 설계를 참고했다.

각 라이선스 전문은 `app/src/main/assets/licenses/`에 들어 있고(2026-12-01 각 공식 저장소에서 받음), 앱의 더 보기 메뉴 "앱 정보·오픈소스 라이선스"에서 볼 수 있다. 구성 요소를 더하면 `ui/AboutScreen.kt`의 `COMPONENTS`도 같이 고친다.

This software is based in part on the work of the Independent JPEG Group.
