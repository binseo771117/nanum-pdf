// 한 쪽에 손가락으로 펜 획을 그리는 화면: 색·굵기 고르기, 획 되돌리기, 서명 넣기, 이번에 넣은 펜 지우기, 완료
package io.github.binseo771117.nanumpdf.ui

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.binseo771117.nanumpdf.scan.FitMapping
import io.github.binseo771117.nanumpdf.scan.NormPoint
import io.github.binseo771117.nanumpdf.sign.Signature

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotateScreen(
    state: AnnotateState,
    renderVersion: Int,
    busy: Boolean,
    render: suspend (Int, Int) -> Bitmap?,
    onStroke: (InkStroke) -> Unit,
    onUndo: () -> Unit,
    onPen: (color: Int, width: Float) -> Unit,
    onRemoveSessionInk: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    onSaveSignature: (Signature) -> Unit = {},
    onDeleteSignature: () -> Unit = {},
) {
    var confirmCancel by remember { mutableStateOf(false) }
    var showPad by remember { mutableStateOf(false) }
    var placement by remember { mutableStateOf<SignaturePlacement?>(null) }
    var mapping by remember { mutableStateOf<FitMapping?>(null) }
    if (showPad) {
        SignaturePadDialog(
            saved = state.savedSignature,
            color = state.color,
            onUse = { signature, save ->
                showPad = false
                if (save) onSaveSignature(signature)
                placement = SignaturePlacement(signature)
            },
            onDeleteSaved = onDeleteSignature,
            onDismiss = { showPad = false },
        )
    }
    val cancel = { if (state.strokes.isNotEmpty()) confirmCancel = true else onCancel() }
    BackHandler(onBack = cancel)
    if (confirmCancel) {
        DiscardEditsDialog(
            onDiscard = {
                confirmCancel = false
                onCancel()
            },
            onDismiss = { confirmCancel = false },
            title = "그린 내용을 버릴까요?",
            text = "완료를 누르지 않은 획은 문서에 들어가지 않아요.",
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${state.page + 1}쪽에 쓰기") },
                navigationIcon = {
                    IconButton(onClick = cancel) { Icon(Icons.Filled.Close, contentDescription = "그만두기") }
                },
                actions = {
                    IconButton(onClick = onUndo, enabled = state.strokes.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "획 되돌리기")
                    }
                    TextButton(onClick = onDone, enabled = state.strokes.isNotEmpty() && !busy) { Text("완료") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // 화면 가장자리에서 시작하는 획이 시스템 뒤로 가기 제스처로 먹히지 않게 여백과 제외 영역을 둔다
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(16.dp).systemGestureExclusion(),
                contentAlignment = Alignment.Center,
            ) {
                val boxW = constraints.maxWidth
                val boxH = constraints.maxHeight
                val bitmap by produceState<Bitmap?>(null, state.page, renderVersion, boxW) {
                    value = render(state.page, boxW.coerceAtMost(1600))
                }
                val bmp = bitmap
                if (bmp == null) {
                    CircularProgressIndicator()
                } else {
                    val fit = remember(boxW, boxH, bmp) {
                        FitMapping(boxW.toFloat(), boxH.toFloat(), bmp.width.toFloat(), bmp.height.toFloat())
                    }
                    mapping = fit
                    Image(bmp.asImageBitmap(), contentDescription = "${state.page + 1}쪽", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    // 서명을 놓는 동안에는 끌기가 서명 이동이라 새 획을 받지 않는다
                    DrawingLayer(state, fit, onStroke, enabled = placement == null)
                    placement?.let { p ->
                        Box(Modifier.fillMaxSize()) {
                            SignaturePlacementLayer(p, fit, state.color, onMove = { placement = it })
                        }
                    }
                }
            }
            val placing = placement
            val fit = mapping
            if (placing != null && fit != null) {
                PlacementToolbar(
                    onSmaller = { placement = placing.resized(0.85f, fit) },
                    onLarger = { placement = placing.resized(1.18f, fit) },
                    onCancel = { placement = null },
                    onPlace = {
                        placing.toPageStrokes(fit, state.color).forEach(onStroke)
                        placement = null
                    },
                )
            } else {
                PenToolbar(state, onPen, onRemoveSessionInk) {
                    TextButton(onClick = { showPad = true }) {
                        Icon(Icons.Filled.Draw, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("서명")
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawingLayer(state: AnnotateState, mapping: FitMapping, onStroke: (InkStroke) -> Unit, enabled: Boolean) {
    var live by remember { mutableStateOf<List<PointF>?>(null) }
    val input = if (!enabled) Modifier else Modifier.strokeInput(
        key = Triple(mapping, state.color, state.width),
        toNorm = { mapping.toImage(it.x, it.y).toPointF() },
        onLive = { live = it },
        onStroke = { onStroke(InkStroke(it, state.color, state.width)) },
    )
    Canvas(Modifier.fillMaxSize().testTag("drawing").then(input)) {
        state.strokes.forEach { drawInk(it.points, it.color, it.width, mapping) }
        live?.let { drawInk(it, state.color, state.width, mapping) }
    }
}

private fun NormPoint.toPointF() = PointF(x, y)

/**
 * 손가락 하나로 획을 받는다. 터치 여유(slop) 없이 닿은 점부터 기록해야 획 시작이 잘리지 않는다.
 * [toNorm]은 화면 좌표를 0..1 좌표로 바꾸고, 그리는 동안 [onLive], 손을 떼면 [onStroke]를 부른다.
 */
fun Modifier.strokeInput(
    key: Any,
    toNorm: (Offset) -> PointF,
    onLive: (List<PointF>?) -> Unit,
    onStroke: (List<PointF>) -> Unit,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        val points = mutableListOf(toNorm(down.position))
        onLive(points.toList())
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            points += toNorm(change.position)
            change.consume()
            onLive(points.toList())
        }
        onStroke(points.toList())
        onLive(null)
    }
}

/** 0..1 좌표 획을 화면에 그린다. 굵기는 쪽 폭 비율이라 문서에 넣었을 때와 같은 두께로 보인다. */
fun DrawScope.drawInk(points: List<PointF>, color: Int, width: Float, mapping: FitMapping) =
    drawStroke(points, color, width * mapping.shownWidth) { p ->
        mapping.toView(NormPoint(p.x, p.y)).let { Offset(it.first, it.second) }
    }

/** [toView]로 화면 좌표를 구해 둥근 끝 선을 그린다. 점 하나는 원으로. */
fun DrawScope.drawStroke(points: List<PointF>, color: Int, strokePx: Float, toView: (PointF) -> Offset) {
    if (points.isEmpty()) return
    val first = toView(points[0])
    if (points.size == 1) {
        drawCircle(Color(color), radius = strokePx / 2, center = first)
        return
    }
    val path = Path().apply {
        moveTo(first.x, first.y)
        for (p in points.drop(1)) toView(p).let { lineTo(it.x, it.y) }
    }
    drawPath(path, Color(color), style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun PenToolbar(
    state: AnnotateState,
    onPen: (Int, Float) -> Unit,
    onRemoveSessionInk: () -> Unit,
    extraTools: @Composable RowScope.() -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PEN_COLORS.forEachIndexed { i, color ->
                    val selected = color == state.color
                    Box(
                        Modifier
                            .size(32.dp)
                            .background(Color(color), CircleShape)
                            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.LightGray, CircleShape)
                            .clickable { onPen(color, state.width) }
                            .testTag("color$i"),
                    )
                }
                Spacer(Modifier.width(4.dp))
                FilterChip(selected = state.width == PEN_THIN, onClick = { onPen(state.color, PEN_THIN) }, label = { Text("가늘게") })
                FilterChip(selected = state.width == PEN_THICK, onClick = { onPen(state.color, PEN_THICK) }, label = { Text("굵게") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                extraTools()
                Spacer(Modifier.weight(1f))
                if (state.sessionInk > 0) {
                    TextButton(onClick = onRemoveSessionInk) { Text("이 쪽에 넣은 펜 지우기") }
                }
            }
        }
    }
}
