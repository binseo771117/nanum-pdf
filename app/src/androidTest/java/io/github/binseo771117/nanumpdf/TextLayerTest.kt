// 기존 PDF 쪽에 글자 층 넣기: 회전 90·270, 원점이 0이 아닌 MediaBox와 남는 cm, 상속 리소스에서 검색 위치·그림 보존·암호 저장 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.Rect
import io.github.binseo771117.nanumpdf.ocr.OcrEngine
import io.github.binseo771117.nanumpdf.ocr.TessData
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class TextLayerTest {

    private enum class Kind { PLAIN, ROTATE_90, ROTATE_270, SHIFTED_WITH_LEFTOVER_CM, INHERITED_RESOURCES }

    /** 300dpi A4에 한글 세 줄을 그린 바로 선 그림 */
    private fun uprightPage(): Bitmap {
        val bitmap = Bitmap.createBitmap(2480, 3508, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 60f; typeface = Typeface.DEFAULT }
        Canvas(bitmap).apply {
            listOf("주민센터 이용 안내", "민원 창구 운영 시간이 변경됩니다", "수수료는 50,000원입니다").forEachIndexed { i, line ->
                drawText(line, 250f, 400f + i * 110f, paint)
            }
        }
        return bitmap
    }

    private fun jpeg(bitmap: Bitmap): ByteArray =
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

    private fun rotated(bitmap: Bitmap, degrees: Float): Bitmap =
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, android.graphics.Matrix().apply { postRotate(degrees) }, true)

    /** 스캔 PDF처럼 그림 한 장만 있는 쪽. 종류마다 화면에 보이는 모습은 모두 바로 선 A4다. */
    private fun scanPdf(kind: Kind): File {
        val page = uprightPage()
        // 저장된 그림을 반대로 돌려 두면 /Rotate가 화면에서 다시 바로 세운다
        val stored = when (kind) {
            Kind.ROTATE_90 -> rotated(page, -90f)
            Kind.ROTATE_270 -> rotated(page, 90f)
            else -> page
        }
        val doc = PDFDocument()
        val image = Image(jpeg(stored))
        val res = doc.newDictionary().apply { put("XObject", doc.newDictionary().apply { put("Im0", doc.addImage(image)) }) }
        image.destroy()
        val (box, rotate, content) = when (kind) {
            Kind.ROTATE_90 -> Triple(Rect(0f, 0f, 842f, 595f), 90, "q 842 0 0 595 0 0 cm /Im0 Do Q")
            Kind.ROTATE_270 -> Triple(Rect(0f, 0f, 842f, 595f), 270, "q 842 0 0 595 0 0 cm /Im0 Do Q")
            // q 없이 남는 축소 cm. 글자 층이 감싸지 않으면 반 크기로 어긋난다.
            Kind.SHIFTED_WITH_LEFTOVER_CM -> Triple(Rect(100f, 50f, 695f, 892f), 0, "0.5 0 0 0.5 50 25 cm 1190 0 0 1684 100 50 cm /Im0 Do")
            else -> Triple(Rect(0f, 0f, 595f, 842f), 0, "q 595 0 0 842 0 0 cm /Im0 Do Q")
        }
        doc.insertPage(-1, doc.addPage(box, rotate, res, content))
        if (kind == Kind.INHERITED_RESOURCES) {
            // 리소스를 쪽이 아니라 상위 Pages 노드에 둔다
            doc.trailer.get("Root").get("Pages").put("Resources", res)
            doc.findPage(0).delete("Resources")
        }
        val file = TestPdfs.tempFile("layer-${kind.name}.pdf")
        doc.save(file.absolutePath, "")
        doc.destroy()
        return file
    }

    private suspend fun addLayer(pdf: PdfEditor) {
        val size = pdf.pageSize(0)
        val bitmap = pdf.renderPage(0, (size.width / 72f * 300f).roundToInt())
        pdf.addTextLayer(0, engine.recognize(bitmap, 300), font)
    }

    private fun darkIn(bitmap: Bitmap, box: RectF): Int {
        var n = 0
        for (y in (box.top * bitmap.height).toInt() until (box.bottom * bitmap.height).toInt().coerceAtMost(bitmap.height)) {
            for (x in (box.left * bitmap.width).toInt() until (box.right * bitmap.width).toInt().coerceAtMost(bitmap.width)) {
                if (Color.red(bitmap.getPixel(x, y)) < 110) n++
            }
        }
        return n
    }

    private fun meanLum(b: Bitmap): Double {
        var sum = 0L
        for (y in 0 until b.height step 3) for (x in 0 until b.width step 3) sum += Color.red(b.getPixel(x, y))
        return sum.toDouble() / ((b.height / 3 + 1) * (b.width / 3 + 1))
    }

    private fun check(kind: Kind) = runBlocking {
        val pdf = PdfEditor.open(scanPdf(kind))
        assertEquals("$kind: 처음엔 글자 없는 쪽", listOf(0), pdf.pagesWithoutText())
        val before = pdf.renderPage(0, 600)
        addLayer(pdf)

        val text = pdf.pageText(0).replace("\n", " ")
        assertTrue("$kind 추출 텍스트: $text", "민원" in text && "수수료는" in text)
        assertEquals("$kind: 두 번째 실행에서는 건너뛴다", emptyList<Int>(), pdf.pagesWithoutText())

        val after = pdf.renderPage(0, 600)
        assertEquals("$kind: 그림이 그대로 보여야 한다(글자 층은 안 보임)", meanLum(before), meanLum(after), 0.5)
        val hits = pdf.searchBoxes(0, "민원")
        assertEquals("$kind: 검색 결과 하나", 1, hits.size)
        val box = hits.single().single()
        // 위치가 결과마다 흔들리지 않고(배열 참조 결함이 있을 때 90도 쪽에서 흔들렸다), 저장 후 다시 열어도 같아야 한다
        repeat(30) { assertEquals("$kind: 반복 검색", 1, pdf.searchBoxes(0, "민원").singleOrNull()?.size) }
        val saved = TestPdfs.tempFile("layer-check-saved.pdf").also { pdf.saveTo(it, SaveSecurity.Keep) }
        PdfEditor.open(saved).apply { assertEquals("$kind: 저장 후", 1, searchBoxes(0, "민원").singleOrNull()?.size); close() }
        assertTrue("$kind: 검색 상자 $box 안에 글자 픽셀", darkIn(after, box) > 30)
        // 둘째 줄 왼쪽: 화면 가로 10~40%, 세로 10~16% 근처
        assertTrue("$kind: 위치 $box", box.left in 0.05f..0.4f && box.centerY() in 0.08f..0.18f)
        pdf.close()
    }

    @Test fun plainPage() = check(Kind.PLAIN)
    @Test fun rotated90() = check(Kind.ROTATE_90)
    @Test fun rotated270() = check(Kind.ROTATE_270)
    @Test fun shiftedMediaBox_withLeftoverCm() = check(Kind.SHIFTED_WITH_LEFTOVER_CM)
    @Test fun inheritedResources() = check(Kind.INHERITED_RESOURCES)

    /** 앱 흐름: 되돌리기 스냅샷 저장 → 글자 층 → 새 파일로 저장. 스냅샷 뒤에 만든 객체가 저장에서 사라지면 안 된다. */
    @Test
    fun layerAddedAfterASnapshot_survivesTheNextSave() = runBlocking {
        val pdf = PdfEditor.open(scanPdf(Kind.PLAIN))
        pdf.snapshotTo(TestPdfs.tempFile("layer-before.pdf"))
        addLayer(pdf)
        val out = TestPdfs.tempFile("layer-after-snapshot.pdf")
        pdf.saveTo(out, SaveSecurity.Keep)
        pdf.close()
        val e = PdfEditor.open(out)
        val text = e.pageText(0)
        e.close()
        assertTrue("저장한 파일에 글자 층: $text", "민원" in text)
    }

    /** 저장(garbage=compact)이 객체 번호를 다시 매긴 뒤 다른 쪽에 글자 층을 넣어도, 두 쪽 모두 글꼴이 멀쩡해야 한다 */
    @Test
    fun secondLayerAfterARenumberingSave_keepsBothPagesSearchable() = runBlocking {
        val two = TestPdfs.tempFile("layer-two.pdf")
        PdfEditor.open(scanPdf(Kind.PLAIN)).apply {
            appendFrom(scanPdf(Kind.PLAIN))
            appendFrom(scanPdf(Kind.PLAIN))
            saveTo(two, SaveSecurity.Keep)
            close()
        }
        val pdf = PdfEditor.open(two)
        suspend fun layer(index: Int) {
            val size = pdf.pageSize(index)
            pdf.addTextLayer(index, engine.recognize(pdf.renderPage(index, (size.width / 72f * 300f).roundToInt()), 300), font)
        }
        layer(0)
        pdf.deletePage(1) // 쓰레기 객체를 만들어 다음 저장이 번호를 다시 매기게 한다
        pdf.saveTo(TestPdfs.tempFile("layer-mid.pdf"), SaveSecurity.Keep)
        layer(1)
        val out = TestPdfs.tempFile("layer-two-out.pdf")
        pdf.saveTo(out, SaveSecurity.Keep)
        pdf.close()
        val bytes = String(out.readBytes(), Charsets.ISO_8859_1)
        assertTrue("깨진 참조 없음", "unknown object" !in bytes)
        val e = PdfEditor.open(out)
        for (i in 0..1) assertTrue("${i}쪽 검색", e.searchBoxes(i, "민원").singleOrNull()?.isNotEmpty() == true)
        e.close()
    }

    @Test
    fun layerSurvivesEncryptedSaves() = runBlocking {
        val locked = TestPdfs.tempFile("layer-locked.pdf")
        PdfEditor.open(scanPdf(Kind.PLAIN)).apply { saveTo(locked, SaveSecurity.Protect("abcd1234")); close() }
        val pdf = PdfEditor.open(locked, "abcd1234")
        addLayer(pdf)
        val keep = TestPdfs.tempFile("layer-keep.pdf").also { pdf.saveTo(it, SaveSecurity.Keep) }
        val removed = TestPdfs.tempFile("layer-removed.pdf").also { pdf.saveTo(it, SaveSecurity.Remove) }
        pdf.close()
        for ((file, pw) in listOf(keep to "abcd1234", removed to null)) {
            val e = PdfEditor.open(file, pw)
            assertTrue("${file.name}: 저장 후에도 검색", e.search(0, "수수료").isNotEmpty())
            e.close()
        }
    }

    companion object {
        private lateinit var engine: OcrEngine
        private lateinit var font: ByteArray

        @BeforeClass @JvmStatic
        fun setUp() {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            val data = TessData.install(ctx)
            engine = OcrEngine(data)
            font = File(data, "tessdata/pdf.ttf").readBytes()
        }

        @AfterClass @JvmStatic
        fun tearDown() = runBlocking { engine.close() }
    }
}
