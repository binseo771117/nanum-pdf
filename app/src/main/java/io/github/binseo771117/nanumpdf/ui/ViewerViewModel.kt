// 열린 문서 상태(페이지 수·선택·편집·비밀번호)와 열기/이미지→PDF/페이지 편집/붙이기/추출/압축/저장/공유 동작을 관리하는 ViewModel
package io.github.binseo771117.nanumpdf.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.net.Uri
import android.text.format.Formatter
import android.util.LruCache
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.binseo771117.nanumpdf.files.DocumentFiles
import io.github.binseo771117.nanumpdf.files.ImageImport
import io.github.binseo771117.nanumpdf.ocr.OcrEngine
import io.github.binseo771117.nanumpdf.ocr.TessData
import io.github.binseo771117.nanumpdf.pdf.ImagesToPdf
import io.github.binseo771117.nanumpdf.pdf.MuPdf
import io.github.binseo771117.nanumpdf.pdf.PasswordRequiredException
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import io.github.binseo771117.nanumpdf.pdf.WrongPasswordException
import io.github.binseo771117.nanumpdf.sign.Signature
import io.github.binseo771117.nanumpdf.sign.SignatureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class ViewerUiState(
    val fileName: String? = null,
    val pageCount: Int = 0,
    val selectedPages: Set<Int> = emptySet(),
    /** 편집할 때마다 올라가서 화면의 페이지 이미지를 다시 그리게 한다. */
    val renderVersion: Int = 0,
    val hasEdits: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    /** 열 때 암호화돼 있던 문서인지 */
    val isEncrypted: Boolean = false,
    /** 다음 저장에 적용할 비밀번호 정책 */
    val saveSecurity: SaveSecurity = SaveSecurity.Keep,
    /** 암호 PDF를 열려고 해서 비밀번호 입력을 기다리는 중 */
    val passwordPrompt: PasswordPrompt? = null,
    /** 앱 안에서 새로 만든 문서(이미지→PDF)라 원본 파일이 없는지 */
    val isNewDocument: Boolean = false,
    /** 저장하지 않은 편집이 있어 버려도 되는지 묻는 중인, 다른 앱에서 연 PDF */
    val pendingOpen: Uri? = null,
    /** 텍스트 검색 결과. 검색 중이 아니면 null. */
    val search: SearchState? = null,
    /** 한 쪽에 펜으로 쓰는 중이면 그 상태 */
    val annotate: AnnotateState? = null,
    /** 되돌릴 수 있는 마지막 동작 이름(없으면 null) */
    val undoLabel: String? = null,
    /** 기존 쪽에 글자 층을 넣는 중이면 (끝난 쪽, 전체 쪽) */
    val ocrProgress: Pair<Int, Int>? = null,
    /** 공유 창에 넘길 준비가 끝난 사본. 화면이 공유 창을 띄운 뒤 [ViewerViewModel.consumeShare]로 비운다. */
    val shareFile: File? = null,
) {
    val isOpen: Boolean get() = fileName != null
}

/** 펜 획 하나. 좌표는 쪽 기준 0..1, [width]는 쪽 폭 대비 굵기. */
data class InkStroke(val points: List<PointF>, val color: Int, val width: Float)

data class AnnotateState(
    val page: Int,
    /** 아직 문서에 넣지 않은 획(완료를 누르면 들어간다) */
    val strokes: List<InkStroke> = emptyList(),
    val color: Int = PEN_COLORS.first(),
    val width: Float = PEN_THIN,
    /** 이 쪽에 이번 실행에서 넣은 잉크 주석 수(지우기 버튼용) */
    val sessionInk: Int = 0,
    /** 기기에 저장해 둔 손글씨 서명 */
    val savedSignature: Signature? = null,
)

/** 검정, 파랑, 빨강 */
val PEN_COLORS = listOf(0xFF111111.toInt(), 0xFF1565C0.toInt(), 0xFFC62828.toInt())
const val PEN_THIN = 0.004f
const val PEN_THICK = 0.009f

/** 검색 결과 하나: 쪽 번호와 줄별 상자(쪽 기준 0..1) */
data class SearchHit(val page: Int, val boxes: List<RectF>)

data class SearchState(
    val query: String,
    val hits: List<SearchHit> = emptyList(),
    /** 지금 보고 있는 결과 번호 */
    val current: Int = 0,
    val running: Boolean = true,
)

data class PasswordPrompt(val uri: Uri, val wrongPassword: Boolean)

class ViewerViewModel(application: Application) : AndroidViewModel(application) {

    private val app get() = getApplication<Application>()
    private val _state = MutableStateFlow(ViewerUiState())
    val state: StateFlow<ViewerUiState> = _state.asStateFlow()

    private var editor: PdfEditor? = null
    private var openFile: File? = null
    private var searchJob: Job? = null
    private var ocrJob: Job? = null

    /** 이번 실행에서 넣은 잉크 주석의 고유 이름(/NM). 원래 파일에 있던 주석과 구분해 이것만 지울 수 있게 한다. */
    private val sessionInk = mutableSetOf<String>()

    private val signatures by lazy { SignatureStore.forApp(app.filesDir) }

    /** 되돌리기: 동작 직전 문서를 저장한 파일과 그때의 문서 상태 번호 */
    private class Snapshot(val file: File, val version: Int, val label: String)
    private val undoStack = ArrayDeque<Snapshot>()

    /** 문서 상태 번호. 편집마다 새 번호를 받고, 되돌리면 그때 번호로 돌아간다. */
    private var version = 0
    private var versionCounter = 0
    /** 마지막으로 열거나 저장한 상태 번호와 그때의 비밀번호 정책(-1이면 아직 저장한 적 없는 새 문서) */
    private var savedVersion = 0
    private var savedSecurity: SaveSecurity = SaveSecurity.Keep

    private val bitmapCache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    init {
        // 개인정보 보호: 이전 실행에서 남은 문서 사본을 지운다. 파일 몇 개뿐이라 동기로 처리해
        // 직후에 시작되는 open()이 새로 복사한 파일을 지우는 경쟁을 피한다.
        DocumentFiles.clearLeftovers(app)
    }

    fun open(uri: Uri, password: String? = null) = launchExclusive {
        var copied: File? = null
        try {
            copied = withContext(Dispatchers.IO) { DocumentFiles.copyToCache(app, uri) }
            val name = withContext(Dispatchers.IO) { DocumentFiles.displayName(app, uri) } ?: "document.pdf"
            showDocument(copied, name, password)
        } catch (e: PasswordRequiredException) {
            DocumentFiles.discard(copied)
            _state.update { it.copy(passwordPrompt = PasswordPrompt(uri, wrongPassword = false)) }
        } catch (e: WrongPasswordException) {
            DocumentFiles.discard(copied)
            _state.update { it.copy(passwordPrompt = PasswordPrompt(uri, wrongPassword = true)) }
        } catch (e: Exception) {
            DocumentFiles.discard(copied)
            _state.update { it.copy(message = "PDF를 열 수 없어요.") }
        }
    }

    /** 다른 앱에서 PDF가 들어왔을 때. 저장하지 않은 편집이 있으면 바로 열지 않고 확인을 기다린다. */
    fun requestOpen(uri: Uri) {
        // 완료를 누르지 않은 펜 획도 잃는 편집이다
        val s = _state.value
        if (s.hasEdits || !s.annotate?.strokes.isNullOrEmpty()) _state.update { it.copy(pendingOpen = uri) } else open(uri)
    }

    fun confirmPendingOpen() {
        val uri = _state.value.pendingOpen ?: return
        _state.update { it.copy(pendingOpen = null) }
        open(uri)
    }

    fun cancelPendingOpen() = _state.update { it.copy(pendingOpen = null) }

    fun submitPassword(password: String) {
        val prompt = _state.value.passwordPrompt ?: return
        _state.update { it.copy(passwordPrompt = null) }
        open(prompt.uri, password)
    }

    fun cancelPasswordPrompt() = _state.update { it.copy(passwordPrompt = null) }

    /** 다음 저장 때 [password]로 암호화하도록 예약한다. */
    fun protectOnSave(password: String) = _state.update {
        it.copy(
            saveSecurity = SaveSecurity.Protect(password),
            hasEdits = true,
            message = "저장할 때 비밀번호가 걸려요.",
        )
    }

    /** 다음 저장 때 비밀번호를 없애도록 예약한다. 원래 암호가 없던 문서면 예약한 비밀번호만 취소한다. */
    fun removePasswordOnSave() = _state.update {
        if (it.isEncrypted) {
            it.copy(saveSecurity = SaveSecurity.Remove, hasEdits = true, message = "저장할 때 비밀번호가 해제돼요.")
        } else {
            it.copy(saveSecurity = SaveSecurity.Keep, message = "비밀번호 걸기를 취소했어요.")
        }
    }

    /** 고른 이미지들로 새 PDF를 만들어 연다. 아직 저장 전 상태라 저장 버튼으로 파일을 만든다. */
    fun createFromImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        launchExclusive {
            val jpegs = mutableListOf<ByteArray>()
            var failed = 0
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching { ImageImport.loadAsJpeg(app, uri) }
                        .onSuccess { jpegs += it }
                        .onFailure { failed++ }
                }
            }
            if (jpegs.isEmpty()) {
                _state.update { it.copy(message = "이미지를 읽지 못했어요.") }
                return@launchExclusive
            }
            val target = DocumentFiles.newOpenFile(app)
            try {
                ImagesToPdf.create(jpegs, target)
                showDocument(target, newDocumentName(), hasEdits = true, isNew = true)
                val message = if (failed == 0) {
                    "이미지 ${jpegs.size}장으로 PDF를 만들었어요. 저장 버튼으로 파일을 만드세요."
                } else {
                    "이미지 ${jpegs.size}장으로 PDF를 만들었어요. ${failed}장은 읽지 못해 뺐어요."
                }
                _state.update { it.copy(message = message) }
            } catch (e: Exception) {
                DocumentFiles.discard(target)
                _state.update { it.copy(message = "PDF를 만들지 못했어요.") }
            }
        }
    }

    private fun newDocumentName(): String =
        "이미지_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".pdf"

    /** 스캔처럼 앱 안에서 만든 PDF 파일을 "저장 전 새 문서"로 연다. */
    fun openGenerated(file: File, name: String, message: String? = null) = launchExclusive {
        try {
            showDocument(file, name, hasEdits = true, isNew = true)
            _state.update { it.copy(message = message) }
        } catch (e: Exception) {
            DocumentFiles.discard(file)
            _state.update { it.copy(message = "만든 PDF를 열지 못했어요.") }
        }
    }

    private suspend fun showDocument(
        file: File,
        name: String,
        password: String? = null,
        hasEdits: Boolean = false,
        isNew: Boolean = false,
    ) {
        val opened = PdfEditor.open(file, password)
        val pageCount = opened.pageCount()
        closeCurrent()
        sessionInk.clear()
        editor = opened
        openFile = file
        version = 0
        savedVersion = if (hasEdits) -1 else 0
        savedSecurity = SaveSecurity.Keep
        _state.value = ViewerUiState(
            fileName = name,
            pageCount = pageCount,
            isEncrypted = opened.isEncrypted,
            hasEdits = hasEdits,
            isNewDocument = isNew,
        )
    }

    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? {
        val current = editor ?: return null
        val key = "${_state.value.renderVersion}:$index:$widthPx"
        bitmapCache.get(key)?.let { return it }
        return runCatching { current.renderPage(index, widthPx) }.getOrNull()?.also { bitmapCache.put(key, it) }
    }

    fun toggleSelection(index: Int) = _state.update {
        it.copy(selectedPages = if (index in it.selectedPages) it.selectedPages - index else it.selectedPages + index)
    }

    fun clearSelection() = _state.update { it.copy(selectedPages = emptySet()) }

    fun rotateSelected(degrees: Int) = edit("회전") { editor, pages ->
        pages.forEach { editor.rotatePage(it, degrees) }
        pages
    }

    fun deleteSelected() {
        val state = _state.value
        if (state.selectedPages.size >= state.pageCount) {
            _state.update { it.copy(message = "모든 페이지를 지울 수는 없어요.") }
            return
        }
        edit("삭제") { editor, pages ->
            // 뒤쪽부터 지워야 앞쪽 인덱스가 밀리지 않는다
            pages.sortedDescending().forEach { editor.deletePage(it) }
            emptySet()
        }
    }

    /** 선택한 한 페이지를 [delta]만큼(-1 위, +1 아래) 옮긴다. */
    fun moveSelected(delta: Int) {
        val state = _state.value
        val from = state.selectedPages.singleOrNull() ?: return
        val to = (from + delta).coerceIn(0, state.pageCount - 1)
        if (to == from) return
        edit("이동") { editor, _ ->
            editor.movePage(from, to)
            setOf(to)
        }
    }

    fun appendFrom(uris: List<Uri>) {
        val current = editor ?: return
        if (uris.isEmpty()) return
        launchExclusive { appendAll(current, uris) }
    }

    private suspend fun appendAll(current: PdfEditor, uris: List<Uri>) {
        pushUndo(current, "붙이기")
        var appended = 0
        var failed = 0
        for (uri in uris) {
            var copied: File? = null
            try {
                copied = withContext(Dispatchers.IO) { DocumentFiles.copyToCache(app, uri) }
                current.appendFrom(copied)
                appended++
            } catch (e: Exception) {
                failed++
            } finally {
                DocumentFiles.discard(copied)
            }
        }
        if (appended > 0) refreshAfterEdit(current, keepSelection = _state.value.selectedPages) else dropLastUndo()
        val message = when {
            failed == 0 -> "PDF ${appended}개를 뒤에 붙였어요."
            appended == 0 -> "붙이지 못했어요. 암호가 걸렸거나 PDF가 아닌 파일이에요."
            else -> "PDF ${appended}개를 붙이고, ${failed}개는 열 수 없어 건너뛰었어요."
        }
        _state.update { it.copy(message = message) }
    }

    fun extractSelectedTo(uri: Uri) {
        val current = editor ?: return
        val pages = _state.value.selectedPages
        if (pages.isEmpty()) return
        launchExclusive { extract(current, pages, uri) }
    }

    private suspend fun extract(current: PdfEditor, pages: Set<Int>, uri: Uri) {
        val temp = DocumentFiles.tempSaveFile(app)
        try {
            current.extractPagesTo(pages, temp, _state.value.saveSecurity)
            withContext(Dispatchers.IO) { DocumentFiles.copyToUri(app, temp, uri) }
            _state.update { it.copy(message = "${pages.size}쪽을 새 PDF로 저장했어요.") }
        } catch (e: Exception) {
            _state.update { it.copy(message = "추출하지 못했어요.") }
        } finally {
            DocumentFiles.discard(temp)
        }
    }

    fun saveTo(uri: Uri) {
        val current = editor ?: return
        launchExclusive { save(current, uri) }
    }

    fun compressTo(uri: Uri) {
        val current = editor ?: return
        launchExclusive { compress(current, uri) }
    }

    private suspend fun compress(current: PdfEditor, uri: Uri) {
        val temp = DocumentFiles.tempSaveFile(app)
        try {
            val result = current.saveCompressedTo(temp, _state.value.saveSecurity)
            withContext(Dispatchers.IO) { DocumentFiles.copyToUri(app, temp, uri) }
            val before = openFile?.length() ?: 0L
            val after = temp.length()
            val sizes = "${Formatter.formatShortFileSize(app, before)} → ${Formatter.formatShortFileSize(app, after)}"
            val summary = if (result.recompressed > 0) {
                "이미지 ${result.recompressed}개를 줄여 압축본을 저장했어요. ($sizes)"
            } else {
                "더 줄일 이미지가 없어 구조만 정리해 저장했어요. ($sizes)"
            }
            _state.update { it.copy(message = summary) }
        } catch (e: Exception) {
            _state.update { it.copy(message = "압축하지 못했어요.") }
        } finally {
            DocumentFiles.discard(temp)
        }
    }

    private suspend fun save(current: PdfEditor, uri: Uri) {
        val temp = DocumentFiles.tempSaveFile(app)
        try {
            current.saveTo(temp, _state.value.saveSecurity)
            withContext(Dispatchers.IO) { DocumentFiles.copyToUri(app, temp, uri) }
            savedVersion = version
            savedSecurity = _state.value.saveSecurity
            _state.update { it.copy(hasEdits = false, message = "새 파일로 저장했어요.") }
        } catch (e: Exception) {
            _state.update { it.copy(message = "저장하지 못했어요.") }
        } finally {
            DocumentFiles.discard(temp)
        }
    }

    /**
     * 지금 화면의 문서(저장하지 않은 편집 포함)를 공유용 사본으로 저장한다. 비밀번호는 저장할 때와 같은 정책을 따른다.
     * 공유는 저장이 아니라서 "저장 안 한 편집" 표시와 원본은 그대로 둔다.
     */
    fun share() {
        val current = editor ?: return
        launchExclusive {
            try {
                val file = withContext(Dispatchers.IO) {
                    DocumentFiles.newShareFile(app, _state.value.fileName ?: "document.pdf")
                }
                current.saveTo(file, _state.value.saveSecurity)
                _state.update { it.copy(shareFile = file) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "공유할 파일을 만들지 못했어요.") }
            }
        }
    }

    fun consumeShare() = _state.update { it.copy(shareFile = null) }

    fun suggestedSaveName(): String =
        if (_state.value.isNewDocument) "${baseName()}.pdf" else "${baseName()}_편집.pdf"

    fun suggestedExtractName(): String = "${baseName()}_추출.pdf"

    fun suggestedCompressName(): String = "${baseName()}_압축.pdf"

    private fun baseName(): String =
        _state.value.fileName?.removeSuffix(".pdf")?.removeSuffix(".PDF") ?: "document"

    fun consumeMessage() = _state.update { it.copy(message = null) }

    /**
     * 모든 쪽에서 [query]를 찾는다. 편집 작업(launchExclusive)과 따로 돌려서 바쁠 때도 무시되지 않고,
     * 새 검색어가 오면 이전 검색을 취소한다. MuPDF 호출은 같은 스레드라 편집과 섞이지 않는다.
     */
    fun search(query: String) {
        val current = editor ?: return
        val q = query.trim()
        searchJob?.cancel()
        if (q.isEmpty()) {
            _state.update { it.copy(search = SearchState("", running = false)) }
            return
        }
        _state.update { it.copy(search = SearchState(q)) }
        searchJob = viewModelScope.launch {
            val hits = mutableListOf<SearchHit>()
            try {
                for (page in 0 until _state.value.pageCount) {
                    ensureActive()
                    current.searchBoxes(page, q).forEach { hits += SearchHit(page, it) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // 문서가 닫혔거나 읽지 못한 쪽: 찾은 데까지만 보여 준다
            }
            _state.update {
                it.copy(
                    search = SearchState(q, hits, current = 0, running = false),
                    message = if (hits.isEmpty()) "'$q'을(를) 찾지 못했어요. 스캔한 문서는 글자 인식을 켜고 만들어야 검색돼요." else null,
                )
            }
        }
    }

    /** 선택한 한 쪽에 펜으로 쓰기 시작한다. */
    fun startAnnotate() {
        val current = editor ?: return
        val page = _state.value.selectedPages.singleOrNull() ?: return
        launchExclusive {
            val count = runCatching { current.annotationIds(page).count { it in sessionInk } }.getOrDefault(0)
            val saved = withContext(Dispatchers.IO) { signatures.load() }
            _state.update { it.copy(annotate = AnnotateState(page, sessionInk = count, savedSignature = saved)) }
        }
    }

    fun addStroke(stroke: InkStroke) = updateAnnotate { it.copy(strokes = it.strokes + stroke) }

    fun undoStroke() = updateAnnotate { it.copy(strokes = it.strokes.dropLast(1)) }

    fun setPen(color: Int, width: Float) = updateAnnotate { it.copy(color = color, width = width) }

    fun cancelAnnotate() = _state.update { it.copy(annotate = null) }

    /** 그린 획을 색·굵기별로 잉크 주석에 넣는다. */
    fun commitAnnotate() {
        val current = editor ?: return
        val session = _state.value.annotate ?: return
        if (session.strokes.isEmpty()) {
            cancelAnnotate()
            return
        }
        launchExclusive {
            pushUndo(current, "펜")
            try {
                for ((pen, strokes) in session.strokes.groupBy { it.color to it.width }) {
                    sessionInk += current.addInk(session.page, strokes.map { it.points }, pen.first, pen.second)
                }
                _state.update { it.copy(annotate = null) }
                refreshAfterEdit(current, setOf(session.page))
            } catch (e: Exception) {
                runCatching { refreshAfterEdit(current, setOf(session.page)) }
                _state.update { it.copy(message = "펜 내용을 넣지 못했어요.") }
            }
        }
    }

    /** 이 쪽에 이번 실행에서 넣은 잉크만 지운다(파일에 원래 있던 주석은 그대로). */
    fun removeSessionInk() {
        val current = editor ?: return
        val session = _state.value.annotate ?: return
        launchExclusive {
            pushUndo(current, "펜 지우기")
            val removed = runCatching { current.removeAnnotations(session.page, sessionInk) }.getOrDefault(0)
            if (removed > 0) refreshAfterEdit(current, setOf(session.page)) else dropLastUndo()
            _state.update { it.copy(annotate = it.annotate?.copy(sessionInk = 0), message = "이 쪽에 넣은 펜 ${removed}개를 지웠어요.") }
        }
    }

    /** 서명을 앱 전용 폴더에 저장한다(백업·기기 이전 대상에서 빠져 있다). */
    fun saveSignature(signature: Signature) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { signatures.save(signature) }
            updateAnnotate { it.copy(savedSignature = signature) }
        }
    }

    fun deleteSignature() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { signatures.delete() }
            updateAnnotate { it.copy(savedSignature = null) }
            _state.update { it.copy(message = "저장한 서명을 지웠어요.") }
        }
    }

    private fun updateAnnotate(change: (AnnotateState) -> AnnotateState) =
        _state.update { s -> s.annotate?.let { s.copy(annotate = change(it)) } ?: s }

    /**
     * 글자가 없는 쪽(스캔 이미지 등)만 골라 렌더 → 글자 인식 → 보이지 않는 글자 층을 덧붙인다. 원래 내용은 그대로다.
     * 시작 전에 되돌리기 스냅샷을 하나 남기고, 쪽 사이에서 취소할 수 있다(끝낸 쪽은 남는다).
     */
    fun addTextLayer() {
        val current = editor ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        ocrJob = viewModelScope.launch {
            var engine: OcrEngine? = null
            var done = 0
            var added = 0
            var total = 0
            var message: String
            try {
                val pages = current.pagesWithoutText()
                total = pages.size
                if (pages.isEmpty()) {
                    message = "모든 쪽에 이미 글자가 있어요."
                } else {
                    pushUndo(current, "글자 인식")
                    val data = withContext(Dispatchers.IO) { TessData.install(app) }
                    val font = withContext(Dispatchers.IO) { File(data, "tessdata/pdf.ttf").readBytes() }
                    engine = OcrEngine(data)
                    _state.update { it.copy(ocrProgress = 0 to total) }
                    for (page in pages) {
                        ensureActive()
                        val size = current.pageSize(page)
                        // 300dpi로 그리되 긴 변 3500px를 넘지 않게(큰 도면 쪽의 메모리 보호)
                        val pxPerPt = minOf(300f / 72f, 3500f / maxOf(size.width, size.height))
                        val bitmap = current.renderPage(page, (size.width * pxPerPt).roundToInt())
                        val ocr = engine.recognize(bitmap, (pxPerPt * 72f).roundToInt())
                        bitmap.recycle()
                        if (current.addTextLayer(page, ocr, font)) added++
                        done++
                        _state.update { it.copy(ocrProgress = done to total) }
                    }
                    message = if (added > 0) "${added}쪽에 글자 층을 넣었어요. 이제 검색·복사할 수 있어요." else "인식한 글자가 없어요."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                message = "${done}쪽까지 인식하고 멈췄어요."
            } catch (e: Exception) {
                message = if (done > 0) "${done}쪽까지 넣고 나머지는 인식하지 못했어요." else "글자 인식을 하지 못했어요."
            } catch (e: OutOfMemoryError) {
                message = "쪽이 너무 커서 인식하지 못했어요."
            }
            withContext(NonCancellable) {
                runCatching { engine?.close() }
                if (added > 0) runCatching { refreshAfterEdit(current, _state.value.selectedPages) } else if (total > 0) dropLastUndo()
                _state.update { it.copy(busy = false, ocrProgress = null, message = message) }
            }
        }
    }

    fun cancelTextLayer() {
        ocrJob?.cancel()
    }

    /** 마지막 동작 직전 상태로 되돌린다. 저장했던 상태로 돌아오면 "저장 안 한 편집" 표시도 꺼진다. */
    fun undo() {
        val current = editor ?: return
        if (undoStack.isEmpty()) return
        launchExclusive {
            val snap = undoStack.removeLastOrNull() ?: return@launchExclusive
            try {
                val restored = current.reopen(snap.file)
                val count = restored.pageCount()
                // 새 편집기가 스냅샷 파일을 읽으며 쓰므로, 그 파일이 이제 열린 문서의 바탕 파일이다
                val oldFile = openFile
                current.close()
                editor = restored
                openFile = snap.file
                DocumentFiles.discard(oldFile)
                version = snap.version
                searchJob?.cancel()
                bitmapCache.evictAll()
                _state.update {
                    it.copy(
                        pageCount = count,
                        selectedPages = emptySet(),
                        renderVersion = it.renderVersion + 1,
                        hasEdits = version != savedVersion || it.saveSecurity != savedSecurity,
                        search = null,
                        annotate = null,
                        undoLabel = undoStack.lastOrNull()?.label,
                        message = "되돌렸어요: ${snap.label}",
                    )
                }
            } catch (e: Exception) {
                snap.file.delete()
                clearUndo()
                _state.update { it.copy(message = "되돌리지 못했어요.") }
            }
        }
    }

    /**
     * 동작 직전 문서를 스냅샷으로 남긴다. 못 남기면(저장 공간 부족 등) 편집은 그대로 하고 되돌리기만 비운다.
     * 오래된 것부터 지워 최근 [UNDO_MAX_STEPS]개, 합계 [UNDO_MAX_BYTES] 안으로 유지한다.
     */
    private suspend fun pushUndo(current: PdfEditor, label: String) {
        val file = File(DocumentFiles.undoDir(app), "undo-${System.nanoTime()}.pdf")
        try {
            current.snapshotTo(file)
        } catch (e: Exception) {
            file.delete()
            clearUndo()
            return
        }
        undoStack.addLast(Snapshot(file, version, label))
        while (undoStack.size > UNDO_MAX_STEPS || (undoStack.size > 1 && undoStack.sumOf { it.file.length() } > UNDO_MAX_BYTES)) {
            undoStack.removeFirst().file.delete()
        }
        _state.update { it.copy(undoLabel = label) }
    }

    /** 바뀐 것이 없어 방금 남긴 스냅샷이 필요 없을 때 */
    private fun dropLastUndo() {
        undoStack.removeLastOrNull()?.file?.delete()
        _state.update { it.copy(undoLabel = undoStack.lastOrNull()?.label) }
    }

    private fun clearUndo() {
        // 열린 문서의 바탕 파일(되돌린 뒤의 스냅샷)은 스택에서 빠져 있어 여기서 지워지지 않는다
        undoStack.forEach { it.file.delete() }
        undoStack.clear()
        _state.update { it.copy(undoLabel = null) }
    }

    /** 다음(+1)·이전(-1) 결과로. 끝에서 처음으로 돈다. */
    fun moveHit(delta: Int) = _state.update { s ->
        val search = s.search ?: return@update s
        if (search.hits.isEmpty()) return@update s
        s.copy(search = search.copy(current = Math.floorMod(search.current + delta, search.hits.size)))
    }

    fun closeSearch() {
        searchJob?.cancel()
        _state.update { it.copy(search = null) }
    }

    /** 선택한 페이지들에 [action]을 적용한다. [action]은 편집 뒤의 새 선택을 돌려준다. */
    private fun edit(label: String, action: suspend (PdfEditor, Set<Int>) -> Set<Int>) {
        val current = editor ?: return
        val pages = _state.value.selectedPages
        if (pages.isEmpty()) return
        launchExclusive {
            pushUndo(current, label)
            try {
                val newSelection = action(current, pages)
                refreshAfterEdit(current, newSelection)
            } catch (e: Exception) {
                // 일부 페이지만 바뀌었을 수 있으니 화면을 실제 문서 상태에 다시 맞춘다
                runCatching { refreshAfterEdit(current, emptySet()) }
                _state.update { it.copy(message = "편집하지 못했어요.") }
            }
        }
    }

    /**
     * 작업 하나가 진행 중이면 새 작업을 무시한다. busy를 탭 시점에 동기적으로 켜서,
     * 빠른 연속 탭이 이미 바뀐 페이지 번호로 두 번째 편집을 하는 일을 막는다.
     */
    private fun launchExclusive(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun refreshAfterEdit(current: PdfEditor, keepSelection: Set<Int>) {
        bitmapCache.evictAll()
        // 회전·삭제·이동·붙이기로 쪽과 위치가 바뀌어 이전 검색 결과는 맞지 않는다
        searchJob?.cancel()
        version = ++versionCounter
        val count = current.pageCount()
        _state.update {
            it.copy(
                pageCount = count,
                selectedPages = keepSelection.filter { page -> page < count }.toSet(),
                renderVersion = it.renderVersion + 1,
                hasEdits = true,
                search = null,
            )
        }
    }

    private suspend fun closeCurrent() {
        searchJob?.cancel()
        clearUndo()
        editor?.close()
        editor = null
        DocumentFiles.discard(openFile)
        openFile = null
        bitmapCache.evictAll()
    }

    override fun onCleared() {
        // viewModelScope는 이미 취소됐으므로 MuPDF 스레드에서 직접 정리한다
        CoroutineScope(MuPdf.dispatcher).launch { closeCurrent() }
    }
}

/** 되돌리기 상한: 단계 수와 스냅샷 파일 합계 */
private const val UNDO_MAX_STEPS = 20
private const val UNDO_MAX_BYTES = 300L * 1024 * 1024
