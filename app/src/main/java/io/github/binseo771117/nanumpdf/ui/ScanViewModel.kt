// 스캔 흐름 상태(찍은 페이지·모서리·진행률)와 사진 추가/회전/삭제/PDF 만들기를 관리하는 ViewModel. 프로세스가 죽어도 저장 상태로 복원한다.
package io.github.binseo771117.nanumpdf.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.binseo771117.nanumpdf.files.DocumentFiles
import io.github.binseo771117.nanumpdf.files.ImageImport
import io.github.binseo771117.nanumpdf.ocr.OcrEngine
import io.github.binseo771117.nanumpdf.ocr.TessData
import io.github.binseo771117.nanumpdf.pdf.ImagesToPdf
import io.github.binseo771117.nanumpdf.scan.AutoCorners
import io.github.binseo771117.nanumpdf.scan.Illumination
import io.github.binseo771117.nanumpdf.scan.NormPoint
import io.github.binseo771117.nanumpdf.scan.Perspective
import io.github.binseo771117.nanumpdf.scan.ScanPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ScanUiState(
    val active: Boolean = false,
    val pages: List<ScanPage> = emptyList(),
    /** 모서리를 고치는 중인 페이지 */
    val editing: Int? = null,
    val ocrEnabled: Boolean = true,
    /** 펴진 사진의 그림자·조명을 걷어 종이를 하얗게 */
    val whitenEnabled: Boolean = true,
    /** PDF 만드는 중이면 (끝난 쪽, 전체 쪽) */
    val progress: Pair<Int, Int>? = null,
    val message: String? = null,
)

/** 다 만든 PDF. 뷰어가 새 문서로 연다. */
data class ScanResult(val file: File, val name: String, val pages: Int)

class ScanViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {

    private val app get() = getApplication<Application>()
    private val dir get() = File(app.cacheDir, "scan").apply { mkdirs() }

    private val _state = MutableStateFlow(restore())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    private val _result = MutableStateFlow<ScanResult?>(null)
    val result: StateFlow<ScanResult?> = _result.asStateFlow()

    init {
        // 개인정보 보호: 저장 상태가 가리키지 않는 사진은 지운다(이전 실행이 남긴 것).
        // 카메라가 열린 사이 프로세스가 죽었다 살아난 경우의 대기 사진은 남긴다.
        val keep = _state.value.pages.map { File(it.file).name }.toSet() + listOfNotNull(saved.get<String>(KEY_PENDING)?.let { File(it).name })
        dir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
    }

    fun start() = update { it.copy(active = true) }

    /** 스캔을 그만두고 사진을 모두 지운다. */
    fun cancel() {
        dir.listFiles()?.forEach { it.delete() }
        saved.remove<String>(KEY_PENDING)
        update { ScanUiState() }
    }

    /** 카메라 앱이 사진을 쓸 파일을 만들고 기억해 둔다. 카메라가 열린 동안 앱이 죽어도 돌아와서 이어 받는다. */
    fun newCaptureFile(): File = File(dir, "capture-${System.nanoTime()}.jpg").also { saved[KEY_PENDING] = it.absolutePath }

    fun onCaptured(success: Boolean) {
        val pending = saved.get<String>(KEY_PENDING)?.let(::File)
        saved.remove<String>(KEY_PENDING)
        if (pending == null) return
        if (!success || !pending.exists() || pending.length() == 0L) {
            pending.delete()
            return
        }
        addFromUris(listOf(Uri.fromFile(pending)), deleteSources = listOf(pending), editAfter = true)
    }

    fun addFromGallery(uris: List<Uri>) = addFromUris(uris, deleteSources = emptyList(), editAfter = false)

    private fun addFromUris(uris: List<Uri>, deleteSources: List<File>, editAfter: Boolean) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var failed = 0
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        // EXIF 방향을 반영해 바로 세운 사본을 둔다. 원근 보정 상한과 같은 크기로 줄인다.
                        val bytes = ImageImport.loadAsJpeg(app, uri, maxSide = Perspective.MAX_LONG_SIDE)
                        val file = File(dir, "page-${System.nanoTime()}.jpg").apply { writeBytes(bytes) }
                        // 문서 모서리를 자동으로 찾는다. 확신이 없으면 사진 전체로 두고 사용자가 맞춘다.
                        val corners = runCatching { AutoCorners.detect(file) }.getOrNull() ?: ScanPage.FULL
                        ScanPage(file.absolutePath, corners)
                    }.onFailure { failed++ }.getOrNull()
                }.also { deleteSources.forEach(File::delete) }
            }
            update { s ->
                val pages = s.pages + added
                s.copy(
                    pages = pages,
                    editing = if (editAfter && added.isNotEmpty()) pages.size - 1 else s.editing,
                    message = if (failed > 0) "사진 ${failed}장을 읽지 못했어요." else null,
                )
            }
        }
    }

    fun edit(index: Int?) = update { it.copy(editing = index) }

    fun setCorners(index: Int, corners: List<NormPoint>) = update { s ->
        s.copy(pages = s.pages.mapIndexed { i, p -> if (i == index) p.copy(corners = corners) else p })
    }

    /** 사진을 시계 방향으로 90도 돌리고 모서리를 다시 찾는다(못 찾으면 사진 전체). */
    fun rotate(index: Int) {
        val page = _state.value.pages.getOrNull(index) ?: return
        viewModelScope.launch {
            val corners = withContext(Dispatchers.IO) {
                val src = BitmapFactory.decodeFile(page.file) ?: return@withContext null
                val turned = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(90f) }, true)
                File(page.file).outputStream().use { turned.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                src.recycle()
                turned.recycle()
                runCatching { AutoCorners.detect(File(page.file)) }.getOrNull() ?: ScanPage.FULL
            } ?: return@launch
            // 같은 파일을 고쳐 썼으니 rev를 올려 미리보기가 다시 읽게 한다
            update { s -> s.copy(pages = s.pages.mapIndexed { i, p -> if (i == index) ScanPage(p.file, corners, p.rev + 1) else p }) }
        }
    }

    fun remove(index: Int) = update { s ->
        s.pages.getOrNull(index)?.let { File(it.file).delete() }
        s.copy(pages = s.pages.filterIndexed { i, _ -> i != index }, editing = null)
    }

    fun setOcr(enabled: Boolean) = update { it.copy(ocrEnabled = enabled) }

    fun setWhiten(enabled: Boolean) = update { it.copy(whitenEnabled = enabled) }

    fun consumeMessage() = update { it.copy(message = null) }

    fun consumeResult() {
        _result.value = null
    }

    /** 모든 페이지를 펴고(인식이 켜져 있으면 OCR까지) 하나의 PDF로 만든다. */
    fun build() {
        val s = _state.value
        if (s.pages.isEmpty() || s.progress != null) return
        update { it.copy(progress = 0 to s.pages.size) }
        viewModelScope.launch {
            val target = DocumentFiles.newOpenFile(app)
            val flatFiles = mutableListOf<File>()
            try {
                // 1) 원근 보정
                withContext(Dispatchers.IO) {
                    s.pages.forEachIndexed { i, page ->
                        val src = BitmapFactory.decodeFile(page.file) ?: error("사진을 읽지 못했어요")
                        val quad = page.corners.map { PointF(it.x * src.width, it.y * src.height) }
                        val warped = Perspective.warp(src, quad)
                        src.recycle()
                        val flat = if (s.whitenEnabled) Illumination.whitenPaper(warped).also { warped.recycle() } else warped
                        flatFiles += File(dir, "flat-$i-${System.nanoTime()}.jpg").apply {
                            outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                        }
                        flat.recycle()
                    }
                }
                // 2) 인식해 검색 가능한 PDF, 또는 이미지만 담은 PDF
                if (s.ocrEnabled) {
                    val dataPath = withContext(Dispatchers.IO) { TessData.install(app) }
                    val engine = OcrEngine(dataPath)
                    try {
                        engine.createSearchablePdf(flatFiles, target) { done -> update { it.copy(progress = done to s.pages.size) } }
                    } finally {
                        engine.close()
                    }
                } else {
                    ImagesToPdf.create(flatFiles.map { it.readBytes() }, target)
                }
                dir.listFiles()?.forEach { it.delete() }
                val name = "스캔_" + java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date()) + ".pdf"
                _result.value = ScanResult(target, name, s.pages.size)
                update { ScanUiState() }
            } catch (e: Exception) {
                DocumentFiles.discard(target)
                flatFiles.forEach(File::delete)
                update { it.copy(progress = null, message = "PDF를 만들지 못했어요.") }
            } catch (e: OutOfMemoryError) {
                DocumentFiles.discard(target)
                flatFiles.forEach(File::delete)
                update { it.copy(progress = null, message = "사진이 너무 커서 처리하지 못했어요.") }
            }
        }
    }

    private fun update(change: (ScanUiState) -> ScanUiState) {
        _state.update(change)
        persist(_state.value)
    }

    private fun persist(s: ScanUiState) {
        saved[KEY_ACTIVE] = s.active
        saved[KEY_PAGES] = ArrayList(s.pages.map { it.serialize() })
        saved[KEY_OCR] = s.ocrEnabled
        saved[KEY_WHITEN] = s.whitenEnabled
    }

    private fun restore(): ScanUiState {
        val pages = saved.get<ArrayList<String>>(KEY_PAGES).orEmpty()
            .mapNotNull(ScanPage::deserialize)
            .filter { File(it.file).exists() }
        return ScanUiState(
            active = saved.get<Boolean>(KEY_ACTIVE) ?: false,
            pages = pages,
            ocrEnabled = saved.get<Boolean>(KEY_OCR) ?: true,
            whitenEnabled = saved.get<Boolean>(KEY_WHITEN) ?: true,
        )
    }

    private companion object {
        const val KEY_ACTIVE = "scan.active"
        const val KEY_PAGES = "scan.pages"
        const val KEY_OCR = "scan.ocr"
        const val KEY_WHITEN = "scan.whiten"
        const val KEY_PENDING = "scan.pending"
    }
}
