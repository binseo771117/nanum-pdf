// 조명 보정: 한쪽이 절반 밝기로 어두운 종이가 고르게 하얘지고 글자는 어두운 채로 남는지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.scan.Illumination
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IlluminationTest {

    private fun lum(p: Int) = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000

    /** (x0..x1, y0..y1) 영역의 평균 밝기 */
    private fun mean(b: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): Double {
        var sum = 0L
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) { sum += lum(b.getPixel(x, y)); n++ }
        return sum.toDouble() / n
    }

    @Test
    fun shadowedPaper_becomesEvenlyWhite_andTextStaysDark() {
        val w = 1200
        val h = 1600
        val page = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(235, 232, 225)) }
        val line = "주민센터 이용 안내 민원 창구 운영 시간"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 30); textSize = 40f }
        // 기기마다 기본 글꼴 폭이 달라(삼성 글꼴은 좁다) 줄이 x 80~1030을 채우도록 글자 크기를 맞춘다
        paint.textSize = 40f * 950f / paint.measureText(line)
        Canvas(page).apply { for (i in 0 until 20) drawText(line, 80f, 200f + i * 60f, paint) }
        // 왼쪽 1.0 → 오른쪽 0.5로 어두워지는 조명
        val row = IntArray(w)
        for (y in 0 until h) {
            page.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val g = 1f - 0.5f * x / w
                val p = row[x]
                row[x] = Color.rgb((Color.red(p) * g).toInt(), (Color.green(p) * g).toInt(), (Color.blue(p) * g).toInt())
            }
            page.setPixels(row, 0, w, 0, y, w, 1)
        }
        val leftBefore = mean(page, 40, 70, 1450, 1550)
        val rightBefore = mean(page, 1130, 1160, 1450, 1550)
        assertTrue("준비: 오른쪽이 어둡다 $leftBefore / $rightBefore", rightBefore < leftBefore * 0.6)

        val out = Illumination.whitenPaper(page)
        val left = mean(out, 40, 70, 1450, 1550)
        val right = mean(out, 1130, 1160, 1450, 1550)
        assertTrue("빈 종이는 양쪽 다 하얗게: $left / $right", left > 230 && right > 230)
        assertTrue("좌우 차이가 거의 없다: $left / $right", kotlin.math.abs(left - right) < 10)

        // 오른쪽 글자 줄의 가장 어두운 픽셀은 여전히 어둡다
        var darkest = 255
        for (y in 160 until 215) for (x in 700 until 1030) darkest = minOf(darkest, lum(out.getPixel(x, y)))
        assertTrue("글자는 어두운 채로: $darkest", darkest < 90)
    }

    /** 칸 여러 개에 걸친 어두운 머리띠·사진 영역을 "어두운 종이"로 보고 밝혀 버리면 안 된다(실제 크기 3000px). */
    @Test
    fun largeDarkAreas_stayDark_whilePaperWhitens() {
        val w = 2250
        val h = 3000
        val page = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 198, 190)) }
        val canvas = Canvas(page)
        // 위쪽 머리띠(폭 전체, 높이 360px = 칸 7개)와 가운데 사진 상자(900x900)
        canvas.drawRect(0f, 0f, w.toFloat(), 360f, Paint().apply { color = Color.rgb(30, 40, 70) })
        canvas.drawRect(600f, 1000f, 1500f, 1900f, Paint().apply { color = Color.rgb(60, 50, 45) })
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 30); textSize = 48f }
        for (i in 0 until 10) canvas.drawText("수수료는 10년 복수여권 기준 50,000원입니다 $i", 100f, 2100f + i * 80f, text)

        val headerBefore = mean(page, 900, 1300, 120, 240)
        val photoBefore = mean(page, 950, 1150, 1350, 1550)
        val out = Illumination.whitenPaper(page)
        val paper = mean(out, 100, 400, 500, 800)
        val header = mean(out, 900, 1300, 120, 240)
        val photo = mean(out, 950, 1150, 1350, 1550)
        assertTrue("종이는 하얗게: $paper", paper > 230)
        // 종이와 같은 비율(245/200 ≈ 1.2배)까지는 밝아져도 되지만 2.5배로 씻겨 나가면 안 된다
        assertTrue("머리띠는 어둡게: $headerBefore → $header", header < headerBefore * 1.35)
        assertTrue("사진 상자는 어둡게: $photoBefore → $photo", photo < photoBefore * 1.35)
    }
}
