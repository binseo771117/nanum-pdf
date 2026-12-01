// MuPDF 1.28.5 배열 push 결함 회피: append로 넣은 참조는 Java 객체를 해제해도 저장 파일에서 깨지지 않는지 검증
package io.github.binseo771117.nanumpdf

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFDocument
import io.github.binseo771117.nanumpdf.pdf.OcrTextLayer.append
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PdfArrayAppendTest {

    @Test
    fun appendedReferences_surviveReleasingTheirJavaWrappers() {
        val src = TestPdfs.pagesWithDistinctWidths(1, "append-src.pdf")
        val doc = Document.openDocument(src.absolutePath) as PDFDocument
        val arr = doc.newArray()
        val a = doc.addStream("q", doc.newDictionary())
        val b = doc.addStream("Q", doc.newDictionary())
        arr.append(a)
        arr.append(b)
        doc.findPage(0).put("Contents", arr)
        // 가비지 컬렉션이 일어난 것과 같은 상황을 바로 만든다(push였다면 여기서 항목이 깨진다)
        a.destroy()
        b.destroy()
        arr.destroy()
        val out = TestPdfs.tempFile("append-out.pdf")
        doc.save(out.absolutePath, "garbage=compact")
        doc.destroy()
        val bytes = String(out.readBytes(), Charsets.ISO_8859_1)
        assertFalse(bytes, "unknown object" in bytes)
        val contents = Regex("""/Contents\[(.*?)]""").find(bytes)!!.groupValues[1]
        assertEquals("참조 두 개: $contents", 2, Regex("""\d+ 0 R""").findAll(contents).count())
    }
}
