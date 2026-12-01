// 앱 화면 전환(뷰어 ↔ 스캔)과 시작 화면, 페이지 뷰어(다중 선택·회전·이동·삭제·추출·붙이기·저장·공유), 더 보기 메뉴(스캔·이미지→PDF·압축·비밀번호)를 그리는 Compose UI
package io.github.binseo771117.nanumpdf.ui

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.binseo771117.nanumpdf.files.SharePdf
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity

/** 화면 폭이 커도 페이지 비트맵이 메모리를 과하게 쓰지 않도록 렌더 폭을 제한한다. */
private const val MAX_RENDER_WIDTH_PX = 1600

/** 확대했을 때의 렌더 폭 상한. A4 한 쪽이 약 33MB라 이보다 키우면 비트맵 캐시(64MB)에 한 쪽도 겨우 들어간다. */
private const val MAX_ZOOMED_RENDER_WIDTH_PX = 2400

@Composable
fun PdfToolkitApp(viewModel: ViewerViewModel, scanViewModel: ScanViewModel) {
    val context = LocalContext.current
    val scanState by scanViewModel.state.collectAsStateWithLifecycle()
    val scanResult by scanViewModel.result.collectAsStateWithLifecycle()

    // 카메라·사진 선택 결과는 화면이 바뀌어도 받을 수 있게 여기서 등록한다
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        scanViewModel.onCaptured(ok)
    }
    val scanPickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        scanViewModel.addFromGallery(uris)
    }
    val takePhoto = {
        val file = scanViewModel.newCaptureFile()
        cameraLauncher.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    }
    val pickPhotos = { scanPickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    LaunchedEffect(scanResult) {
        scanResult?.let {
            viewModel.openGenerated(it.file, it.name, "스캔한 ${it.pages}쪽으로 PDF를 만들었어요. 저장 버튼으로 파일을 만드세요.")
            scanViewModel.consumeResult()
        }
    }

    var showAbout by rememberSaveable { mutableStateOf(false) }

    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        when {
            scanState.active -> ScanScreen(scanViewModel, onTakePhoto = takePhoto, onPickPhotos = pickPhotos)
            showAbout -> AboutScreen(onClose = { showAbout = false })
            else -> ViewerScreen(viewModel, onStartScan = scanViewModel::start, onAbout = { showAbout = true })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewerScreen(viewModel: ViewerViewModel, onStartScan: () -> Unit, onAbout: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::open)
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let(viewModel::saveTo)
    }
    val appendLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.appendFrom(uris)
    }
    val extractLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let(viewModel::extractSelectedTo)
    }
    val openPdf = { openLauncher.launch(arrayOf("application/pdf")) }
    val compressLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let(viewModel::compressTo)
    }
    val imagesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        viewModel.createFromImages(uris)
    }
    val pickImages = {
        imagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    var showSetPassword by remember { mutableStateOf(false) }

    // 저장하지 않은 편집이 있으면 문서를 바꾸거나 나가기 전에 묻는다. 값은 확인 뒤 실행할 동작.
    var discardThen by remember { mutableStateOf<(() -> Unit)?>(null) }
    val guarded: (() -> Unit) -> Unit = { action -> if (state.hasEdits) discardThen = action else action() }
    val activity = LocalActivity.current
    BackHandler(enabled = state.hasEdits) { discardThen = { activity?.finish() } }
    // 나중에 등록한 쪽이 먼저 받는다. 선택이 있으면 뒤로 가기는 선택 해제부터.
    BackHandler(enabled = state.selectedPages.isNotEmpty(), onBack = viewModel::clearSelection)
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val closeSearch = {
        searchOpen = false
        viewModel.closeSearch()
    }
    BackHandler(enabled = searchOpen, onBack = closeSearch)
    discardThen?.let { action ->
        DiscardEditsDialog(
            onDiscard = {
                discardThen = null
                action()
            },
            onDismiss = { discardThen = null },
        )
    }
    if (state.pendingOpen != null) {
        DiscardEditsDialog(onDiscard = viewModel::confirmPendingOpen, onDismiss = viewModel::cancelPendingOpen)
    }

    state.passwordPrompt?.let { prompt ->
        OpenPasswordDialog(prompt, onSubmit = viewModel::submitPassword, onDismiss = viewModel::cancelPasswordPrompt)
    }
    if (showSetPassword) {
        SetPasswordDialog(
            onConfirm = {
                showSetPassword = false
                viewModel.protectOnSave(it)
            },
            onDismiss = { showSetPassword = false },
        )
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val context = LocalContext.current
    LaunchedEffect(state.shareFile) {
        state.shareFile?.let {
            context.startActivity(SharePdf.chooser(context, it))
            viewModel.consumeShare()
        }
    }

    state.annotate?.let { annotate ->
        AnnotateScreen(
            state = annotate,
            renderVersion = state.renderVersion,
            busy = state.busy,
            render = viewModel::renderPage,
            onStroke = viewModel::addStroke,
            onUndo = viewModel::undoStroke,
            onPen = viewModel::setPen,
            onRemoveSessionInk = viewModel::removeSessionInk,
            onCancel = viewModel::cancelAnnotate,
            onDone = viewModel::commitAnnotate,
            onSaveSignature = viewModel::saveSignature,
            onDeleteSignature = viewModel::deleteSignature,
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            if (state.selectedPages.size == 1 && !state.busy) {
                ExtendedFloatingActionButton(
                    onClick = viewModel::startAnnotate,
                    icon = { Icon(Icons.Filled.Draw, contentDescription = null) },
                    text = { Text("펜으로 쓰기") },
                )
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
        topBar = {
            if (searchOpen && state.isOpen) {
                SearchTopBar(
                    search = state.search,
                    onSearch = viewModel::search,
                    onMove = viewModel::moveHit,
                    onClose = closeSearch,
                )
            } else TopAppBar(
                title = {
                    Text(state.fileName ?: "나눔 PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (state.isOpen && state.undoLabel != null) {
                        IconButton(onClick = viewModel::undo, enabled = !state.busy) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "되돌리기: ${state.undoLabel}")
                        }
                    }
                    if (state.isOpen) {
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Filled.Search, contentDescription = "문서에서 찾기")
                        }
                        IconButton(onClick = { saveLauncher.launch(viewModel.suggestedSaveName()) }) {
                            Icon(Icons.Filled.Save, contentDescription = "새 파일로 저장")
                        }
                        IconButton(onClick = viewModel::share) {
                            Icon(Icons.Filled.Share, contentDescription = "공유")
                        }
                    }
                    IconButton(onClick = { guarded(openPdf) }) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = "PDF 열기")
                    }
                    OverflowMenu(
                        state = state,
                        onPickImages = { guarded(pickImages) },
                        onStartScan = { guarded(onStartScan) },
                        onAppend = { appendLauncher.launch(arrayOf("application/pdf")) },
                        onCompress = { compressLauncher.launch(viewModel.suggestedCompressName()) },
                        onSetPassword = { showSetPassword = true },
                        onAbout = onAbout,
                        viewModel = viewModel,
                    )
                },
            )
        },
        bottomBar = {
            if (state.selectedPages.isNotEmpty()) {
                SelectionBar(
                    state = state,
                    viewModel = viewModel,
                    onExtract = { extractLauncher.launch(viewModel.suggestedExtractName()) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val ocr = state.ocrProgress
            if (ocr != null) {
                OcrProgressBanner(ocr, onCancel = viewModel::cancelTextLayer)
            } else if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (state.isOpen) SecurityBanner(state)
            if (state.isOpen) {
                // 다른 문서를 열면 배율·스크롤을 처음으로 되돌린다
                key(state.fileName) { PageList(state, viewModel) }
            } else {
                EmptyState(onOpen = openPdf, onPickImages = pickImages, onStartScan = onStartScan)
            }
        }
    }
}

@Composable
private fun OverflowMenu(
    state: ViewerUiState,
    onPickImages: () -> Unit,
    onStartScan: () -> Unit,
    onAppend: () -> Unit,
    onCompress: () -> Unit,
    onSetPassword: () -> Unit,
    onAbout: () -> Unit,
    viewModel: ViewerViewModel,
) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = "더 보기")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text("스캔해서 PDF 만들기") },
            onClick = {
                expanded = false
                onStartScan()
            },
        )
        DropdownMenuItem(
            text = { Text("이미지로 PDF 만들기") },
            onClick = {
                expanded = false
                onPickImages()
            },
        )
        DropdownMenuItem(
            text = { Text("앱 정보·오픈소스 라이선스") },
            onClick = {
                expanded = false
                onAbout()
            },
        )
        if (!state.isOpen) return@DropdownMenu
        DropdownMenuItem(
            text = { Text("다른 PDF 뒤에 붙이기") },
            onClick = {
                expanded = false
                onAppend()
            },
        )
        DropdownMenuItem(
            text = { Text("글자 인식으로 검색 가능하게") },
            onClick = {
                expanded = false
                viewModel.addTextLayer()
            },
        )
        DropdownMenuItem(
            text = { Text("압축해서 저장") },
            onClick = {
                expanded = false
                onCompress()
            },
        )
        DropdownMenuItem(
            text = { Text("비밀번호 걸기") },
            onClick = {
                expanded = false
                onSetPassword()
            },
        )
        val canRemove = state.isEncrypted || state.saveSecurity is SaveSecurity.Protect
        if (canRemove) {
            DropdownMenuItem(
                text = { Text("비밀번호 해제") },
                onClick = {
                    expanded = false
                    viewModel.removePasswordOnSave()
                },
            )
        }
    }
}

@Composable
private fun SelectionBar(state: ViewerUiState, viewModel: ViewerViewModel, onExtract: () -> Unit) {
    val single = state.selectedPages.size == 1
    val only = state.selectedPages.singleOrNull()
    BottomAppBar {
        IconButton(onClick = viewModel::clearSelection) {
            Icon(Icons.Filled.Close, contentDescription = "선택 해제")
        }
        Text("${state.selectedPages.size}쪽", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { viewModel.rotateSelected(-90) }) {
            Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "왼쪽으로 회전")
        }
        IconButton(onClick = { viewModel.rotateSelected(90) }) {
            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "오른쪽으로 회전")
        }
        IconButton(onClick = { viewModel.moveSelected(-1) }, enabled = single && only != 0) {
            Icon(Icons.Filled.ArrowUpward, contentDescription = "앞으로 이동")
        }
        IconButton(onClick = { viewModel.moveSelected(1) }, enabled = single && only != state.pageCount - 1) {
            Icon(Icons.Filled.ArrowDownward, contentDescription = "뒤로 이동")
        }
        IconButton(onClick = onExtract) {
            Icon(Icons.Filled.FileCopy, contentDescription = "선택한 페이지를 새 PDF로 추출")
        }
        IconButton(onClick = viewModel::deleteSelected) {
            Icon(Icons.Filled.Delete, contentDescription = "선택한 페이지 삭제")
        }
    }
}

@Composable
private fun EmptyState(onOpen: () -> Unit, onPickImages: () -> Unit, onStartScan: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("PDF를 열어 시작하세요", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpen) { Text("PDF 열기") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onStartScan) { Text("스캔해서 PDF 만들기") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onPickImages) { Text("이미지로 PDF 만들기") }
        Spacer(Modifier.height(24.dp))
        Text(
            "이 앱은 인터넷 권한이 없습니다. 모든 작업은 기기 안에서 처리되고, 문서는 직접 공유할 때만 고른 앱으로 전달됩니다.",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PageList(state: ViewerUiState, viewModel: ViewerViewModel) {
    val zoomState = remember { ZoomState() }
    val search = state.search
    LaunchedEffect(search?.hits, search?.current) {
        val hit = search?.hits?.getOrNull(search.current) ?: return@LaunchedEffect
        // 위치를 모르는 결과(MuPDF가 쿼드를 비워 준 경우)는 그 쪽 맨 위로만 간다
        val box = hit.boxes.firstOrNull()
        zoomState.reveal(hit.page, box?.centerX() ?: 0.5f, box?.centerY() ?: 0f)
    }
    val maxRenderPx = if (zoomState.zoom > 1f) MAX_ZOOMED_RENDER_WIDTH_PX else MAX_RENDER_WIDTH_PX
    ZoomableList(
        itemCount = state.pageCount,
        zoomState = zoomState,
        contentPadding = PaddingValues(12.dp),
        spacing = 12.dp,
    ) { index ->
        PageItem(
            index = index,
            pageCount = state.pageCount,
            selected = index in state.selectedPages,
            renderVersion = state.renderVersion,
            maxRenderPx = maxRenderPx,
            highlights = search?.hits.orEmpty().filter { it.page == index }.flatMap { it.boxes },
            currentHighlights = search?.hits?.getOrNull(search.current)?.takeIf { it.page == index }?.boxes.orEmpty(),
            render = viewModel::renderPage,
            onClick = { viewModel.toggleSelection(index) },
        )
    }
}

@Composable
private fun PageItem(
    index: Int,
    pageCount: Int,
    selected: Boolean,
    renderVersion: Int,
    maxRenderPx: Int,
    highlights: List<RectF>,
    currentHighlights: List<RectF>,
    render: suspend (Int, Int) -> Bitmap?,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .border(BorderStroke(3.dp, borderColor))
                .clickable(onClick = onClick),
        ) {
            val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceAtMost(maxRenderPx)
            val bitmap by produceState<Bitmap?>(null, index, renderVersion, widthPx) {
                value = render(index, widthPx)
            }
            val current = bitmap
            if (current != null) {
                Box {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = "${index + 1}쪽",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().aspectRatio(current.width.toFloat() / current.height),
                    )
                    if (highlights.isNotEmpty()) SearchHighlights(highlights, currentHighlights, Modifier.matchParentSize())
                }
            } else {
                Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.414f).background(Color(0xFFEEEEEE)))
            }
        }
        Text(
            "${index + 1} / $pageCount",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** 검색 결과 상자. 지금 보고 있는 결과는 진한 주황, 나머지는 옅은 노랑. 좌표는 쪽 기준 0..1. */
@Composable
private fun SearchHighlights(boxes: List<RectF>, current: List<RectF>, modifier: Modifier) {
    Canvas(modifier) {
        for (b in boxes) {
            val strong = b in current
            drawRect(
                color = if (strong) Color(0x88FF8F00) else Color(0x55FFEB3B),
                topLeft = Offset(b.left * size.width, b.top * size.height),
                size = Size(b.width() * size.width, b.height() * size.height),
            )
        }
    }
}

/** 기존 쪽에 글자 층을 넣는 동안의 진행률과 취소 */
@Composable
private fun OcrProgressBanner(progress: Pair<Int, Int>, onCancel: () -> Unit) {
    val (done, total) = progress
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 4.dp)) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Text("글자 인식 중 ($done/${total}쪽)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = onCancel) { Text("취소") }
        }
        LinearProgressIndicator(progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
    }
}
