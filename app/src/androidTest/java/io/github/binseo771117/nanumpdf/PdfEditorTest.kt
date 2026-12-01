// PdfEditor의 페이지 회전·삭제·저장이 원본을 건드리지 않고 새 파일에 반영되는지 검증
package io.github.binseo771117.nanumpdf

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PdfEditorTest {

    @Test
    fun rotateAndDelete_areSavedToNewFile_andSourceIsUnchanged() = runBlocking {
        val source = TestPdfs.pagesWithDistinctWidths(3)
        val originalBytes = source.readBytes()
        val output = TestPdfs.tempFile("out.pdf")

        val editor = PdfEditor.open(source)
        editor.rotatePage(0, 90)
        editor.deletePage(1) // 너비 300 페이지 삭제
        editor.saveTo(output)
        editor.close()

        assertArrayEquals("원본 파일이 바뀌면 안 된다", originalBytes, source.readBytes())

        val saved = PdfEditor.open(output)
        assertEquals(2, saved.pageCount())
        assertEquals(90, saved.rotation(0))
        assertEquals(0, saved.rotation(1))
        // 남은 두 번째 페이지는 원래 세 번째(너비 400pt) 페이지여야 한다
        val bitmap = saved.renderPage(1, widthPx = 400)
        assertEquals(500, bitmap.height)
        saved.close()
    }

    @Test
    fun rotatedPage_rendersWithSwappedAspect() = runBlocking {
        val editor = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(1))
        editor.rotatePage(0, 90)
        val bitmap = editor.renderPage(0, widthPx = 500) // 200x500 페이지가 500x200이 된다
        assertEquals(200, bitmap.height)
        editor.rotatePage(0, -90)
        assertEquals(0, editor.rotation(0))
        editor.close()
    }

    @Test
    fun nonPdfFile_isRejected() {
        val file = TestPdfs.tempFile("not.pdf").apply { writeText("hello") }
        assertThrows(Exception::class.java) { runBlocking { PdfEditor.open(file) } }
    }

    /** 폭 100px로 그린 높이에서 원래 너비(200, 300, ...pt)를 역산해 페이지를 식별한다. 높이는 모두 500pt다. */
    private suspend fun widthsOf(editor: PdfEditor): List<Int> =
        (0 until editor.pageCount()).map {
            val height = editor.renderPage(it, widthPx = 100).height
            (50000.0 / height / 100).roundToInt() * 100
        }

    @Test
    fun movePage_reordersPages() = runBlocking {
        val editor = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(3))
        editor.movePage(from = 0, to = 2)
        assertEquals(listOf(300, 400, 200), widthsOf(editor))
        editor.movePage(from = 2, to = 0)
        assertEquals(listOf(200, 300, 400), widthsOf(editor))
        editor.close()
    }

    @Test
    fun appendFrom_addsAllPagesOfOtherPdfAtTheEnd() = runBlocking {
        val editor = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(2, name = "a.pdf"))
        editor.appendFrom(TestPdfs.pagesWithDistinctWidths(3, name = "b.pdf"))
        assertEquals(listOf(200, 300, 200, 300, 400), widthsOf(editor))

        val output = TestPdfs.tempFile("merged.pdf")
        editor.saveTo(output)
        editor.close()
        val saved = PdfEditor.open(output)
        assertEquals(5, saved.pageCount())
        saved.close()
    }

    @Test
    fun extractPagesTo_writesOnlySelectedPages_keepingRotation_andLeavesEditorIntact() = runBlocking {
        val editor = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(3))
        editor.rotatePage(2, 90)
        val output = TestPdfs.tempFile("extract.pdf")
        editor.extractPagesTo(listOf(2, 0), output)
        assertEquals(3, editor.pageCount())
        editor.close()

        val extracted = PdfEditor.open(output)
        assertEquals("문서 순서대로 담긴다", 2, extracted.pageCount())
        assertEquals(0, extracted.rotation(0))
        assertEquals(90, extracted.rotation(1))
        extracted.close()
    }
}
