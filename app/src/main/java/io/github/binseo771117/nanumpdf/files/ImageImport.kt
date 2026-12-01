// 갤러리 이미지 Uri를 EXIF 방향을 반영해 바로 세우고, 긴 변을 줄인 JPEG 바이트로 바꾸는 도구
package io.github.binseo771117.nanumpdf.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max

object ImageImport {
    /** A4를 약 300dpi로 채우는 크기. 이보다 큰 사진은 줄여서 PDF 용량과 메모리를 아낀다. */
    const val MAX_SIDE_PX = 2480
    private const val JPEG_QUALITY = 85

    fun loadAsJpeg(context: Context, uri: Uri, maxSide: Int = MAX_SIDE_PX): ByteArray {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("이미지가 아닙니다: $uri")

        // 2의 거듭제곱으로 먼저 줄여 디코딩 메모리를 아낀다(최종 크기는 아래에서 맞춘다)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("이미지를 읽을 수 없습니다: $uri")

        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val upright = onWhite(transform(decoded, orientation, maxSide))
        return ByteArrayOutputStream().use { out ->
            upright.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            upright.recycle()
            out.toByteArray()
        }
    }

    /** JPEG에는 투명도가 없어 투명한 부분이 검게 나온다. 투명 이미지(PNG 등)는 흰 종이 위에 합성한다. */
    private fun onWhite(source: Bitmap): Bitmap {
        if (!source.hasAlpha()) return source
        val opaque = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(opaque).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, 0f, 0f, null)
        }
        source.recycle()
        return opaque
    }

    /** EXIF 방향대로 회전·뒤집기하고 긴 변이 [maxSide]를 넘지 않게 줄인다. */
    private fun transform(source: Bitmap, orientation: Int, maxSide: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        val longSide = max(source.width, source.height)
        if (longSide > maxSide) {
            val s = maxSide.toFloat() / longSide
            matrix.postScale(s, s)
        }
        if (matrix.isIdentity) return source
        val result = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (result !== source) source.recycle()
        return result
    }
}
