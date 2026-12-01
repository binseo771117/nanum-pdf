// 페이지 사진(JPEG) 위에 OCR 어절을 보이지 않는 글자로 얹어 검색·복사 가능한 PDF를 쓰는 작성기
package io.github.binseo771117.nanumpdf.pdf

import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.Rect
import io.github.binseo771117.nanumpdf.ocr.OcrPage
import io.github.binseo771117.nanumpdf.pdf.OcrTextLayer.fmt
import kotlinx.coroutines.withContext
import java.io.File

/** 쪽 하나: 이미지 파일과 그 이미지의 인식 결과, 이미지 해상도(쪽 크기를 정한다). */
class SearchablePage(val jpeg: File, val ocr: OcrPage, val dpi: Int)

object SearchablePdfWriter {

    /** [glyphlessFont]는 Tesseract 무형 글꼴(pdf.ttf). 글자 층 구조는 [OcrTextLayer] 참고. */
    suspend fun write(pages: List<SearchablePage>, glyphlessFont: ByteArray, target: File) = withContext(MuPdf.dispatcher) {
        require(pages.isNotEmpty()) { "페이지가 없습니다" }
        val doc = PDFDocument()
        try {
            val font = OcrTextLayer.addGlyphlessFont(doc, glyphlessFont)
            for (page in pages) addPage(doc, page, font)
            doc.save(target.absolutePath, "garbage=compact,compress")
        } finally {
            doc.destroy()
        }
    }

    private fun addPage(doc: PDFDocument, page: SearchablePage, font: PDFObject) {
        val ocr = page.ocr
        val ptPerPx = 72f / page.dpi
        val pageW = ocr.widthPx * ptPerPx
        val pageH = ocr.heightPx * ptPerPx

        val image = Image(page.jpeg.readBytes())
        val xObjects = doc.newDictionary().apply { put("Im0", doc.addImage(image)) }
        image.destroy()
        val fonts = doc.newDictionary().apply { put("F0", font) }
        val resources = doc.newDictionary().apply {
            put("XObject", xObjects)
            put("Font", fonts)
        }

        // q…Q로 감싸 렌더링 모드 3이 뒤에 추가되는 내용(머리말 등)까지 안 보이게 만드는 일을 막는다
        val content = fmt("q %.3f 0 0 %.3f 0 0 cm /Im0 Do Q\n", pageW, pageH) +
            "q\n" + OcrTextLayer.textOperators(ocr, ptPerPx, pageH, "F0") + "Q\n"

        val pageObj = doc.addPage(Rect(0f, 0f, pageW, pageH), 0, resources, content)
        doc.insertPage(-1, pageObj)
    }
}
