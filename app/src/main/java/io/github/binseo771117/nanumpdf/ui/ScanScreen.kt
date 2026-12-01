// 스캔 화면: 찍거나 고른 페이지 목록, 글자 인식·종이 하얗게 켜기, PDF 만들기 진행률, 문서 모서리를 끌어 맞추는 편집기
package io.github.binseo771117.nanumpdf.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.binseo771117.nanumpdf.scan.FitMapping
import io.github.binseo771117.nanumpdf.scan.NormPoint
import io.github.binseo771117.nanumpdf.scan.ScanPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    viewModel: ScanViewModel,
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmExit by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val editing = state.editing?.let { state.pages.getOrNull(it) }
    if (editing != null) {
        BackHandler { viewModel.edit(null) }
        CornerEditor(
            page = editing,
            // 끌기를 마칠 때마다 저장한다. 뒤로 가기로 나가도 맞춘 모서리가 남는다.
            onChange = { corners -> viewModel.setCorners(state.editing!!, corners) },
            onDone = { corners ->
                viewModel.setCorners(state.editing!!, corners)
                viewModel.edit(null)
            },
            onRotate = { viewModel.rotate(state.editing!!) },
            onDelete = { viewModel.remove(state.editing!!) },
        )
        return
    }

    val exit = { if (state.pages.isEmpty()) viewModel.cancel() else confirmExit = true }
    BackHandler(enabled = state.progress == null) { exit() }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("스캔을 그만둘까요?") },
            text = { Text("찍은 사진 ${state.pages.size}장이 지워져요.") },
            confirmButton = { TextButton(onClick = { confirmExit = false; viewModel.cancel() }) { Text("그만두기") } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("계속 스캔") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("스캔해서 PDF 만들기") },
                navigationIcon = {
                    IconButton(onClick = exit, enabled = state.progress == null) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
        bottomBar = { ScanControls(state, viewModel, onTakePhoto, onPickPhotos) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (state.pages.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("문서를 찍거나 사진을 고르세요", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "문서의 네 모서리를 자동으로 찾아 반듯하게 펴서 PDF로 만들어요. 맞지 않으면 사진을 눌러 고치세요. 글자 인식도 기기 안에서만 해요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(state.pages, key = { _, p -> p.file + p.rev }) { index, page ->
                        PageThumbnail(index, page, onClick = { viewModel.edit(index) })
                    }
                }
            }
            state.progress?.let { (done, total) ->
                Column(
                    Modifier.fillMaxSize().background(Color(0xAA000000)).padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val label = if (state.ocrEnabled) "글자 인식 중 ($done/${total}쪽)" else "PDF 만드는 중"
                    Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { if (total == 0) 0f else done.toFloat() / total },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanControls(state: ScanUiState, viewModel: ScanViewModel, onTakePhoto: () -> Unit, onPickPhotos: () -> Unit) {
    val busy = state.progress != null
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)
            .navigationBarsPadding().padding(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onTakePhoto, enabled = !busy, modifier = Modifier.weight(1f)) { Text("카메라로 찍기") }
            OutlinedButton(onClick = onPickPhotos, enabled = !busy, modifier = Modifier.weight(1f)) { Text("사진 고르기") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text("글자 인식", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "검색·복사되는 PDF를 만들어요(쪽당 몇 초).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = state.ocrEnabled, onCheckedChange = viewModel::setOcr, enabled = !busy)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("종이 하얗게", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "그림자와 고르지 않은 조명을 걷어내요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = state.whitenEnabled, onCheckedChange = viewModel::setWhiten, enabled = !busy)
        }
        Button(
            onClick = viewModel::build,
            enabled = !busy && state.pages.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.pages.isEmpty()) "PDF 만들기" else "PDF 만들기 (${state.pages.size}쪽)") }
    }
}

@Composable
private fun PageThumbnail(index: Int, page: ScanPage, onClick: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, page.file, page.rev) { value = loadPreview(page.file, 400) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                .clickable(onClick = onClick),
        ) {
            bitmap?.let { QuadOverlayImage(it, page.corners, handles = false) }
        }
        Text("${index + 1}쪽 · 눌러서 모서리 맞추기", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
    }
}

/** 이미지를 화면에 맞춰 그리고 그 위에 문서 영역 사각형(과 손잡이)을 그린다. */
@Composable
private fun QuadOverlayImage(
    bitmap: Bitmap,
    corners: List<NormPoint>,
    handles: Boolean,
    modifier: Modifier = Modifier,
    inset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(modifier.fillMaxSize()) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(inset),
        )
        Canvas(Modifier.fillMaxSize()) {
            val map = FitMapping(size.width, size.height, bitmap.width.toFloat(), bitmap.height.toFloat(), inset.toPx())
            val pts = corners.map { map.toView(it).let { (x, y) -> Offset(x, y) } }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                pts.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(path, primary.copy(alpha = 0.18f))
            drawPath(path, primary, style = Stroke(width = 2.dp.toPx()))
            if (handles) pts.forEach {
                drawCircle(Color.White, radius = 14.dp.toPx(), center = it)
                drawCircle(primary, radius = 14.dp.toPx(), center = it, style = Stroke(width = 3.dp.toPx()))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CornerEditor(
    page: ScanPage,
    onChange: (List<NormPoint>) -> Unit,
    onDone: (List<NormPoint>) -> Unit,
    onRotate: () -> Unit,
    onDelete: () -> Unit,
) {
    val bitmap by produceState<Bitmap?>(null, page.file, page.rev) { value = loadPreview(page.file, 1600) }
    var corners by remember(page.file, page.rev) { mutableStateOf(page.corners) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("문서 모서리 맞추기") },
                actions = {
                    IconButton(onClick = onRotate) { Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "오른쪽으로 회전") }
                    IconButton(onClick = { corners = ScanPage.FULL; onChange(corners) }) { Icon(Icons.Filled.Fullscreen, contentDescription = "사진 전체") }
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "이 페이지 빼기") }
                },
            )
        },
        bottomBar = {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding().padding(12.dp)) {
                Text(
                    "네 모서리의 동그라미를 끌어 문서 가장자리에 맞추세요.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onDone(corners) }) { Text("완료") }
            }
        },
    ) { padding ->
        // 손잡이가 화면 가장자리에 붙으면 끄는 동작이 시스템 "뒤로" 제스처로 먹힌다(에뮬레이터에서 확인).
        // 좌우에 여백을 두고, 편집 영역은 뒤로 제스처에서 뺀다.
        BoxWithConstraints(
            Modifier.padding(padding).fillMaxSize().background(Color(0xFF202020))
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .systemGestureExclusion(),
        ) {
            val bmp = bitmap ?: return@BoxWithConstraints
            val density = LocalDensity.current
            val viewW = with(density) { maxWidth.toPx() }
            val viewH = with(density) { maxHeight.toPx() }
            // 손잡이(반지름 14dp + 테두리)가 이미지 모서리에 있어도 통째로 터치 영역 안에 들도록 이미지를 안쪽에 그린다
            val inset = HANDLE_INSET
            val map = remember(viewW, viewH, bmp) {
                FitMapping(viewW, viewH, bmp.width.toFloat(), bmp.height.toFloat(), with(density) { inset.toPx() })
            }
            val grab = with(density) { 48.dp.toPx() }
            var active by remember { mutableStateOf<Int?>(null) }
            QuadOverlayImage(
                bmp,
                corners,
                handles = true,
                inset = inset,
                modifier = Modifier.pointerInput(map) {
                    detectDragGestures(
                        onDragStart = { start ->
                            // 가장 가까운 손잡이를 잡는다(손가락 크기를 고려해 48dp 안)
                            active = corners.indices.minByOrNull { i ->
                                map.toView(corners[i]).let { (x, y) -> hypot(x - start.x, y - start.y) }
                            }?.takeIf { i -> map.toView(corners[i]).let { (x, y) -> hypot(x - start.x, y - start.y) } < grab }
                        },
                        onDragEnd = {
                            if (active != null) onChange(corners)
                            active = null
                        },
                        onDragCancel = { active = null },
                        onDrag = { change, _ ->
                            val i = active ?: return@detectDragGestures
                            change.consume()
                            corners = corners.toMutableList().also { it[i] = map.toImage(change.position.x, change.position.y) }
                        },
                    )
                },
            )
        }
    }
}

private val HANDLE_INSET = 24.dp

/** 미리보기용으로 긴 변을 [maxSide] 근처로 줄여 읽는다. */
private suspend fun loadPreview(path: String, maxSide: Int): Bitmap? = withContext(Dispatchers.IO) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}
