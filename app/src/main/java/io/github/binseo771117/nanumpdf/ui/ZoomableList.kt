// 두 손가락으로 확대·축소하는 세로 목록. 손가락을 떼면 실제 폭을 바꿔 다시 그리고 손가락 아래 지점을 그 자리에 둔다.
package io.github.binseo771117.nanumpdf.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** 확대 상한. 3배를 넘으면 페이지 비트맵(폭 2400px 상한)이 흐려지고 메모리도 빠듯하다. */
const val MAX_ZOOM = 3f

@Stable
class ZoomState {
    /** 레이아웃에 반영된 배율. 목록 폭 = 화면 폭 × zoom. */
    var zoom by mutableFloatStateOf(1f)
        internal set

    /** 두 손가락을 대고 있는 동안만 쓰는 임시 배율(그림만 늘린다) */
    internal var gestureScale by mutableFloatStateOf(1f)
    internal var focal by mutableStateOf(Offset.Zero)

    /** 화면 좌표 [focal]을 고정점으로 배율을 [target]으로 바꾸라는 요청. 목록이 받아 스크롤까지 맞춘다. */
    internal var request by mutableStateOf<Pair<Float, Offset>?>(null)

    fun reset() {
        request = 1f to Offset.Zero
    }

    /** [index]번 항목 안의 (x, y)(항목 기준 0..1) 지점이 보이도록 스크롤하라는 요청 */
    internal var revealRequest by mutableStateOf<Reveal?>(null)

    fun reveal(index: Int, x: Float, y: Float) {
        revealRequest = Reveal(index, x, y)
    }

    internal data class Reveal(val index: Int, val x: Float, val y: Float)
}

@Composable
fun ZoomableList(
    itemCount: Int,
    zoomState: ZoomState,
    contentPadding: PaddingValues,
    spacing: Dp,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int) -> Unit,
) {
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier.fillMaxSize()) {
        val viewportW = constraints.maxWidth
        val viewportH = constraints.maxHeight
        val contentW = (viewportW * zoomState.zoom).roundToInt()

        // 배율 확정: 폭이 바뀐 레이아웃이 나온 뒤(가로 스크롤 최대값으로 확인) 손가락 아래 지점이 같은 자리에 오게 스크롤한다
        val request = zoomState.request
        LaunchedEffect(request) {
            val (target, focal) = request ?: return@LaunchedEffect
            // request를 비우면 이 효과가 취소되므로 스크롤은 바깥 scope에서 돌린다
            zoomState.request = null
            val old = zoomState.zoom
            val new = target.coerceIn(1f, MAX_ZOOM)
            val k = new / old
            val firstIndex = listState.firstVisibleItemIndex
            val targetH = (hScroll.value + focal.x) * k - focal.x
            val targetV = (listState.firstVisibleItemScrollOffset + focal.y) * k - focal.y
            zoomState.zoom = new
            zoomState.gestureScale = 1f
            if (new != old) {
                val expectedMax = (viewportW * new).roundToInt() - viewportW
                scope.launch {
                    withTimeoutOrNull(1000) { snapshotFlow { hScroll.maxValue }.first { abs(it - expectedMax) <= 2 } }
                    hScroll.scrollTo(targetH.roundToInt())
                    listState.scrollToItem(firstIndex)
                    listState.scrollBy(targetV)
                }
            }
        }

        // 지점 보이기: 항목으로 간 뒤 그 지점이 화면 위쪽 1/3, 가로 가운데에 오게 한다(확대 중에도)
        val reveal = zoomState.revealRequest
        LaunchedEffect(reveal) {
            val r = reveal ?: return@LaunchedEffect
            zoomState.revealRequest = null
            scope.launch {
                listState.scrollToItem(r.index)
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == r.index } ?: return@launch
                listState.scrollBy(item.size * r.y - viewportH / 3f)
                hScroll.scrollTo((r.x * contentW - viewportW / 2f).roundToInt())
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(zoomState) {
                    detectPinch(
                        onStart = { zoomState.focal = it },
                        onPinch = { change ->
                            val total = (zoomState.zoom * zoomState.gestureScale * change).coerceIn(1f, MAX_ZOOM)
                            zoomState.gestureScale = total / zoomState.zoom
                        },
                        onEnd = { zoomState.request = zoomState.zoom * zoomState.gestureScale to zoomState.focal },
                    )
                }
                .horizontalScroll(hScroll, enabled = zoomState.zoom > 1f),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(spacing),
                modifier = Modifier
                    .width(with(LocalDensity.current) { contentW.toDp() })
                    .fillMaxHeight()
                    .graphicsLayer {
                        val s = zoomState.gestureScale
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(
                            (hScroll.value + zoomState.focal.x) / contentW,
                            zoomState.focal.y / viewportH,
                        )
                    },
            ) {
                items(itemCount) { itemContent(it) }
            }
        }

        if (zoomState.zoom > 1f) {
            FilledTonalButton(
                onClick = zoomState::reset,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) { Text("원래 크기") }
        }
    }
}

/**
 * 두 손가락 확대만 가로챈다. 손가락 하나일 때는 아무것도 소비하지 않아 스크롤·탭이 그대로 동작한다.
 * 두 번째 손가락이 닿으면 그 제스처의 모든 변화를 먼저(Initial 단계) 소비해서, 아래 페이지의 탭(선택)이나
 * 스크롤이 함께 일어나지 않게 한다.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectPinch(
    onStart: (centroid: Offset) -> Unit,
    onPinch: (zoomChange: Float) -> Unit,
    onEnd: () -> Unit,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var pinching = false
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val pressed = event.changes.filter { it.pressed }
        if (pressed.size >= 2) {
            // calculateCentroid는 방금 닿은 손가락을 빼고 계산해 고정점이 한 손가락 위로 치우쳤다
            if (!pinching) onStart(pressed.fold(Offset.Zero) { sum, c -> sum + c.position } / pressed.size.toFloat())
            pinching = true
            onPinch(event.calculateZoom())
        }
        if (pinching) event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
    if (pinching) onEnd()
}
