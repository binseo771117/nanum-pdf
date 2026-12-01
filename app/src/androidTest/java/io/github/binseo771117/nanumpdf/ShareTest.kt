// 공유(지금 상태 사본·비밀번호 정책·FileProvider 읽기·공유 창 인텐트)와 다른 앱에서 PDF 받기를 검증
package io.github.binseo771117.nanumpdf

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.files.DocumentFiles
import io.github.binseo771117.nanumpdf.files.SharePdf
import io.github.binseo771117.nanumpdf.pdf.PasswordRequiredException
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import io.github.binseo771117.nanumpdf.ui.ViewerUiState
import io.github.binseo771117.nanumpdf.ui.ViewerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ShareTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun newViewModel(): ViewerViewModel {
        lateinit var vm: ViewerViewModel
        instrumentation.runOnMainSync { vm = ViewerViewModel(context.applicationContext as Application) }
        return vm
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun ViewerViewModel.awaitIdle(predicate: (ViewerUiState) -> Boolean = { true }): ViewerUiState =
        runBlocking { withTimeout(10_000) { state.first { !it.busy && predicate(it) } } }

    private fun ViewerViewModel.shareAndWait(): File {
        onMain { share() }
        val file = awaitIdle { it.shareFile != null }.shareFile!!
        onMain { consumeShare() }
        return file
    }

    private fun pageCount(file: File, password: String? = null): Int = runBlocking {
        val e = PdfEditor.open(file, password)
        try { e.pageCount() } finally { e.close() }
    }

    @Test
    fun share_copyHasUnsavedEdits_originalAndUnsavedFlagStay() {
        val original = TestPdfs.pagesWithDistinctWidths(4, name = "share-original.pdf")
        val before = original.readBytes()
        val vm = newViewModel()
        onMain { vm.open(Uri.fromFile(original)) }
        vm.awaitIdle { it.isOpen }

        onMain { vm.toggleSelection(1) }
        onMain { vm.deleteSelected() }
        vm.awaitIdle { it.pageCount == 3 }
        val shared = vm.shareAndWait()

        assertEquals(vm.state.value.fileName, shared.name)
        assertEquals(3, pageCount(shared))
        assertArrayEquals("원본 파일이 바뀌었다", before, original.readBytes())
        val state = vm.state.value
        assertTrue("공유는 저장이 아니라 편집 표시가 남아야 한다", state.hasEdits)
        assertEquals(3, state.pageCount)
    }

    @Test
    fun share_followsPasswordPolicy() {
        // 암호 문서는 암호가 걸린 채로
        val locked = TestPdfs.tempFile("share-locked.pdf")
        runBlocking {
            val e = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(2))
            e.saveTo(locked, SaveSecurity.Protect("abcd1234"))
            e.close()
        }
        val vm = newViewModel()
        onMain { vm.open(Uri.fromFile(locked)) }
        vm.awaitIdle { it.passwordPrompt != null }
        onMain { vm.submitPassword("abcd1234") }
        vm.awaitIdle { it.isOpen && it.isEncrypted }
        val shared = vm.shareAndWait()
        assertThrows(PasswordRequiredException::class.java) { pageCount(shared) }
        assertEquals(2, pageCount(shared, "abcd1234"))

        // 저장할 때 걸기로 한 비밀번호도 공유 사본에 걸린다
        val plain = newViewModel()
        onMain { plain.open(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(2, name = "share-plain.pdf"))) }
        plain.awaitIdle { it.isOpen }
        onMain { plain.protectOnSave("newpass9") }
        val protectedCopy = plain.shareAndWait()
        assertThrows(PasswordRequiredException::class.java) { pageCount(protectedCopy) }
        assertEquals(2, pageCount(protectedCopy, "newpass9"))
    }

    @Test
    fun chooser_grantsReadOfSharedCopyThroughFileProvider() {
        val file = DocumentFiles.newShareFile(context, "보고서.pdf")
        TestPdfs.pagesWithDistinctWidths(2).copyTo(file, overwrite = true)

        val chooser = SharePdf.chooser(context, file)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("application/pdf", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
        assertEquals("content", uri.scheme)

        // 받는 앱이 하듯 content Uri로 읽으면 같은 내용이 나온다
        val read = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertArrayEquals(file.readBytes(), read)
    }

    @Test
    fun newShareFile_removesPreviousCopyAndCleansName() {
        val first = DocumentFiles.newShareFile(context, "첫번째.pdf").apply { writeText("x") }
        val second = DocumentFiles.newShareFile(context, "a/b:c*?.PDF")
        assertTrue("이전 공유 사본이 남았다", !first.exists())
        assertEquals("a_b_c__.pdf", second.name)
        assertEquals("document.pdf", DocumentFiles.shareFileName("  .pdf"))
        assertEquals("이미지_20261201.pdf", DocumentFiles.shareFileName("이미지_20261201"))
    }

    @Test
    fun receive_appearsInShareMenuForPdf() {
        val query = Intent(Intent.ACTION_SEND).setType("application/pdf")
        val handlers = context.packageManager.queryIntentActivities(query, PackageManager.MATCH_DEFAULT_ONLY)
        assertTrue("공유 메뉴에 이 앱이 없다", handlers.any { it.activityInfo.packageName == context.packageName })
    }

    @Test
    fun receivedUri_acceptsOnlyContentUris() {
        val content = Uri.parse("content://example.provider/doc/1")
        val file = Uri.fromFile(File(context.filesDir, "signature.json"))

        assertEquals(content, SharePdf.receivedUri(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, content)))
        assertEquals(content, SharePdf.receivedUri(Intent(Intent.ACTION_VIEW, content)))
        assertNull("file:// 공유는 받지 않는다", SharePdf.receivedUri(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, file)))
        assertNull(SharePdf.receivedUri(Intent(Intent.ACTION_VIEW, file)))
        assertNull(SharePdf.receivedUri(Intent(Intent.ACTION_SEND)))
        assertNull(SharePdf.receivedUri(Intent(Intent.ACTION_MAIN)))
    }

    @Test
    fun receivedContentUri_opensDocument() {
        val vm = newViewModel() // 만들 때 이전 공유 사본을 지우므로 사본은 그 뒤에 둔다
        val file = DocumentFiles.newShareFile(context, "받은 문서.pdf")
        TestPdfs.pagesWithDistinctWidths(3).copyTo(file, overwrite = true)
        val intent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, SharePdf.uri(context, file))

        onMain { vm.requestOpen(SharePdf.receivedUri(intent)!!) }
        val state = vm.awaitIdle { it.isOpen }

        assertEquals("받은 문서.pdf", state.fileName)
        assertEquals(3, state.pageCount)
        // 공유하면 받는 앱에 같은 문서 이름으로 보인다
        assertEquals("받은 문서.pdf", vm.shareAndWait().name)
    }
}
