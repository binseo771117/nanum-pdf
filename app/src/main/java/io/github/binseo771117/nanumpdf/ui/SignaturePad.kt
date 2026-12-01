// 손글씨 서명: 서명 칸에 그리기(저장한 서명 다시 쓰기·지우기), 쪽 위에 놓고 끌어 옮기기·크기 바꾸기
package io.github.binseo771117.nanumpdf.ui

import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.binseo771117.nanumpdf.scan.FitMapping
import io.github.binseo771117.nanumpdf.scan.NormPoint
import io.github.binseo771117.nanumpdf.sign.Signature
import kotlin.math.roundToInt

/** 서명 칸 가로/세로 비 */
private const val PAD_ASPECT = 3f

/** 서명 획 굵기(서명 칸 폭 대비) */
const val SIGNATURE_STROKE = 0.012f

@Composable
fun SignaturePadDialog(
    saved: Signature?,
    color: Int,
    onUse: (signature: Signature, save: Boolean) -> Unit,
    onDeleteSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    var strokes by remember { mutableStateOf<List<List<PointF>>>(emptyList()) }
    var live by remember { mutableStateOf<List<PointF>?>(null) }
    var save by remember { mutableStateOf(false) }
    var padSize by remember { mutableStateOf(IntSize(1, 1)) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("서명", style = MaterialTheme.typography.titleLarge)
                Text(
                    "손으로 그린 서명 그림을 넣어요. 인증서로 서명하는 전자서명은 아니에요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(PAD_ASPECT)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
                ) {
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .testTag("signaturePad")
                            .onSizeChanged { padSize = it }
                            .strokeInput(
                                key = padSize,
                                toNorm = { PointF((it.x / padSize.width).coerceIn(0f, 1f), (it.y / padSize.height).coerceIn(0f, 1f)) },
                                onLive = { live = it },
                                onStroke = { strokes = strokes + listOf(it) },
                            ),
                    ) {
                        val toView = { p: PointF -> Offset(p.x * size.width, p.y * size.height) }
                        val px = SIGNATURE_STROKE * size.width
                        strokes.forEach { drawStroke(it, color, px, toView) }
                        live?.let { drawStroke(it, color, px, toView) }
                    }
                    if (strokes.isEmpty() && live == null) {
                        Text("여기에 서명하세요", color = Color.LightGray, modifier = Modifier.align(Alignment.Center))
                    }
                }
                // 글자를 눌러도 켜지고 꺼지게 줄 전체를 체크 상자로 만든다
                Row(
                    Modifier.fillMaxWidth().toggleable(value = save, role = Role.Checkbox, onValueChange = { save = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = save, onCheckedChange = null)
                    Text("이 기기에만 저장해 다음에도 쓰기", style = MaterialTheme.typography.bodyMedium)
                }
                if (saved != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("저장한 서명이 있어요", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDeleteSaved) { Text("지우기") }
                        TextButton(onClick = { onUse(saved, false) }) { Text("저장한 서명 쓰기") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { strokes = emptyList() }, enabled = strokes.isNotEmpty()) { Text("다시 그리기") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("취소") }
                    Button(onClick = { onUse(Signature(strokes, PAD_ASPECT), save) }, enabled = strokes.isNotEmpty()) { Text("넣기") }
                }
            }
        }
    }
}

/** 쪽 위에 놓을 서명: 가운데 위치(쪽 기준 0..1)와 폭(쪽 폭 대비) */
data class SignaturePlacement(val signature: Signature, val cx: Float = 0.5f, val cy: Float = 0.5f, val width: Float = 0.4f) {

    /** 쪽 기준 높이(쪽 높이 대비). 화면에 그려진 쪽의 가로세로 비가 필요하다. */
    fun height(mapping: FitMapping) = width / signature.aspect * mapping.shownWidth / mapping.shownHeight

    /** 가운데를 유지한 채 [factor]배로 키우거나 줄인다. 쪽 밖으로 나가지 않게 위치도 맞춘다. */
    fun resized(factor: Float, mapping: FitMapping): SignaturePlacement {
        val w = (width * factor).coerceIn(0.1f, 0.95f)
        val next = copy(width = w)
        val halfH = next.height(mapping) / 2
        return next.copy(cx = cx.coerceIn(w / 2, 1f - w / 2), cy = cy.coerceIn(halfH, 1f - halfH))
    }

    /** 서명 칸 좌표의 획을 쪽 기준 0..1 획으로 바꾼다. */
    fun toPageStrokes(mapping: FitMapping, color: Int): List<InkStroke> {
        val h = height(mapping)
        return signature.strokes.map { stroke ->
            InkStroke(
                points = stroke.map { PointF(cx + (it.x - 0.5f) * width, cy + (it.y - 0.5f) * h) },
                color = color,
                width = SIGNATURE_STROKE * width,
            )
        }
    }
}

/** 쪽 그림 위에 서명을 그리고 끌어서 옮긴다. 테두리 상자로 놓일 범위를 보여 준다. */
@Composable
fun SignaturePlacementLayer(placement: SignaturePlacement, mapping: FitMapping, color: Int, onMove: (SignaturePlacement) -> Unit) {
    val h = placement.height(mapping)
    val (left, top) = mapping.toView(NormPoint(placement.cx - placement.width / 2, placement.cy - h / 2))
    val boxW = placement.width * mapping.shownWidth
    val boxH = h * mapping.shownHeight
    val density = LocalDensity.current
    var current by remember { mutableStateOf(placement) }
    current = placement
    Box(
        Modifier
            .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .size(with(density) { boxW.toDp() }, with(density) { boxH.toDp() })
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
            .testTag("signaturePlacement")
            .pointerInput(mapping) {
                detectDragGestures { change, drag ->
                    change.consume()
                    val p = current
                    val half = p.width / 2
                    val halfH = p.height(mapping) / 2
                    onMove(
                        p.copy(
                            cx = (p.cx + drag.x / mapping.shownWidth).coerceIn(half, 1f - half),
                            cy = (p.cy + drag.y / mapping.shownHeight).coerceIn(halfH, 1f - halfH),
                        ),
                    )
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val px = SIGNATURE_STROKE * size.width
            placement.signature.strokes.forEach { stroke ->
                drawStroke(stroke, color, px) { Offset(it.x * size.width, it.y * size.height) }
            }
        }
    }
}

/** 서명을 놓는 동안 펜 도구 대신 보이는 막대 */
@Composable
fun PlacementToolbar(onSmaller: () -> Unit, onLarger: () -> Unit, onCancel: () -> Unit, onPlace: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("서명을 끌어 옮기고 크기를 맞추세요", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onSmaller) { Text("작게") }
                OutlinedButton(onClick = onLarger) { Text("크게") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onCancel) { Text("취소") }
                Button(onClick = onPlace) { Text("여기에 놓기") }
            }
        }
    }
}
