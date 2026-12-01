// 편집 되돌리기: 여러 단계 되돌리기, 저장 상태 표시, 암호 문서 스냅샷, 펜 되돌리기, 스냅샷 정리를 실제 MuPDF로 검증
package io.github.binseo771117.nanumpdf

import android.app.Application
import android.graphics.PointF
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.files.DocumentFiles
import io.github.binseo771117.nanumpdf.pdf.PasswordRequiredException
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import io.github.binseo771117.nanumpdf.ui.InkStroke
import io.github.binseo771117.nanumpdf.ui.PEN_COLORS
import io.github.binseo771117.nanumpdf.ui.ViewerUiState
import io.github.binseo771117.nanumpdf.ui.ViewerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class UndoTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun newVm(): ViewerViewModel {
        lateinit var vm: ViewerViewModel
        onMain { vm = ViewerViewModel(app) }
        return vm
    }

    private fun ViewerViewModel.awaitIdle(predicate: (ViewerUiState) -> Boolean = { true }): ViewerUiState =
        runBlocking { withTimeout(15_000) { state.first { !it.busy && predicate(it) } } }

    /** 열린 문서의 쪽별 (너비pt, 회전) — 저장해서 다시 연다. 높이는 모두 500pt. */
    private fun pages(vm: ViewerViewModel, password: String? = null): List<Pair<Int, Int>> {
        val out = TestPdfs.tempFile("undo-check.pdf")
        val hadEdits = vm.state.value.hasEdits
        onMain { vm.saveTo(Uri.fromFile(out)) }
        vm.awaitIdle { it.message?.startsWith("새 파일로") == true }
        onMain { vm.consumeMessage() }
        check(!vm.state.value.hasEdits || !hadEdits)
        return runBlocking {
            val e = PdfEditor.open(out, password)
            val r = (0 until e.pageCount()).map { i ->
                val rot = e.rotation(i)
                val h = e.renderPage(i, widthPx = 100).height.toDouble()
                val w = if (rot % 180 == 0) 50000.0 / h else h * 5
                (w / 100).roundToInt() * 100 to rot
            }
            e.close()
            r
        }
    }

    @Test
    fun undoSteps_restoreEachEarlierState_andClearUnsavedFlagAtTheOpenedState() {
        val vm = newVm()
        onMain { vm.open(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(3, "undo-src.pdf"))) }
        vm.awaitIdle { it.isOpen }
        assertNull(vm.state.value.undoLabel)

        onMain { vm.toggleSelection(0); vm.rotateSelected(90) }
        vm.awaitIdle { it.renderVersion == 1 }
        onMain { vm.clearSelection(); vm.toggleSelection(2); vm.deleteSelected() }
        vm.awaitIdle { it.renderVersion == 2 }
        onMain { vm.toggleSelection(1); vm.moveSelected(-1) }
        val edited = vm.awaitIdle { it.renderVersion == 3 }
        assertEquals("이동", edited.undoLabel)
        assertTrue(edited.hasEdits)

        onMain { vm.undo() }
        assertEquals("삭제", vm.awaitIdle { it.renderVersion == 4 }.undoLabel)
        onMain { vm.undo() }
        val afterTwo = vm.awaitIdle { it.renderVersion == 5 }
        assertEquals(3, afterTwo.pageCount)
        assertEquals("회전", afterTwo.undoLabel)
        onMain { vm.undo() }
        val back = vm.awaitIdle { it.renderVersion == 6 }
        assertNull("더 되돌릴 것이 없다", back.undoLabel)
        assertFalse("연 상태로 돌아왔으니 저장 안 한 편집이 없다", back.hasEdits)
        assertEquals(listOf(200 to 0, 300 to 0, 400 to 0), pages(vm))
    }

    @Test
    fun undoPastASave_marksTheDocumentUnsavedAgain() {
        val vm = newVm()
        onMain { vm.open(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(2, "undo-save.pdf"))) }
        vm.awaitIdle { it.isOpen }
        onMain { vm.toggleSelection(0); vm.rotateSelected(90) }
        vm.awaitIdle { it.renderVersion == 1 }
        assertEquals(listOf(200 to 90, 300 to 0), pages(vm)) // 저장
        assertFalse(vm.state.value.hasEdits)

        onMain { vm.undo() }
        val undone = vm.awaitIdle { it.renderVersion == 2 }
        assertTrue("저장한 상태보다 앞으로 돌아갔으니 저장 안 한 편집", undone.hasEdits)
    }

    @Test
    fun encryptedDocument_snapshotsStayEncrypted_andUndoKeepsThePassword() {
        val locked = TestPdfs.tempFile("undo-locked.pdf")
        runBlocking {
            PdfEditor.open(TestPdfs.pagesWithDistinctWidths(3, "undo-plain.pdf")).apply {
                saveTo(locked, SaveSecurity.Protect("abcd1234"))
                close()
            }
        }
        val vm = newVm()
        onMain { vm.open(Uri.fromFile(locked)) }
        vm.awaitIdle { it.passwordPrompt != null }
        onMain { vm.submitPassword("abcd1234") }
        vm.awaitIdle { it.isOpen }

        onMain { vm.toggleSelection(0); vm.deleteSelected() }
        vm.awaitIdle { it.renderVersion == 1 && it.pageCount == 2 }
        val snapshot = DocumentFiles.undoDir(app).listFiles()!!.single()
        assertThrows("기기에 남는 스냅샷도 암호가 걸려 있어야 한다", PasswordRequiredException::class.java) {
            runBlocking { PdfEditor.open(snapshot) }
        }

        onMain { vm.undo() }
        assertEquals(3, vm.awaitIdle { it.renderVersion == 2 }.pageCount)
        // 되돌린 문서를 저장해도 원래 비밀번호가 그대로다
        val out = TestPdfs.tempFile("undo-locked-out.pdf")
        onMain { vm.saveTo(Uri.fromFile(out)) }
        vm.awaitIdle { it.message?.startsWith("새 파일로") == true }
        assertThrows(PasswordRequiredException::class.java) { runBlocking { PdfEditor.open(out) } }
        runBlocking { PdfEditor.open(out, "abcd1234").apply { assertEquals(3, pageCount()); close() } }
    }

    @Test
    fun penIsUndoable_andOpeningAnotherDocumentClearsSnapshots() {
        val vm = newVm()
        onMain { vm.open(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(1, "undo-pen.pdf"))) }
        vm.awaitIdle { it.isOpen }
        onMain { vm.toggleSelection(0); vm.startAnnotate() }
        vm.awaitIdle { it.annotate != null }
        onMain {
            vm.addStroke(InkStroke(listOf(PointF(0.1f, 0.5f), PointF(0.9f, 0.5f)), PEN_COLORS[0], 0.004f))
            vm.commitAnnotate()
        }
        assertEquals("펜", vm.awaitIdle { it.annotate == null && it.renderVersion == 1 }.undoLabel)
        assertEquals(1, DocumentFiles.undoDir(app).listFiles()!!.size)

        onMain { vm.undo() }
        vm.awaitIdle { it.renderVersion == 2 }
        val out = TestPdfs.tempFile("undo-pen-out.pdf")
        onMain { vm.saveTo(Uri.fromFile(out)) }
        vm.awaitIdle { it.message?.startsWith("새 파일로") == true }
        runBlocking { PdfEditor.open(out).apply { assertEquals("펜이 사라졌다", 0, annotationIds(0).size); close() } }

        // 다른 문서를 열면 이전 문서의 스냅샷(되돌린 뒤 바탕 파일 포함)은 남지 않는다
        onMain { vm.toggleSelection(0); vm.rotateSelected(90) }
        vm.awaitIdle { it.renderVersion == 3 }
        onMain { vm.open(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(2, "undo-other.pdf"))) }
        val other = vm.awaitIdle { it.pageCount == 2 }
        assertNull(other.undoLabel)
        assertEquals(0, DocumentFiles.undoDir(app).listFiles()!!.size)
    }
}
