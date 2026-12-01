// 펜 쓰기 흐름: 화면에서 그린 획이 0..1 좌표로 들어오는지, ViewModel이 획을 잉크 주석으로 넣고 이번에 넣은 것만 지우는지 검증
package io.github.binseo771117.nanumpdf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.ui.AnnotateScreen
import io.github.binseo771117.nanumpdf.ui.AnnotateState
import io.github.binseo771117.nanumpdf.ui.InkStroke
import io.github.binseo771117.nanumpdf.ui.PEN_COLORS
import io.github.binseo771117.nanumpdf.ui.PEN_THICK
import io.github.binseo771117.nanumpdf.ui.ViewerUiState
import io.github.binseo771117.nanumpdf.ui.ViewerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnnotateFlowTest {

    @get:Rule
    val rule = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun swipeOnPage_becomesNormalizedStroke_andToolsReportPen() {
        val strokes = mutableListOf<InkStroke>()
        var pen: Pair<Int, Float>? = null
        // 400x400 상자에 200x400 쪽: 가로로 가운데 맞춰 x 100..300에 그려진다
        val page = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        rule.setContent {
            Box(Modifier.size(400.dp, 700.dp)) {
                AnnotateScreen(
                    state = AnnotateState(page = 0),
                    renderVersion = 0,
                    busy = false,
                    render = { _, _ -> page },
                    onStroke = { strokes += it },
                    onUndo = {},
                    onPen = { c, w -> pen = c to w },
                    onRemoveSessionInk = {},
                    onCancel = {},
                    onDone = {},
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("drawing")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("drawing").performTouchInput {
            // 그림 영역 가운데를 지나는 가로선: 화면 가로 25%~75%
            val y = height / 2f
            down(Offset(width * 0.25f, y))
            moveTo(Offset(width * 0.5f, y))
            moveTo(Offset(width * 0.75f, y))
            up()
        }
        rule.waitForIdle()
        val stroke = strokes.single()
        assertEquals(PEN_COLORS.first(), stroke.color)
        assertTrue("점이 여러 개", stroke.points.size >= 3)
        assertEquals("세로 가운데", 0.5f, stroke.points.first().y, 0.03f)
        // 쪽이 가운데 맞춰 그려지므로 화면 50% 지점은 쪽 가로 가운데다
        assertEquals("가로 가운데 지점", 0.5f, stroke.points[1].x, 0.03f)

        rule.onNodeWithTag("color2").performClick()
        assertEquals(PEN_COLORS[2], pen!!.first)
        rule.onNodeWithText("굵게").performClick()
        assertEquals(PEN_THICK, pen!!.second)
    }

    private fun ViewerViewModel.awaitIdle(predicate: (ViewerUiState) -> Boolean): ViewerUiState =
        runBlocking { withTimeout(10_000) { state.first { !it.busy && predicate(it) } } }

    @Test
    fun viewModel_commitsStrokesAsInk_andRemovesOnlySessionInk() {
        lateinit var vm: ViewerViewModel
        instrumentation.runOnMainSync { vm = ViewerViewModel(instrumentation.targetContext.applicationContext as Application) }
        instrumentation.runOnMainSync { vm.open(Uri.fromFile(TestPdfs.pagesWithDistinctWidths(2, "annot.pdf"))) }
        vm.awaitIdle { it.isOpen }

        instrumentation.runOnMainSync { vm.toggleSelection(1); vm.startAnnotate() }
        assertEquals(1, vm.awaitIdle { it.annotate != null }.annotate!!.page)
        val line = listOf(PointF(0.1f, 0.5f), PointF(0.9f, 0.5f))
        instrumentation.runOnMainSync {
            vm.addStroke(InkStroke(line, PEN_COLORS[0], 0.004f))
            vm.addStroke(InkStroke(line, PEN_COLORS[2], 0.004f))
            vm.addStroke(InkStroke(line, PEN_COLORS[2], 0.004f))
            vm.undoStroke()
        }
        assertEquals(2, vm.state.value.annotate!!.strokes.size)
        // 완료 전 획만 있어도(편집 표시 없음) 다른 앱에서 온 PDF는 확인을 기다린다
        assertTrue(!vm.state.value.hasEdits)
        val incoming = Uri.fromFile(TestPdfs.pagesWithDistinctWidths(1, "annot-incoming.pdf"))
        instrumentation.runOnMainSync { vm.requestOpen(incoming) }
        assertEquals(incoming, vm.state.value.pendingOpen)
        instrumentation.runOnMainSync { vm.cancelPendingOpen() }
        instrumentation.runOnMainSync { vm.commitAnnotate() }
        val done = vm.awaitIdle { it.annotate == null && it.renderVersion == 1 }
        assertTrue(done.hasEdits)

        // 저장해서 확인: 색이 둘이라 잉크 주석 2개
        val out = TestPdfs.tempFile("annot-out.pdf")
        instrumentation.runOnMainSync { vm.saveTo(Uri.fromFile(out)) }
        vm.awaitIdle { !it.hasEdits }
        runBlocking { PdfEditor.open(out).apply { assertEquals(2, annotationIds(1).size); close() } }

        // 다시 열면 이번에 넣은 개수가 보이고, 지우면 사라진다
        instrumentation.runOnMainSync { vm.startAnnotate() }
        assertEquals(2, vm.awaitIdle { it.annotate != null }.annotate!!.sessionInk)
        instrumentation.runOnMainSync { vm.removeSessionInk() }
        vm.awaitIdle { it.annotate?.sessionInk == 0 }
        instrumentation.runOnMainSync { vm.cancelAnnotate() }
        val out2 = TestPdfs.tempFile("annot-out2.pdf")
        instrumentation.runOnMainSync { vm.saveTo(Uri.fromFile(out2)) }
        assertNull(vm.awaitIdle { !it.hasEdits }.annotate)
        runBlocking { PdfEditor.open(out2).apply { assertEquals(0, annotationIds(1).size); close() } }
    }
}
