// 페이지 사진 파일을 작게 읽어 모서리 자동 검출(CornerDetector)에 넘기는 Android 쪽 연결
package io.github.binseo771117.nanumpdf.scan

import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.max

object AutoCorners {

    /** 검출은 긴 변 400px에서 하므로 800px 이상이 되는 가장 작은 크기로만 읽는다(메모리·시간 절약). */
    private const val DECODE_MIN_SIDE = 800

    /** [file]의 문서 모서리. 못 찾으면 null. 파일은 이미 EXIF 방향대로 바로 선 JPEG여야 한다. */
    fun detect(file: File): List<NormPoint>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= DECODE_MIN_SIDE) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val (w, h) = bitmap.width to bitmap.height
        bitmap.recycle()
        return CornerDetector.detectArgb(pixels, w, h)
    }
}
