// 검색 가능한 PDF가 한글 텍스트를 담고, 글자 위치가 그림 속 단어와 맞고, 쪽 크기가 A4에 맞는지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.ocr.OcrEngine
import io.github.binseo771117.nanumpdf.ocr.TessData
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class OcrEngineTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** 300dpi A4(2480x3508)에 한글 문장을 줄마다 그린 JPEG. 줄의 위쪽 y(px)를 함께 돌려준다. */
    private fun koreanPage(lines: List<String>): Pair<File, List<Float>> {
        val bitmap = Bitmap.createBitmap(2480, 3508, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 50f
            typeface = Typeface.DEFAULT
        }
        val tops = lines.indices.map { 300f + it * 90f }
        val canvas = Canvas(bitmap)
        lines.forEachIndexed { i, line -> canvas.drawText(line, 250f, tops[i] - paint.ascent(), paint) }
        val file = File(context.cacheDir, "ocr-page.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file to tops
    }

    @Test
    fun searchablePdf_containsKoreanText_atTheRightPlace_onAnA4Page() = runBlocking {
        val lines = listOf("주민센터 이용 안내", "민원 창구 운영 시간이 변경됩니다", "수수료는 50,000원입니다")
        val (jpeg, tops) = koreanPage(lines)
        val out = File(context.cacheDir, "searchable.pdf").apply { delete() }

        val engine = OcrEngine(TessData.install(context))
        val plain = engine.recognize(BitmapFactory.decodeFile(jpeg.absolutePath)).text
        engine.createSearchablePdf(listOf(jpeg), out)
        engine.close()
        assertTrue("텍스트 인식만으로도 읽혀야 한다: $plain", "주민센터" in plain)

        val pdf = PdfEditor.open(out)
        assertEquals(1, pdf.pageCount())
        val size = pdf.pageSize(0)
        assertEquals("A4 폭", 595f, size.width, 3f)
        assertEquals("A4 높이", 842f, size.height, 3f)

        // 한국어는 어절이 끊기지 않아야 검색된다(Tesseract 자체 PDF 렌더러는 "수 수 료 는"처럼 끊었다)
        val text = pdf.pageText(0).replace("\n", " ")
        for (word in listOf("주민센터", "수수료는", "50,000원입니다", "변경됩니다")) {
            assertTrue("'$word'가 추출 텍스트에 없다: $text", word in text)
        }
        assertTrue("'수수료'로 검색돼야 한다", pdf.search(0, "수수료").isNotEmpty())
        // 어절 사이 띄어쓰기도 실제 문자로 들어가야 다른 뷰어에서도 붙지 않는다
        assertTrue("띄어쓰기 유지: $text", "수수료는 50,000원입니다" in text && "민원 창구 운영" in text)
        assertTrue("'민원 창구'로 검색돼야 한다", pdf.search(0, "민원 창구").isNotEmpty())

        // "민원"은 둘째 줄에 있다. 픽셀 위치를 pt로 바꾼 범위 안에 검색 결과가 있어야 한다(글자 층이 어긋나지 않음).
        val hits = pdf.search(0, "민원")
        assertTrue("검색 결과 없음", hits.isNotEmpty())
        val ptPerPx = 842f / 3508f
        val lineTop = tops[1] * ptPerPx
        val lineBottom = (tops[1] + 70f) * ptPerPx
        val hit = hits.first()
        assertTrue("세로 위치 ${hit.top}~${hit.bottom}, 기대 $lineTop~$lineBottom", hit.centerY() in lineTop..lineBottom)
        assertTrue("가로 위치 ${hit.left}", hit.left in (200f * ptPerPx)..(1200f * ptPerPx))

        // 원본 사진이 쪽에 그려져 있어야 한다(보이는 글자는 이미지, 글자 층은 보이지 않음)
        val render = pdf.renderPage(0, widthPx = 1240)
        val y = ((tops[0] + 30f) / 2).toInt()
        val dark = (0 until 1240).count { Color.red(render.getPixel(it, y)) < 100 }
        assertTrue("이미지의 글자 픽셀이 보여야 한다: $dark", dark > 20)
        pdf.close()
    }

    @Test
    fun install_isReusedAndSurvivesInterruptedCopy() {
        val first = TessData.install(context)
        assertTrue(File(first, "tessdata/kor.traineddata").length() > 1_000_000)
        assertEquals("이미 설치돼 있으면 같은 경로", first, TessData.install(context))

        // 복사 도중 죽은 흔적(staging)이 남아 있어도 다음 설치가 정상이어야 한다
        File(first).deleteRecursively()
        File(context.filesDir, "ocr/staging").apply { mkdirs(); File(this, "kor.traineddata").writeText("broken") }
        val again = TessData.install(context)
        assertTrue(File(again, "tessdata/kor.traineddata").length() > 1_000_000)
        assertTrue(File(again, "tessdata/pdf.ttf").exists())
    }
}
