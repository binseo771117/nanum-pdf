// 텍스트 검색: 결과 상자가 렌더된 글자 위치와 맞는지(회전 쪽 포함), 줄 넘는 결과, ViewModel 결과 이동·편집 시 지우기
package io.github.binseo771117.nanumpdf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.ui.ViewerUiState
import io.github.binseo771117.nanumpdf.ui.ViewerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** 비트맵에서 0..1 상자 안의 어두운 픽셀 수 */
    private fun darkPixelsIn(bitmap: Bitmap, box: RectF): Int {
        var n = 0
        for (y in (box.top * bitmap.height).toInt() until (box.bottom * bitmap.height).toInt().coerceAtMost(bitmap.height)) {
            for (x in (box.left * bitmap.width).toInt() until (box.right * bitmap.width).toInt().coerceAtMost(bitmap.width)) {
                if (Color.red(bitmap.getPixel(x, y)) < 100) n++
            }
        }
        return n
    }

    @Test
    fun boxes_coverTheRenderedText_alsoOnARotatedPage() = runBlocking {
        val file = TestPdfs.textPages(listOf(listOf(Triple(40f, 540f, "FINDME"), Triple(40f, 100f, "other"))))
        val pdf = PdfEditor.open(file)

        val box = pdf.searchBoxes(0, "FINDME").single().single()
        assertTrue("위쪽 왼편: $box", box.top < 0.15f && box.left < 0.3f)
        assertTrue("상자 안에 글자 픽셀", darkPixelsIn(pdf.renderPage(0, 400), box) > 30)

        // 시계 방향 90도: 위쪽 왼편 글자가 오른쪽 위로 간다. 렌더도 검색도 같은 공간이어야 한다.
        pdf.rotatePage(0, 90)
        val turned = pdf.searchBoxes(0, "FINDME").single().single()
        assertTrue("회전 후 오른편: $turned", turned.left > 0.6f && turned.top < 0.4f)
        assertTrue("회전 후에도 상자 안에 글자 픽셀", darkPixelsIn(pdf.renderPage(0, 600), turned) > 30)
        pdf.close()
    }

    @Test
    fun hitAcrossLines_hasABoxPerLine() = runBlocking {
        val file = TestPdfs.textPages(listOf(listOf(Triple(40f, 500f, "alpha hello"), Triple(40f, 470f, "world beta"))))
        val pdf = PdfEditor.open(file)
        val hits = pdf.searchBoxes(0, "hello world")
        pdf.close()
        assertEquals("결과 하나", 1, hits.size)
        assertEquals("줄마다 상자", 2, hits.single().size)
        val (first, second) = hits.single()
        assertTrue("둘째 상자가 아래 줄", second.top > first.top)
    }

    private fun ViewerViewModel.awaitState(predicate: (ViewerUiState) -> Boolean): ViewerUiState =
        runBlocking { withTimeout(10_000) { state.first(predicate) } }

    @Test
    fun viewModel_findsAcrossPages_movesAndClearsOnEdit() {
        val file = TestPdfs.textPages(
            listOf(
                listOf(Triple(40f, 500f, "apple")),
                listOf(Triple(40f, 500f, "apple"), Triple(40f, 200f, "apple pie")),
            ),
        )
        lateinit var vm: ViewerViewModel
        instrumentation.runOnMainSync { vm = ViewerViewModel(instrumentation.targetContext.applicationContext as Application) }
        instrumentation.runOnMainSync { vm.open(Uri.fromFile(file)) }
        vm.awaitState { it.isOpen && !it.busy }

        instrumentation.runOnMainSync { vm.search("apple") }
        val found = vm.awaitState { it.search?.running == false }.search!!
        assertEquals(listOf(0, 1, 1), found.hits.map { it.page })
        assertEquals(0, found.current)

        // 처음에서 이전으로 가면 마지막 결과
        instrumentation.runOnMainSync { vm.moveHit(-1) }
        assertEquals(2, vm.state.value.search!!.current)

        // 없는 말은 결과 0과 안내
        instrumentation.runOnMainSync { vm.search("banana") }
        val none = vm.awaitState { it.search?.running == false && it.search?.query == "banana" }
        assertTrue(none.search!!.hits.isEmpty())
        assertNotNull(none.message)

        // 편집하면 쪽 위치가 바뀌니 결과를 지운다
        instrumentation.runOnMainSync { vm.search("apple") }
        vm.awaitState { it.search?.running == false && it.search?.hits?.size == 3 }
        instrumentation.runOnMainSync { vm.toggleSelection(0); vm.rotateSelected(90) }
        val edited = vm.awaitState { it.renderVersion == 1 && !it.busy }
        assertNull(edited.search)
    }
}
