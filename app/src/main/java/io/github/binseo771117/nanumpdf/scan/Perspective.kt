// 사진 속 문서의 네 모서리를 직사각형으로 펴는 원근 보정
package io.github.binseo771117.nanumpdf.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object Perspective {
    /** 결과 이미지 긴 변 상한. A4를 약 360dpi로 담는 크기라 OCR에 충분하고 메모리를 아낀다. */
    const val MAX_LONG_SIDE = 3000

    /**
     * [corners]가 가리키는 사각형(왼쪽 위, 오른쪽 위, 오른쪽 아래, 왼쪽 아래 순서, [source] 픽셀 좌표)을
     * 직사각형 이미지로 편다. 결과 크기는 마주 보는 변 중 긴 쪽 길이를 따른다.
     */
    fun warp(source: Bitmap, corners: List<PointF>, maxLongSide: Int = MAX_LONG_SIDE): Bitmap {
        require(corners.size == 4) { "모서리는 4개여야 합니다" }
        val (tl, tr, br, bl) = corners
        val width = max(dist(tl, tr), dist(bl, br))
        val height = max(dist(tl, bl), dist(tr, br))
        val scale = min(1f, maxLongSide / max(width, height))
        val outW = (width * scale).roundToInt().coerceAtLeast(1)
        val outH = (height * scale).roundToInt().coerceAtLeast(1)

        val src = floatArrayOf(tl.x, tl.y, tr.x, tr.y, br.x, br.y, bl.x, bl.y)
        val dst = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
        val matrix = Matrix()
        check(matrix.setPolyToPoly(src, 0, dst, 0, 4)) { "모서리가 사각형을 이루지 않습니다" }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return out
    }

    /** 모서리를 아직 고르지 않았을 때 쓰는 기본값: 가장자리에서 조금 들어온 사각형. */
    fun defaultCorners(width: Int, height: Int, inset: Float = 0.04f): List<PointF> {
        val dx = width * inset
        val dy = height * inset
        return listOf(
            PointF(dx, dy), PointF(width - dx, dy), PointF(width - dx, height - dy), PointF(dx, height - dy),
        )
    }

    private fun dist(a: PointF, b: PointF) = hypot(a.x - b.x, a.y - b.y)
}
