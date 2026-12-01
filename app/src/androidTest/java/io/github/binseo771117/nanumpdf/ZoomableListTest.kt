// 확대 목록: 두 손가락 확대 후 폭·손가락 아래 지점 유지, 확대 중 탭(선택)이 일어나지 않음, 원래 크기 버튼을 검증
package io.github.binseo771117.nanumpdf

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.ui.ZoomState
import io.github.binseo771117.nanumpdf.ui.ZoomableList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZoomableListTest {

    @get:Rule
    val rule = createComposeRule()

    private val zoom = ZoomState()
    private var clicks = 0

    private fun setUp() = rule.setContent {
        Box(Modifier.size(300.dp, 500.dp).testTag("root")) {
            ZoomableList(itemCount = 5, zoomState = zoom, contentPadding = PaddingValues(0.dp), spacing = 0.dp) { i ->
                Box(Modifier.fillMaxWidth().aspectRatio(0.75f).testTag("item$i").clickable { clicks++ })
            }
        }
    }

    /** (x, y)dp를 중심으로 두 손가락 간격을 [from]에서 [to]로 바꾼다. */
    private fun pinchAt(x: Float, y: Float, from: Float, to: Float) {
        rule.onNodeWithTag("root").performTouchInput {
            val c = Offset(x.dp.toPx(), y.dp.toPx())
            val a = Offset(from.dp.toPx() / 2, 0f)
            val b = Offset(to.dp.toPx() / 2, 0f)
            pinch(c - a, c - b, c + a, c + b, durationMillis = 400)
        }
        rule.waitForIdle()
    }

    private fun assertDp(message: String, expected: Float, actual: Dp, tolerance: Float = 12f) =
        assertEquals(message, expected, actual.value, tolerance)

    @Test
    fun pinchOut_widensPages_keepsPointUnderFingers_andDoesNotClick() {
        setUp()
        // 첫 쪽 안의 (200, 150)dp 지점을 두 배로 확대
        pinchAt(200f, 150f, from = 40f, to = 80f)

        // 테스트 입력은 마지막 이동 한 번이 배율에 덜 반영돼 2배보다 조금 작게 나온다(약 1.9)
        val z = zoom.zoom
        assertEquals("배율", 2f, z, 0.15f)
        val bounds = rule.onNodeWithTag("item0").getUnclippedBoundsInRoot()
        assertDp("폭", 300f * z, bounds.right - bounds.left, 2f)
        // 확대 전 (200, 150)에 있던 내용은 확대 후 페이지 안 (200z, 150z)가 되고, 여전히 화면 (200, 150)에 있어야 한다
        assertDp("가로 위치 유지", 200f - 200f * z, bounds.left, 3f)
        assertDp("세로 위치 유지", 150f - 150f * z, bounds.top, 3f)
        assertEquals("두 손가락 제스처는 페이지 탭이 아니다", 0, clicks)

        // 확대 뒤에도 한 손가락 탭은 그대로 동작한다
        rule.onNodeWithTag("item0").performClick()
        assertEquals(1, clicks)
    }

    /** 검색 결과로 이동: 확대한 채로도 항목 안의 지점이 가로 가운데, 세로 위 1/3에 와야 한다 */
    @Test
    fun reveal_bringsPointIntoView_whileZoomed() {
        setUp()
        pinchAt(150f, 250f, from = 40f, to = 80f)
        val z = zoom.zoom
        assertEquals(2f, z, 0.15f)

        rule.runOnIdle { zoom.reveal(3, 0.6f, 0.5f) }
        rule.waitForIdle()
        val b = rule.onNodeWithTag("item3").getUnclippedBoundsInRoot()
        val x = b.left.value + 0.6f * (b.right - b.left).value
        val y = b.top.value + 0.5f * (b.bottom - b.top).value
        assertEquals("배율 유지", z, zoom.zoom, 0.001f)
        assertEquals("가로 가운데", 150f, x, 12f)
        assertEquals("세로 위 1/3", 500f / 3f, y, 12f)
    }

    @Test
    fun zoomIsClamped_andResetButtonRestoresFitWidth() {
        setUp()
        rule.onNodeWithText("원래 크기").assertDoesNotExist()
        pinchAt(150f, 250f, from = 30f, to = 200f)
        assertEquals("상한 3배", 3f, zoom.zoom, 0.01f)

        rule.onNodeWithText("원래 크기").performClick()
        rule.waitForIdle()
        assertEquals(1f, zoom.zoom, 0.001f)
        val bounds = rule.onNodeWithTag("item0").getUnclippedBoundsInRoot()
        assertDp("폭", 300f, bounds.right - bounds.left, 1f)

        // 1배보다 작게는 줄어들지 않는다
        pinchAt(150f, 250f, from = 120f, to = 40f)
        assertEquals(1f, zoom.zoom, 0.001f)
    }
}
