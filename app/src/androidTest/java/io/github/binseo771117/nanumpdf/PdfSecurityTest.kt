// 비밀번호 걸기·유지·해제·변경 저장과 암호 PDF 열기를 실제 MuPDF로 검증
package io.github.binseo771117.nanumpdf

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.pdf.PasswordRequiredException
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import io.github.binseo771117.nanumpdf.pdf.WrongPasswordException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PdfSecurityTest {

    private fun protectedPdf(password: String, name: String = "locked.pdf"): File = runBlocking {
        val out = TestPdfs.tempFile(name)
        val editor = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(2))
        editor.saveTo(out, SaveSecurity.Protect(password))
        editor.close()
        out
    }

    @Test
    fun protect_requiresPasswordToOpen() = runBlocking {
        val file = protectedPdf("abcd1234")

        assertThrows(PasswordRequiredException::class.java) { runBlocking { PdfEditor.open(file) } }
        assertThrows(WrongPasswordException::class.java) { runBlocking { PdfEditor.open(file, "nope") } }

        val editor = PdfEditor.open(file, "abcd1234")
        assertTrue(editor.isEncrypted)
        assertEquals(2, editor.pageCount())
        editor.close()
    }

    @Test
    fun keep_preservesEncryptionOfProtectedDocument() = runBlocking {
        val editor = PdfEditor.open(protectedPdf("abcd1234"), "abcd1234")
        editor.deletePage(0)
        val out = TestPdfs.tempFile("kept.pdf")
        editor.saveTo(out, SaveSecurity.Keep)
        editor.close()

        assertThrows(PasswordRequiredException::class.java) { runBlocking { PdfEditor.open(out) } }
        val reopened = PdfEditor.open(out, "abcd1234")
        assertEquals(1, reopened.pageCount())
        reopened.close()
    }

    @Test
    fun remove_writesUnencryptedCopy() = runBlocking {
        val editor = PdfEditor.open(protectedPdf("abcd1234"), "abcd1234")
        val out = TestPdfs.tempFile("unlocked.pdf")
        editor.saveTo(out, SaveSecurity.Remove)
        editor.close()

        val reopened = PdfEditor.open(out)
        assertFalse(reopened.isEncrypted)
        assertEquals(2, reopened.pageCount())
        reopened.close()
    }

    @Test
    fun protect_onEncryptedDocument_replacesPassword() = runBlocking {
        val editor = PdfEditor.open(protectedPdf("oldpass1"), "oldpass1")
        val out = TestPdfs.tempFile("changed.pdf")
        editor.saveTo(out, SaveSecurity.Protect("newpass2"))
        editor.close()

        assertThrows(WrongPasswordException::class.java) { runBlocking { PdfEditor.open(out, "oldpass1") } }
        PdfEditor.open(out, "newpass2").close()
    }

    /** [file]이 비밀번호를 요구하는지와, [password]로(또는 없이) 열어 렌더할 수 있는지 확인한다. */
    private fun assertLocked(file: File, password: String) = runBlocking {
        assertThrows("${file.name}은 비밀번호가 필요해야 한다", PasswordRequiredException::class.java) {
            runBlocking { PdfEditor.open(file) }
        }
        val e = PdfEditor.open(file, password)
        e.renderPage(0, widthPx = 100)
        e.close()
    }

    private fun assertUnlocked(file: File) = runBlocking {
        val e = PdfEditor.open(file)
        assertFalse("${file.name}은 암호가 없어야 한다", e.isEncrypted)
        e.renderPage(0, widthPx = 100)
        e.close()
    }

    // 앱은 열린 문서 하나를 여러 번 저장한다. 앞선 저장 옵션이 문서 상태를 바꾸면 뒤의 "유지" 저장이 틀어진다.

    @Test
    fun encrypted_compressThenKeep_bothStayLocked() = runBlocking {
        val editor = PdfEditor.open(protectedPdf("abcd1234"), "abcd1234")
        val compressed = TestPdfs.tempFile("seq1-compressed.pdf")
        val kept = TestPdfs.tempFile("seq1-kept.pdf")
        editor.saveCompressedTo(compressed, SaveSecurity.Protect("abcd1234"))
        editor.saveTo(kept, SaveSecurity.Keep)
        editor.close()
        assertLocked(compressed, "abcd1234")
        assertLocked(kept, "abcd1234")
    }

    @Test
    fun encrypted_removeThenKeep_secondStaysLocked() = runBlocking {
        val editor = PdfEditor.open(protectedPdf("abcd1234"), "abcd1234")
        val removed = TestPdfs.tempFile("seq2-removed.pdf")
        val kept = TestPdfs.tempFile("seq2-kept.pdf")
        editor.saveTo(removed, SaveSecurity.Remove)
        editor.saveTo(kept, SaveSecurity.Keep)
        editor.close()
        assertUnlocked(removed)
        assertLocked(kept, "abcd1234")
    }

    @Test
    fun unencrypted_protectThenKeep_secondStaysUnlocked() = runBlocking {
        val editor = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(2))
        val locked = TestPdfs.tempFile("seq3-locked.pdf")
        val kept = TestPdfs.tempFile("seq3-kept.pdf")
        editor.saveTo(locked, SaveSecurity.Protect("abcd1234"))
        editor.saveTo(kept, SaveSecurity.Keep)
        editor.close()
        assertLocked(locked, "abcd1234")
        assertUnlocked(kept)
    }

    @Test
    fun encrypted_extractAndCompressWithKeep_stayLocked_andImagesStillDecode() = runBlocking {
        // 사진이 든 암호 문서. 압축이 스트림을 바꿔 써도 암호화된 채로 올바르게 읽혀야 한다.
        val photo = TestPdfs.tempFile("enc-photo-src.pdf")
        val bitmap = android.graphics.Bitmap.createBitmap(2400, 1800, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        val jpeg = java.io.ByteArrayOutputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 100, it); it.toByteArray()
        }
        io.github.binseo771117.nanumpdf.pdf.ImagesToPdf.create(listOf(jpeg, jpeg), photo)
        val locked = TestPdfs.tempFile("enc-photo.pdf")
        PdfEditor.open(photo).let { it.saveTo(locked, SaveSecurity.Protect("abcd1234")); it.close() }

        val editor = PdfEditor.open(locked, "abcd1234")
        val extracted = TestPdfs.tempFile("enc-extract.pdf")
        val compressed = TestPdfs.tempFile("enc-compress.pdf")
        editor.extractPagesTo(listOf(1), extracted, SaveSecurity.Keep)
        val result = editor.saveCompressedTo(compressed, SaveSecurity.Keep)
        editor.close()

        assertLocked(extracted, "abcd1234")
        assertLocked(compressed, "abcd1234")
        assertTrue("사진이 다시 압축돼야 한다", result.recompressed >= 1)
        val page = PdfEditor.open(compressed, "abcd1234").let { e -> e.renderPage(0, widthPx = 842).also { e.close() } }
        val center = page.getPixel(421, 297)
        assertTrue("압축 후에도 사진이 제대로 보여야 한다", android.graphics.Color.red(center) > 200 && android.graphics.Color.green(center) < 60)
        assertEquals(1, PdfEditor.open(extracted, "abcd1234").let { e -> e.pageCount().also { e.close() } })
    }
}
