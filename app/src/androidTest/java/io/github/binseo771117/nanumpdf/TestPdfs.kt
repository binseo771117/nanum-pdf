// instrumented test용 샘플 PDF를 생성하는 헬퍼
package io.github.binseo771117.nanumpdf

import androidx.test.platform.app.InstrumentationRegistry
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.Rect
import java.io.File

object TestPdfs {
    private val dir: File
        get() = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "test-pdfs").apply { mkdirs() }

    fun tempFile(name: String): File = File(dir, name).apply { delete() }

    /** 페이지마다 너비가 다른 빈 PDF. 너비로 페이지를 식별할 수 있다(200, 300, 400, ...pt). */
    fun pagesWithDistinctWidths(count: Int, name: String = "sample.pdf"): File {
        val file = tempFile(name)
        val pdf = PDFDocument()
        repeat(count) { i ->
            val width = 200f + 100f * i
            val page = pdf.addPage(Rect(0f, 0f, width, 500f), 0, pdf.newDictionary(), "")
            pdf.insertPage(-1, page)
        }
        pdf.save(file.absolutePath, "")
        pdf.destroy()
        return file
    }

    /** 글자를 놓은 PDF. 쪽마다 (x, y(아래 기준 pt), 글자) 목록, 글꼴은 Helvetica 24pt, 쪽 크기 400x600pt. */
    fun textPages(pages: List<List<Triple<Float, Float, String>>>, name: String = "text.pdf"): File {
        val file = tempFile(name)
        val pdf = PDFDocument()
        for (items in pages) {
            val font = pdf.newDictionary().apply {
                put("Type", pdf.newName("Font"))
                put("Subtype", pdf.newName("Type1"))
                put("BaseFont", pdf.newName("Helvetica"))
            }
            val resources = pdf.newDictionary().apply { put("Font", pdf.newDictionary().apply { put("F1", font) }) }
            val content = items.joinToString("\n") { (x, y, text) -> "BT /F1 24 Tf $x $y Td ($text) Tj ET" }
            pdf.insertPage(-1, pdf.addPage(Rect(0f, 0f, 400f, 600f), 0, resources, content))
        }
        pdf.save(file.absolutePath, "")
        pdf.destroy()
        return file
    }

    /**
     * 폰트를 임베드하지 않은 한글 PDF. 국내 PDF에 흔한 "Batang + UniKS-UCS2-H" 조합이다.
     * xref 오프셋은 일부러 생략했고 MuPDF가 복구해서 읽는다.
     */
    fun koreanWithoutEmbeddedFont(hexUtf16: String, name: String): File {
        val content = "BT /F1 120 Tf 20 40 Td <$hexUtf16> Tj ET"
        val pdf = """
            %PDF-1.4
            1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200]
              /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >> endobj
            4 0 obj << /Length ${content.length} >> stream
            $content
            endstream endobj
            5 0 obj << /Type /Font /Subtype /Type0 /BaseFont /Batang /Encoding /UniKS-UCS2-H
              /DescendantFonts [6 0 R] >> endobj
            6 0 obj << /Type /Font /Subtype /CIDFontType2 /BaseFont /Batang
              /CIDSystemInfo << /Registry (Adobe) /Ordering (Korea1) /Supplement 2 >>
              /FontDescriptor 7 0 R >> endobj
            7 0 obj << /Type /FontDescriptor /FontName /Batang /Flags 6
              /FontBBox [0 -141 1000 859] /ItalicAngle 0 /Ascent 859 /Descent -141
              /CapHeight 700 /StemV 80 >> endobj
            trailer << /Root 1 0 R >>
            %%EOF
        """.trimIndent()
        return tempFile(name).apply { writeText(pdf, Charsets.ISO_8859_1) }
    }
}
