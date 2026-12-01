// 이미지→PDF 생성(A4 방향·비율, JPEG 무손실 삽입)과 EXIF 방향 보정을 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.files.ImageImport
import io.github.binseo771117.nanumpdf.pdf.ImagesToPdf
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class ImagesToPdfTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun jpeg(width: Int, height: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it); it.toByteArray() }
    }

    @Test
    fun create_putsEachImageOnA4PageMatchingItsOrientation() = runBlocking {
        val out = TestPdfs.tempFile("images.pdf")
        ImagesToPdf.create(listOf(jpeg(400, 300, Color.RED), jpeg(300, 400, Color.BLUE)), out)

        val editor = PdfEditor.open(out)
        assertEquals(2, editor.pageCount())
        val landscape = editor.renderPage(0, widthPx = 842)
        val portrait = editor.renderPage(1, widthPx = 595)
        assertEquals("가로 이미지는 가로 A4", 595, landscape.height)
        assertEquals("세로 이미지는 세로 A4", 842, portrait.height)
        // 4:3 이미지는 가로 A4보다 덜 넓어서 높이를 꽉 채우고 좌우에 흰 여백이 생긴다
        val center = landscape.getPixel(421, 297)
        assertTrue("가운데는 빨간색", Color.red(center) > 200 && Color.green(center) < 60)
        val leftMargin = landscape.getPixel(5, 297)
        assertTrue("왼쪽 여백은 흰색", Color.red(leftMargin) > 240 && Color.green(leftMargin) > 240)
        editor.close()

        val raw = out.readBytes().toString(Charsets.ISO_8859_1)
        assertTrue("JPEG이 재압축 없이 DCTDecode로 들어가야 한다", "/DCTDecode" in raw)
    }

    @Test
    fun loadAsJpeg_appliesExifRotation_andShrinksLongSide() {
        val file = File(context.cacheDir, "exif-test.jpg")
        file.writeBytes(jpeg(4000, 1000, Color.GREEN)) // 가로로 긴 원본
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val bytes = ImageImport.loadAsJpeg(context, Uri.fromFile(file))
        val decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

        assertEquals("90도 회전 후 긴 변은 세로", ImageImport.MAX_SIDE_PX, decoded.height)
        assertEquals(ImageImport.MAX_SIDE_PX / 4, decoded.width)
    }

    @Test
    fun loadAsJpeg_putsTransparentAreasOnWhite() {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888) // 전부 투명
        for (x in 0 until 100) for (y in 0 until 100) bitmap.setPixel(x, y, Color.BLUE) // 왼쪽 절반만 파랑
        val file = File(context.cacheDir, "alpha.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val bytes = ImageImport.loadAsJpeg(context, Uri.fromFile(file))
        val decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

        val transparent = decoded.getPixel(150, 50)
        assertTrue("투명했던 곳은 흰색이어야 한다", Color.red(transparent) > 240 && Color.green(transparent) > 240)
        val blue = decoded.getPixel(50, 50)
        assertTrue("불투명한 곳은 파랑 그대로", Color.blue(blue) > 200 && Color.red(blue) < 60)
    }
}
