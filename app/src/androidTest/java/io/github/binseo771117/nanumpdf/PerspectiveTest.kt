// 원근 보정이 기울어진 사각형의 네 모서리를 결과 이미지의 네 모서리로 정확히 펴는지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.scan.Perspective
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PerspectiveTest {

    /** 600x800 흰 문서. 네 모서리에 색이 다른 80px 표식(왼쪽 위 빨강, 오른쪽 위 초록, 오른쪽 아래 파랑, 왼쪽 아래 검정). */
    private fun markedDocument(): Bitmap {
        val doc = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val c = Canvas(doc)
        val p = Paint()
        fun mark(color: Int, x: Float, y: Float) = c.drawRect(x, y, x + 80, y + 80, p.apply { this.color = color })
        mark(Color.RED, 0f, 0f)
        mark(Color.GREEN, 520f, 0f)
        mark(Color.BLUE, 520f, 720f)
        mark(Color.BLACK, 0f, 720f)
        return doc
    }

    private fun near(actual: Int, expected: Int) =
        Math.abs(Color.red(actual) - Color.red(expected)) < 60 &&
            Math.abs(Color.green(actual) - Color.green(expected)) < 60 &&
            Math.abs(Color.blue(actual) - Color.blue(expected)) < 60

    @Test
    fun warp_flattensTiltedQuadBackToRectangle() {
        // 문서를 사다리꼴로 비뚤게 찍은 "사진"을 만든다
        val quad = listOf(PointF(250f, 120f), PointF(820f, 180f), PointF(900f, 1050f), PointF(150f, 980f))
        val photo = Bitmap.createBitmap(1100, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(120, 105, 90)) }
        val toPhoto = Matrix().apply {
            setPolyToPoly(
                floatArrayOf(0f, 0f, 600f, 0f, 600f, 800f, 0f, 800f), 0,
                quad.flatMap { listOf(it.x, it.y) }.toFloatArray(), 0, 4,
            )
        }
        Canvas(photo).drawBitmap(markedDocument(), toPhoto, Paint(Paint.FILTER_BITMAP_FLAG))

        val flat = Perspective.warp(photo, quad)

        // 결과 크기는 마주 보는 변 중 긴 쪽을 따른다. 비스듬한 사진에서는 원래 비율(3:4)을 정확히 되살리지 못한다
        // (카메라 정보 없이 변 길이로 추정하는 한계). 대신 네 모서리 표식이 제자리에 와야 한다.
        assertEquals(753, flat.width)
        assertEquals(874, flat.height)
        val inset = 15
        assertTrue("왼쪽 위 빨강", near(flat.getPixel(inset, inset), Color.RED))
        assertTrue("오른쪽 위 초록", near(flat.getPixel(flat.width - inset, inset), Color.GREEN))
        assertTrue("오른쪽 아래 파랑", near(flat.getPixel(flat.width - inset, flat.height - inset), Color.BLUE))
        assertTrue("왼쪽 아래 검정", near(flat.getPixel(inset, flat.height - inset), Color.BLACK))
        assertTrue("가운데는 흰 종이", near(flat.getPixel(flat.width / 2, flat.height / 2), Color.WHITE))
    }

    @Test
    fun warp_capsLongSide() {
        val big = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888)
        val flat = Perspective.warp(big, Perspective.defaultCorners(4000, 3000, inset = 0f), maxLongSide = 2000)
        assertEquals(2000, flat.width)
        assertEquals(1500, flat.height)
    }
}
