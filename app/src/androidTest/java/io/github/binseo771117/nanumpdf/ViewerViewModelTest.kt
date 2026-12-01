// ViewerViewModel의 다중 선택 편집과 빠른 연속 탭 방지를 실제 MuPDF로 검증
package io.github.binseo771117.nanumpdf

import android.app.Application
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.pdf.PasswordRequiredException
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import io.github.binseo771117.nanumpdf.ui.ViewerUiState
import io.github.binseo771117.nanumpdf.ui.ViewerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class ViewerViewModelTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun newViewModel(): ViewerViewModel {
        lateinit var vm: ViewerViewModel
        instrumentation.runOnMainSync {
            vm = ViewerViewModel(instrumentation.targetContext.applicationContext as Application)
        }
        return vm
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun ViewerViewModel.awaitIdle(predicate: (ViewerUiState) -> Boolean = { true }): ViewerUiState =
        runBlocking { withTimeout(10_000) { state.first { !it.busy && predicate(it) } } }

    private fun openedViewModel(pages: Int): ViewerViewModel {
        val vm = newViewModel()
        onMain { vm.open(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(pages))) }
        vm.awaitIdle { it.isOpen }
        return vm
    }

    /** 저장된 PDF의 각 페이지 (너비pt, 회전) 목록. 높이는 모두 500pt. */
    private fun savedPages(vm: ViewerViewModel): List<Pair<Int, Int>> {
        val out = TestPdfs.tempFile("vm-out.pdf")
        val version = vm.state.value.renderVersion
        onMain { vm.saveTo(Uri.fromFile(out)) }
        vm.awaitIdle { it.renderVersion == version && !it.hasEdits }
        return runBlocking {
            val editor = PdfEditor.open(out)
            val result = (0 until editor.pageCount()).map { i ->
                val rotation = editor.rotation(i)
                val h = editor.renderPage(i, widthPx = 100).height.toDouble()
                // 폭 100px로 그렸을 때: 회전 없음이면 h = 100*500/w, 90/270도면 가로·세로가 바뀌어 h = 100*w/500
                val width = if (rotation % 180 == 0) 50000.0 / h else h * 5
                (width / 100).roundToInt() * 100 to rotation
            }
            editor.close()
            result
        }
    }

    @Test
    fun multiSelectRotateAndDelete_applyToEverySelectedPage() {
        val vm = openedViewModel(4) // 너비 200, 300, 400, 500

        onMain { vm.toggleSelection(0); vm.toggleSelection(2) }
        onMain { vm.rotateSelected(90) }
        vm.awaitIdle { it.renderVersion == 1 }

        onMain { vm.clearSelection(); vm.toggleSelection(1); vm.toggleSelection(3) }
        onMain { vm.deleteSelected() }
        val state = vm.awaitIdle { it.renderVersion == 2 }

        assertEquals(2, state.pageCount)
        assertEquals(emptySet<Int>(), state.selectedPages)
        assertEquals(listOf(200 to 90, 400 to 90), savedPages(vm))
    }

    @Test
    fun doubleTapOnDelete_deletesOnlyOnce() {
        val vm = openedViewModel(4)

        onMain { vm.toggleSelection(1) }
        // 첫 삭제가 끝나기 전에 두 번째 탭이 들어오는 상황
        onMain {
            vm.deleteSelected()
            vm.deleteSelected()
        }
        val state = vm.awaitIdle { it.renderVersion >= 1 }

        assertEquals(3, state.pageCount)
        assertEquals(listOf(200 to 0, 400 to 0, 500 to 0), savedPages(vm))
    }

    @Test
    fun doubleTapOnMove_movesOnlyOnePosition() {
        val vm = openedViewModel(3)

        onMain { vm.toggleSelection(0) }
        onMain {
            vm.moveSelected(1)
            vm.moveSelected(1)
        }
        val state = vm.awaitIdle { it.renderVersion >= 1 }

        assertEquals(setOf(1), state.selectedPages)
        assertEquals(listOf(300 to 0, 200 to 0, 400 to 0), savedPages(vm))
    }

    @Test
    fun openFromOtherApp_waitsForConfirmationOnlyWhenThereAreUnsavedEdits() {
        val vm = openedViewModel(4)
        val other = Uri.fromFile(TestPdfs.pagesWithDistinctWidths(2))

        onMain { vm.toggleSelection(0); vm.rotateSelected(90) }
        vm.awaitIdle { it.hasEdits }

        // 편집이 있으면 열지 않고 묻는다. 취소하면 그대로다.
        onMain { vm.requestOpen(other) }
        assertEquals(other, vm.state.value.pendingOpen)
        assertEquals(4, vm.state.value.pageCount)
        onMain { vm.cancelPendingOpen() }
        assertEquals(null, vm.state.value.pendingOpen)
        assertEquals(4, vm.awaitIdle().pageCount)

        // 확인하면 연다
        onMain { vm.requestOpen(other); vm.confirmPendingOpen() }
        val opened = vm.awaitIdle { it.pageCount == 2 }
        assertEquals(null, opened.pendingOpen)
        assertEquals(false, opened.hasEdits)

        // 편집이 없으면 묻지 않고 바로 연다
        onMain { vm.requestOpen(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(3))) }
        assertEquals(null, vm.state.value.pendingOpen)
        assertEquals(3, vm.awaitIdle { it.pageCount == 3 }.pageCount)
    }

    @Test
    fun protectedDocument_extractAndCompressOutputsKeepItsPassword() {
        val locked = TestPdfs.tempFile("vm-locked.pdf")
        runBlocking {
            val e = PdfEditor.open(TestPdfs.pagesWithDistinctWidths(3))
            e.saveTo(locked, SaveSecurity.Protect("abcd1234"))
            e.close()
        }
        val vm = newViewModel()
        onMain { vm.open(Uri.fromFile(locked)) }
        vm.awaitIdle { it.passwordPrompt != null }
        onMain { vm.submitPassword("abcd1234") }
        vm.awaitIdle { it.isOpen && it.isEncrypted }

        val extracted = TestPdfs.tempFile("vm-extracted.pdf")
        onMain { vm.toggleSelection(0); vm.extractSelectedTo(Uri.fromFile(extracted)) }
        vm.awaitIdle { it.message != null }
        onMain { vm.consumeMessage() }

        val compressed = TestPdfs.tempFile("vm-compressed.pdf")
        onMain { vm.compressTo(Uri.fromFile(compressed)) }
        vm.awaitIdle { it.message != null }

        for (file in listOf(extracted, compressed)) {
            assertThrows("${file.name}은 비밀번호가 필요해야 한다", PasswordRequiredException::class.java) {
                runBlocking { PdfEditor.open(file) }
            }
            runBlocking { PdfEditor.open(file, "abcd1234").close() }
        }
    }
}
