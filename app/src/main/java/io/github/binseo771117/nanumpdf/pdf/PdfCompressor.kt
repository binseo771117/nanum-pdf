// PDF 안의 큰 이미지를 줄이고 JPEG로 다시 압축해 파일 크기를 줄이는 압축기 (모든 처리는 기기 안에서)
package io.github.binseo771117.nanumpdf.pdf

import android.graphics.Bitmap
import com.artifex.mupdf.fitz.Buffer
import com.artifex.mupdf.fitz.ColorSpace
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.Pixmap
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object PdfCompressor {
    /** 다시 압축한 이미지의 긴 변 상한. 화면·사무용 인쇄에 충분한 크기다. */
    const val MAX_SIDE_PX = 1600
    private const val JPEG_QUALITY = 70

    /** 이보다 큰 이미지는 풀어서 다루면 메모리가 부족할 수 있어 그대로 둔다. */
    private const val MAX_DECODE_PIXELS = 16_000_000

    /** 새 스트림이 원래보다 이만큼 이상 작아질 때만 바꾼다. */
    private const val MIN_SAVING_RATIO = 0.9

    data class Result(val recompressed: Int, val skipped: Int)

    /**
     * [doc]의 이미지 XObject를 제자리에서 다시 압축한다. MuPDF 스레드에서만 호출한다.
     * 투명도 마스크(SMask/Mask)로 쓰이는 이미지, 1비트 이미지, 알파·색 키가 있는 이미지는
     * JPEG로 바꾸면 깨지므로 건너뛴다.
     */
    fun recompressImages(doc: PDFDocument): Result {
        val maskObjects = collectMaskObjectNumbers(doc)
        var recompressed = 0
        var skipped = 0
        for (num in 1 until doc.countObjects()) {
            if (num in maskObjects) continue
            val obj = doc.newIndirect(num, 0)
            if (!isImageStream(obj)) continue
            val ok = try {
                recompressImage(doc, obj)
            } catch (e: OutOfMemoryError) {
                false // 이 이미지는 너무 커서 다룰 수 없다. 원본 그대로 두고 다음으로 넘어간다
            } catch (e: RuntimeException) {
                false // MuPDF가 풀지 못하는 이미지 형식
            }
            if (ok) recompressed++ else skipped++
        }
        return Result(recompressed, skipped)
    }

    private fun isImageStream(obj: PDFObject): Boolean =
        obj.isStream && obj.get("Subtype").let { it.isName && it.asName() == "Image" }

    /** 다른 이미지의 SMask나 스텐실 Mask로 참조되는 객체 번호들 */
    private fun collectMaskObjectNumbers(doc: PDFDocument): Set<Int> {
        val result = mutableSetOf<Int>()
        for (num in 1 until doc.countObjects()) {
            val obj = doc.newIndirect(num, 0)
            if (!isImageStream(obj)) continue
            for (key in listOf("SMask", "Mask")) {
                val ref = obj.get(key)
                if (ref.isIndirect) result += ref.asIndirect()
            }
        }
        return result
    }

    private fun recompressImage(doc: PDFDocument, obj: PDFObject): Boolean {
        if (obj.get("ImageMask").let { it.isBoolean && it.asBoolean() }) return false
        if (obj.get("Mask").isArray) return false // 색 키 마스킹은 손실 압축과 맞지 않는다
        val smask = obj.get("SMask")
        if (!smask.isNull && !smask.get("Matte").isNull) return false // Matte는 크기가 같아야 한다

        val image = doc.loadImage(obj)
        try {
            if (image.bitsPerComponent == 1 || image.imageMask) return false
            val w = image.width
            val h = image.height
            if (w.toLong() * h > MAX_DECODE_PIXELS || w < 2 || h < 2) return false

            val jpeg = encodeJpeg(image.toPixmap()) ?: return false
            val oldSize = obj.readRawStream().size
            if (jpeg.bytes.size >= oldSize * MIN_SAVING_RATIO) return false

            obj.writeRawStream(Buffer().apply { writeBytes(jpeg.bytes) })
            obj.put("Filter", doc.newName("DCTDecode"))
            obj.put("Width", jpeg.width)
            obj.put("Height", jpeg.height)
            obj.put("BitsPerComponent", 8)
            obj.put("ColorSpace", doc.newName("DeviceRGB"))
            for (key in listOf("DecodeParms", "Decode", "Intent")) obj.delete(key)
            return true
        } finally {
            image.destroy()
        }
    }

    private class Jpeg(val bytes: ByteArray, val width: Int, val height: Int)

    private fun encodeJpeg(source: Pixmap): Jpeg? {
        var pix = source
        try {
            if (pix.alpha) return null
            // 채널 수가 아니라 색 공간 종류로 판단한다. Separation(1채널)·Lab(3채널) 등은 회색·RGB로
            // 그대로 읽으면 색이 틀어지므로 DeviceRGB로 변환한다.
            val cs = pix.colorSpace
            if (cs == null || !(cs.isGray || cs.isRGB) || cs.isIndexed) {
                pix = source.convertToColorSpace(ColorSpace.DeviceRGB, null, null, 0, false)
            }
            val bitmap = toBitmap(pix)
            val longSide = max(bitmap.width, bitmap.height)
            val scaled = if (longSide > MAX_SIDE_PX) {
                val s = MAX_SIDE_PX.toFloat() / longSide
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * s).roundToInt().coerceAtLeast(1),
                    (bitmap.height * s).roundToInt().coerceAtLeast(1),
                    true,
                ).also { bitmap.recycle() }
            } else {
                bitmap
            }
            val bytes = ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
            return Jpeg(bytes, scaled.width, scaled.height).also { scaled.recycle() }
        } finally {
            if (pix !== source) pix.destroy()
            source.destroy()
        }
    }

    /** 회색(1채널) 또는 RGB(3채널) 픽스맵을 ARGB 비트맵으로 바꾼다. 한 줄씩 옮겨 메모리를 아낀다. */
    private fun toBitmap(pix: Pixmap): Bitmap {
        val w = pix.width
        val h = pix.height
        val n = pix.numberOfComponents
        val stride = pix.stride
        val samples = pix.samples
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            var i = y * stride
            for (x in 0 until w) {
                row[x] = if (n == 1) {
                    val g = samples[i].toInt() and 0xFF
                    i += 1
                    (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                } else {
                    val r = samples[i].toInt() and 0xFF
                    val g = samples[i + 1].toInt() and 0xFF
                    val b = samples[i + 2].toInt() and 0xFF
                    i += 3
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            bitmap.setPixels(row, 0, w, 0, y, w, 1)
        }
        return bitmap
    }
}
