// 폰트가 임베드되지 않은 한글 PDF가 빈칸·두부(□) 없이 실제 글자로 그려지는지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KoreanFontRenderingTest {

    private fun render(hex: String, name: String): Bitmap = runBlocking {
        val editor = PdfEditor.open(TestPdfs.koreanWithoutEmbeddedFont(hex, name))
        editor.renderPage(0, widthPx = 200).also { editor.close() }
    }

    private fun darkPixels(b: Bitmap): Int {
        var n = 0
        for (y in 0 until b.height) for (x in 0 until b.width) {
            if (Color.red(b.getPixel(x, y)) < 128) n++
        }
        return n
    }

    @Test
    fun hangulWithoutEmbeddedFont_rendersDistinctGlyphs() {
        val han = render("D55C", "han.pdf") // 한
        val geul = render("AE00", "geul.pdf") // 글

        assertTrue("'한'이 빈칸으로 그려졌다", darkPixels(han) > 200)
        assertTrue("'글'이 빈칸으로 그려졌다", darkPixels(geul) > 200)
        // 두부 상자는 글자가 달라도 모양이 같다. 두 글자의 픽셀이 같으면 대체 폰트가 없는 것이다.
        assertFalse("두 글자가 같은 모양(두부)으로 그려졌다", han.sameAs(geul))
    }
}
