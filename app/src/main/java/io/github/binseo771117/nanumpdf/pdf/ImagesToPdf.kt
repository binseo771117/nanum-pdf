// JPEG 이미지들을 A4 페이지 한 장씩에 맞춰 넣은 새 PDF를 만드는 생성기 (JPEG은 재압축 없이 그대로 담음)
package io.github.binseo771117.nanumpdf.pdf

import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.Rect
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.min

object ImagesToPdf {
    private const val A4_SHORT = 595f
    private const val A4_LONG = 842f

    /** 가로가 긴 이미지는 가로 A4, 아니면 세로 A4에 비율을 유지해 가운데 맞춘다. */
    suspend fun create(jpegs: List<ByteArray>, target: File) = withContext(MuPdf.dispatcher) {
        require(jpegs.isNotEmpty()) { "이미지가 없습니다" }
        val doc = PDFDocument()
        try {
            for (bytes in jpegs) addImagePage(doc, bytes)
            doc.save(target.absolutePath, "garbage=compact,compress")
        } finally {
            doc.destroy()
        }
    }

    private fun addImagePage(doc: PDFDocument, jpeg: ByteArray) {
        val image = Image(jpeg)
        try {
            val w = image.width.toFloat()
            val h = image.height.toFloat()
            val (pageW, pageH) = if (w > h) A4_LONG to A4_SHORT else A4_SHORT to A4_LONG
            val scale = min(pageW / w, pageH / h)
            val drawW = w * scale
            val drawH = h * scale
            val x = (pageW - drawW) / 2
            val y = (pageH - drawH) / 2

            val xObjects = doc.newDictionary().apply { put("Im0", doc.addImage(image)) }
            val resources = doc.newDictionary().apply { put("XObject", xObjects) }
            // 콘텐츠 스트림 숫자는 로케일과 무관하게 소수점(.)을 써야 한다
            val content = String.format(Locale.US, "q %.3f 0 0 %.3f %.3f %.3f cm /Im0 Do Q", drawW, drawH, x, y)
            val page = doc.addPage(Rect(0f, 0f, pageW, pageH), 0, resources, content)
            doc.insertPage(-1, page)
        } finally {
            image.destroy()
        }
    }
}
