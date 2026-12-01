// 잉크 주석: 그린 자리에 렌더되는지(회전 쪽 포함), 암호 문서의 모든 저장 경로에서 남는지, 이번에 넣은 것만 지우는지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class InkAnnotationTest {

    private val red = 0xFFD32F2F.toInt()

    /** 0..1 좌표 주변(±2px)에 빨간 픽셀이 있는지 */
    private fun redNear(bitmap: Bitmap, x: Float, y: Float): Boolean {
        val cx = (x * bitmap.width).toInt()
        val cy = (y * bitmap.height).toInt()
        for (dy in -2..2) for (dx in -2..2) {
            val p = bitmap.getPixel((cx + dx).coerceIn(0, bitmap.width - 1), (cy + dy).coerceIn(0, bitmap.height - 1))
            if (Color.red(p) > 150 && Color.green(p) < 110 && Color.blue(p) < 110) return true
        }
        return false
    }

    /** (0.1, 0.2) → (0.5, 0.2) 가로선 */
    private val line = listOf(listOf(PointF(0.1f, 0.2f), PointF(0.3f, 0.2f), PointF(0.5f, 0.2f)))

    @Test
    fun inkIsRenderedWhereItWasDrawn_alsoOnARotatedPage_andAfterSaving() = runBlocking {
        val pdf = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(2, "ink-src.pdf"))
        pdf.addInk(0, line, red, widthFraction = 0.01f)
        val page0 = pdf.renderPage(0, 400)
        assertTrue("선 위", redNear(page0, 0.3f, 0.2f))
        assertTrue("선 밖에는 없음", !redNear(page0, 0.3f, 0.6f))

        // 회전한 쪽에서는 화면에 보이는 좌표 그대로 그려져야 한다
        pdf.rotatePage(1, 90)
        pdf.addInk(1, listOf(listOf(PointF(0.7f, 0.3f), PointF(0.9f, 0.3f))), red, 0.01f)
        assertTrue("회전 쪽 선 위", redNear(pdf.renderPage(1, 500), 0.8f, 0.3f))

        val out = TestPdfs.tempFile("ink-out.pdf")
        pdf.saveTo(out, SaveSecurity.Keep)
        pdf.close()
        val reopened = PdfEditor.open(out)
        assertTrue("저장 후 0쪽", redNear(reopened.renderPage(0, 400), 0.3f, 0.2f))
        assertTrue("저장 후 회전 쪽", redNear(reopened.renderPage(1, 500), 0.8f, 0.3f))
        assertEquals(90, reopened.rotation(1))
        assertEquals(1, reopened.annotationIds(0).size)
        reopened.close()
    }

    @Test
    fun inkSurvivesEverySavePath_ofAnEncryptedDocument() = runBlocking {
        val locked = TestPdfs.tempFile("ink-locked.pdf")
        PdfEditor.open(TestPdfs.pagesWithDistinctWidths(2, "ink-plain.pdf")).apply {
            saveTo(locked, SaveSecurity.Protect("abcd1234"))
            close()
        }
        val pdf = PdfEditor.open(locked, "abcd1234")
        pdf.addInk(0, line, red, 0.01f)

        fun check(file: File, password: String?, label: String) = runBlocking {
            val e = PdfEditor.open(file, password)
            assertTrue("$label: 잉크가 보여야 한다", redNear(e.renderPage(0, 400), 0.3f, 0.2f))
            e.close()
        }
        // 같은 편집기로 여러 번 저장해도 매번 잉크가 남아야 한다(유지 저장은 열린 문서를 직접 저장한다)
        val keep = TestPdfs.tempFile("ink-keep.pdf").also { pdf.saveTo(it, SaveSecurity.Keep) }
        val protect = TestPdfs.tempFile("ink-protect.pdf").also { pdf.saveTo(it, SaveSecurity.Protect("newpass1")) }
        val remove = TestPdfs.tempFile("ink-remove.pdf").also { pdf.saveTo(it, SaveSecurity.Remove) }
        val extract = TestPdfs.tempFile("ink-extract.pdf").also { pdf.extractPagesTo(setOf(0), it, SaveSecurity.Keep) }
        val compress = TestPdfs.tempFile("ink-compress.pdf").also { pdf.saveCompressedTo(it, SaveSecurity.Keep) }
        val keepAgain = TestPdfs.tempFile("ink-keep2.pdf").also { pdf.saveTo(it, SaveSecurity.Keep) }
        pdf.close()

        check(keep, "abcd1234", "유지")
        check(protect, "newpass1", "새 비밀번호")
        check(remove, null, "비밀번호 해제")
        check(extract, "abcd1234", "추출")
        check(compress, "abcd1234", "압축")
        check(keepAgain, "abcd1234", "다시 유지")
    }

    /** 쪽 삭제 뒤 저장(garbage=compact)이 객체 번호를 바꿔도, 이번에 넣은 잉크만 지워야 한다 */
    @Test
    fun sessionInk_survivesRenumberingSave_andNeverHitsOriginalAnnotations() = runBlocking {
        val original = TestPdfs.tempFile("ink-renumber-src.pdf")
        PdfEditor.open(TestPdfs.pagesWithDistinctWidths(3, "ink-three.pdf")).apply {
            addInk(2, line, red, 0.01f) // 원래 파일에 있던 주석
            saveTo(original, SaveSecurity.Keep)
            close()
        }
        val pdf = PdfEditor.open(original)
        pdf.deletePage(0)
        val added = pdf.addInk(1, listOf(listOf(PointF(0.1f, 0.7f), PointF(0.5f, 0.7f))), red, 0.01f)
        pdf.saveTo(TestPdfs.tempFile("ink-renumber-out.pdf"), SaveSecurity.Keep)

        assertEquals(1, pdf.removeAnnotations(1, setOf(added)))
        val bitmap = pdf.renderPage(1, 400)
        assertTrue("원래 주석은 남는다", redNear(bitmap, 0.3f, 0.2f))
        assertTrue("이번에 넣은 것만 지워진다", !redNear(bitmap, 0.3f, 0.7f))
        pdf.close()
    }

    @Test
    fun removeAnnotations_deletesOnlyTheGivenOnes() = runBlocking {
        // 파일에 원래 있던 주석 하나
        val original = TestPdfs.tempFile("ink-original.pdf")
        PdfEditor.open(TestPdfs.pagesWithDistinctWidths(1, "ink-one.pdf")).apply {
            addInk(0, line, red, 0.01f)
            saveTo(original, SaveSecurity.Keep)
            close()
        }
        val pdf = PdfEditor.open(original)
        val before = pdf.annotationIds(0).toSet()
        val added = pdf.addInk(0, listOf(listOf(PointF(0.1f, 0.7f), PointF(0.5f, 0.7f))), red, 0.01f)
        assertEquals(before.size + 1, pdf.annotationIds(0).size)

        assertEquals(1, pdf.removeAnnotations(0, setOf(added)))
        assertEquals("원래 주석은 남는다", before, pdf.annotationIds(0).toSet())
        val bitmap = pdf.renderPage(0, 400)
        assertTrue(redNear(bitmap, 0.3f, 0.2f))
        assertTrue("지운 선은 안 보인다", !redNear(bitmap, 0.3f, 0.7f))
        pdf.close()
    }
}
