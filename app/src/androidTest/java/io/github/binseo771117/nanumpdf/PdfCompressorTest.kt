// 압축 저장이 큰 사진을 줄이고, 투명 이미지는 깨뜨리지 않고, 비밀번호를 지키는지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.pdf.ImagesToPdf
import io.github.binseo771117.nanumpdf.pdf.PasswordRequiredException
import io.github.binseo771117.nanumpdf.pdf.PdfCompressor
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class PdfCompressorTest {

    /** 압축이 잘 안 되는 노이즈 사진(고품질 JPEG). 가운데에 큰 빨간 사각형이 있다. */
    private fun noisyPhoto(width: Int, height: Int): ByteArray {
        val random = Random(7)
        val pixels = IntArray(width * height) { Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        Canvas(bitmap).drawRect(
            width * 0.3f, height * 0.3f, width * 0.7f, height * 0.7f,
            Paint().apply { color = Color.RED },
        )
        return ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it); it.toByteArray() }
    }

    private fun widthsInPdf(file: File): List<Int> =
        Regex("/Width (\\d+)").findAll(file.readBytes().toString(Charsets.ISO_8859_1)).map { it.groupValues[1].toInt() }.toList()

    @Test
    fun largePhoto_isDownscaledAndFileShrinks() = runBlocking {
        val source = TestPdfs.tempFile("photo.pdf")
        ImagesToPdf.create(listOf(noisyPhoto(3000, 2000)), source)
        val out = TestPdfs.tempFile("photo-small.pdf")

        val editor = PdfEditor.open(source)
        val result = editor.saveCompressedTo(out, SaveSecurity.Keep)
        editor.close()

        assertEquals(1, result.recompressed)
        assertTrue("파일이 절반 이하로 줄어야 한다: ${source.length()} -> ${out.length()}", out.length() < source.length() / 2)
        assertEquals(listOf(PdfCompressor.MAX_SIDE_PX), widthsInPdf(out))

        val reopened = PdfEditor.open(out)
        val page = reopened.renderPage(0, widthPx = 842)
        val center = page.getPixel(421, 297)
        assertTrue("가운데 빨간 사각형이 남아 있어야 한다", Color.red(center) > 180 && Color.green(center) < 90)
        reopened.close()
    }

    @Test
    fun transparentImage_keepsItsSoftMask() = runBlocking {
        // 왼쪽 절반만 불투명한 PNG. MuPDF가 SMask가 있는 이미지로 넣는다.
        val bitmap = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        for (x in 0 until 600) for (y in 0 until 800) bitmap.setPixel(x, y, Color.BLUE)
        val png = ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it); it.toByteArray() }
        val source = TestPdfs.tempFile("alpha.pdf")
        ImagesToPdf.create(listOf(png), source)
        val out = TestPdfs.tempFile("alpha-small.pdf")

        val editor = PdfEditor.open(source)
        editor.saveCompressedTo(out, SaveSecurity.Keep)
        editor.close()

        assertTrue("SMask가 남아 있어야 한다", "/SMask" in out.readBytes().toString(Charsets.ISO_8859_1))
        val page = PdfEditor.open(out).let { e -> e.renderPage(0, widthPx = 842).also { e.close() } }
        val transparentSide = page.getPixel(700, 297)
        assertTrue("투명한 오른쪽은 흰 종이가 보여야 한다", Color.red(transparentSide) > 240 && Color.blue(transparentSide) > 240)
    }

    @Test
    fun protect_isAppliedToCompressedCopy() = runBlocking {
        val source = TestPdfs.tempFile("photo2.pdf")
        ImagesToPdf.create(listOf(noisyPhoto(2000, 1500)), source)
        val out = TestPdfs.tempFile("photo2-locked.pdf")

        val editor = PdfEditor.open(source)
        editor.saveCompressedTo(out, SaveSecurity.Protect("abcd1234"))
        editor.close()

        assertThrows(PasswordRequiredException::class.java) { runBlocking { PdfEditor.open(out) } }
        PdfEditor.open(out, "abcd1234").close()
    }

    @Test
    fun twelveMegapixelPhoto_isRecompressedWithoutRunningOutOfMemory() = runBlocking {
        // 휴대폰 카메라 수준(4000x3000). 노이즈 행을 반복해 테스트 자체의 메모리 사용을 줄인다.
        val w = 4000
        val h = 3000
        val random = Random(3)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val rows = Array(16) { IntArray(w) { Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) } }
        for (y in 0 until h) bitmap.setPixels(rows[y % rows.size], 0, w, 0, y, w, 1)
        val jpeg = ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it); it.toByteArray() }
        bitmap.recycle()

        val source = TestPdfs.tempFile("12mp.pdf")
        ImagesToPdf.create(listOf(jpeg), source)
        val out = TestPdfs.tempFile("12mp-small.pdf")
        val editor = PdfEditor.open(source)
        val result = editor.saveCompressedTo(out, SaveSecurity.Keep)
        editor.close()

        assertEquals(1, result.recompressed)
        assertEquals(listOf(PdfCompressor.MAX_SIDE_PX), widthsInPdf(out))
        assertTrue("${source.length()} -> ${out.length()}", out.length() < source.length() / 2)
    }

    /**
     * 압축 안 된 이미지 한 장만 있는 PDF를 직접 쓴다. [colorSpace]는 PDF 문법 그대로 넣는다.
     * xref 오프셋은 생략했고 MuPDF가 복구해서 읽는다.
     */
    private fun rawImagePdf(name: String, colorSpace: String, components: Int, sample: ByteArray): File {
        val size = 300
        // 단색은 deflate만으로 충분히 작아져 재압축 대상이 아니다. 노이즈(±20)를 섞어 JPEG가 이기게 한다.
        val random = Random(11)
        val pixels = ByteArray(size * size * components) {
            ((sample[it % components].toInt() and 0xFF) + random.nextInt(-20, 21)).coerceIn(0, 255).toByte()
        }
        val content = "q 500 0 0 500 50 150 cm /Im0 Do Q"
        val out = ByteArrayOutputStream()
        fun line(text: String) = out.write((text + Char(10)).toByteArray(Charsets.ISO_8859_1))
        line("%PDF-1.4")
        line("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj")
        line("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj")
        line("3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Resources << /XObject << /Im0 5 0 R >> >> /Contents 4 0 R >> endobj")
        line("4 0 obj << /Length ${content.length} >> stream")
        line(content)
        line("endstream endobj")
        line("5 0 obj << /Type /XObject /Subtype /Image /Width $size /Height $size /BitsPerComponent 8 /ColorSpace $colorSpace /Length ${pixels.size} >> stream")
        out.write(pixels)
        line("")
        line("endstream endobj")
        line("trailer << /Root 1 0 R >>")
        line("%%EOF")
        return TestPdfs.tempFile(name).apply { writeBytes(out.toByteArray()) }
    }

    private fun compressAndRenderCenter(source: File): Int = runBlocking {
        val out = TestPdfs.tempFile("cs-" + source.name)
        val editor = PdfEditor.open(source)
        val result = editor.saveCompressedTo(out, SaveSecurity.Keep)
        editor.close()
        assertEquals("이미지가 다시 압축돼야 의미 있는 테스트다", 1, result.recompressed)
        val e = PdfEditor.open(out)
        e.renderPage(0, widthPx = 600).getPixel(300, 400).also { e.close() }
    }

    @Test
    fun labImage_keepsItsColourAfterRecompression() {
        // Lab(L=50, a=+60, b=0)은 붉은 계열이다. 3채널이라고 RGB로 읽으면 (128,204,128) 초록이 된다.
        val pdf = rawImagePdf(
            "lab.pdf", "[/Lab << /WhitePoint [0.9505 1 1.089] >>]", 3,
            byteArrayOf(128.toByte(), 204.toByte(), 128.toByte()),
        )
        val c = compressAndRenderCenter(pdf)
        assertTrue("붉은색이어야 한다: ${Integer.toHexString(c)}", Color.red(c) > Color.green(c) + 60)
    }

    @Test
    fun separationImage_keepsItsColourAfterRecompression() {
        // 별색 잉크 농도 100%는 빨강으로 정의했다. 1채널이라고 회색으로 읽으면 흰색이 된다.
        val pdf = rawImagePdf(
            "sep.pdf",
            "[/Separation /Spot /DeviceRGB << /FunctionType 2 /Domain [0 1] /C0 [1 1 1] /C1 [1 0 0] /N 1 >>]",
            1,
            byteArrayOf(235.toByte()), // 노이즈를 더해도 215~255 범위
        )
        val c = compressAndRenderCenter(pdf)
        assertTrue("빨간색이어야 한다: ${Integer.toHexString(c)}", Color.red(c) > 200 && Color.green(c) < 80)
    }
}
