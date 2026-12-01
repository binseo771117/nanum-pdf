// 글자 층 넣기 흐름: 그림만 있는 PDF가 검색 가능해지고, 되돌리면 원래대로, 바로 취소해도 문서가 깨지지 않는지 검증
package io.github.binseo771117.nanumpdf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.pdf.ImagesToPdf
import io.github.binseo771117.nanumpdf.ui.ViewerUiState
import io.github.binseo771117.nanumpdf.ui.ViewerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class TextLayerFlowTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun ViewerViewModel.await(timeout: Long = 120_000, predicate: (ViewerUiState) -> Boolean): ViewerUiState =
        runBlocking { withTimeout(timeout) { state.first(predicate) } }

    /** 한글 두 줄을 그린 사진 쪽 [pages]개로 만든, 글자 층이 없는 PDF */
    private fun imageOnlyPdf(pages: Int): Uri {
        val jpegs = (0 until pages).map { i ->
            val bitmap = Bitmap.createBitmap(1654, 2339, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 44f }
            Canvas(bitmap).apply {
                drawText("민원 창구 운영 시간이 변경됩니다 ${i + 1}", 160f, 300f, paint)
                drawText("수수료는 50,000원입니다", 160f, 380f, paint)
            }
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        }
        val file = TestPdfs.tempFile("flow-scan.pdf")
        runBlocking { ImagesToPdf.create(jpegs, file) }
        return Uri.fromFile(file)
    }

    private fun newVm(uri: Uri): ViewerViewModel {
        lateinit var vm: ViewerViewModel
        onMain { vm = ViewerViewModel(app) }
        onMain { vm.open(uri) }
        vm.await(10_000) { it.isOpen && !it.busy }
        return vm
    }

    @Test
    fun imageOnlyPdf_becomesSearchable_andUndoRemovesTheLayer() {
        val vm = newVm(imageOnlyPdf(2))
        onMain { vm.addTextLayer() }
        val done = vm.await { !it.busy && it.message != null }
        assertNull(done.ocrProgress)
        assertTrue("완료 안내: ${done.message}", done.message!!.startsWith("2쪽에 글자 층"))
        assertEquals("글자 인식", done.undoLabel)
        assertTrue(done.hasEdits)

        onMain { vm.consumeMessage(); vm.search("수수료") }
        assertEquals(listOf(0, 1), vm.await(10_000) { it.search?.running == false }.search!!.hits.map { it.page })

        // 앱처럼 저장한 파일에도 글자 층이 남아야 한다(스냅샷 저장 뒤 만든 객체가 사라지지 않는지)
        val saved = TestPdfs.tempFile("flow-saved.pdf")
        onMain { vm.saveTo(Uri.fromFile(saved)) }
        vm.await(10_000) { !it.busy && it.message?.startsWith("새 파일로") == true }
        runBlocking {
            val e = io.github.binseo771117.nanumpdf.pdf.PdfEditor.open(saved)
            val text = e.pageText(0) + e.pageText(1)
            e.close()
            assertTrue("저장한 파일 글자: $text", text.count { it == '수' } >= 4)
        }

        // 다시 돌리면 이미 글자가 있어 할 일이 없다
        onMain { vm.closeSearch(); vm.addTextLayer() }
        assertEquals("모든 쪽에 이미 글자가 있어요.", vm.await { !it.busy && it.message != null }.message)

        // 되돌리면 글자 층이 없는 원래 문서다
        onMain { vm.consumeMessage(); vm.undo() }
        vm.await(10_000) { !it.busy && it.message?.startsWith("되돌렸어요") == true }
        onMain { vm.consumeMessage(); vm.search("수수료") }
        assertTrue(vm.await(10_000) { it.search?.running == false }.search!!.hits.isEmpty())
    }

    @Test
    fun cancellingRightAway_leavesAConsistentDocument() {
        val vm = newVm(imageOnlyPdf(3))
        onMain { vm.addTextLayer(); vm.cancelTextLayer() }
        val stopped = vm.await { !it.busy && it.message != null }
        assertNull(stopped.ocrProgress)
        assertTrue("멈춤 안내: ${stopped.message}", stopped.message!!.contains("멈췄어요") || stopped.message!!.startsWith("3쪽"))
        assertEquals(3, stopped.pageCount)
        // 아무 쪽도 못 끝냈으면 되돌리기 항목도 남기지 않는다
        if (stopped.message!!.startsWith("0쪽")) assertNull(stopped.undoLabel)
    }
}
