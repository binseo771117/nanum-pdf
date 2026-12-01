// 스캔 ViewModel: 사진 → 모서리 → 검색 가능한 PDF, 프로세스 종료 후 저장 상태 복원, 참조 없는 사진만 정리하는지 검증
package io.github.binseo771117.nanumpdf

import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.pdf.PdfEditor
import io.github.binseo771117.nanumpdf.scan.NormPoint
import io.github.binseo771117.nanumpdf.ui.ScanUiState
import io.github.binseo771117.nanumpdf.ui.ScanViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ScanViewModelTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val assets = instrumentation.context.assets

    private fun newVm(handle: SavedStateHandle): ScanViewModel {
        lateinit var vm: ScanViewModel
        instrumentation.runOnMainSync { vm = ScanViewModel(app, handle) }
        return vm
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun ScanViewModel.await(predicate: (ScanUiState) -> Boolean): ScanUiState =
        runBlocking { withTimeout(120_000) { state.first(predicate) } }

    private fun assetFile(name: String): File =
        File(app.cacheDir, "test-$name").apply { assets.open("scan/$name").use { i -> outputStream().use { i.copyTo(it) } } }

    @Test
    fun photosWithCorners_becomeSearchablePdf() {
        val vm = newVm(SavedStateHandle())
        onMain { vm.cancel(); vm.start() }
        val names = listOf("photo_perspective__doc1_notice.jpg", "photo_perspective__doc3_minutes.jpg")
        onMain { vm.addFromGallery(names.map { Uri.fromFile(assetFile(it)) }) }
        val loaded = vm.await { it.pages.size == 2 }

        // 사진 크기는 가져올 때 바뀌지 않으므로(긴 변 1726 < 3000) 생성기가 계산한 모서리를 정규화해 넣는다
        val corners = JSONObject(assets.open("scan/corners.json").bufferedReader().readText())
        names.forEachIndexed { i, name ->
            val (w, h) = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                .also { android.graphics.BitmapFactory.decodeFile(loaded.pages[i].file, it) }.let { it.outWidth to it.outHeight }
            val arr = corners.getJSONArray(name)
            onMain {
                vm.setCorners(i, (0 until 4).map { j ->
                    arr.getJSONArray(j).let { NormPoint(it.getDouble(0).toFloat() / w, it.getDouble(1).toFloat() / h) }
                })
            }
        }
        onMain { vm.build() }
        val result = runBlocking { withTimeout(180_000) { vm.result.filterNotNull().first() } }
        assertEquals(2, result.pages)
        assertFalse("끝나면 스캔 화면을 닫는다", vm.state.value.active)

        runBlocking {
            val pdf = PdfEditor.open(result.file)
            assertEquals(2, pdf.pageCount())
            val text = pdf.pageText(0) + pdf.pageText(1)
            assertTrue("인식 텍스트: $text", "주민센터" in text && "회의록" in text)
            assertTrue("검색", pdf.search(0, "여권").isNotEmpty())
            pdf.close()
        }
        assertTrue("스캔 사진은 다 지운다", File(app.cacheDir, "scan").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun addedPhoto_getsDetectedCorners_andBuildsWithoutManualAdjustment() {
        val vm = newVm(SavedStateHandle())
        onMain { vm.cancel(); vm.start() }
        val photo = File(app.cacheDir, "test-wood_tilt.jpg").apply {
            assets.open("corners/wood_tilt.jpg").use { i -> outputStream().use { i.copyTo(it) } }
        }
        onMain { vm.addFromGallery(listOf(Uri.fromFile(photo))) }
        val page = vm.await { it.pages.size == 1 }.pages.single()

        // 생성기 정답(1200x1600 픽셀)과 정규화 좌표로 비교한다. 가져올 때 크기가 바뀌어도 비율은 같다.
        val truth = JSONObject(assets.open("corners/truth.json").bufferedReader().readText()).getJSONArray("wood_tilt.jpg")
        page.corners.forEachIndexed { i, p ->
            val t = truth.getJSONArray(i)
            assertEquals("모서리 $i x", t.getDouble(0).toFloat() / 1200f, p.x, 0.02f)
            assertEquals("모서리 $i y", t.getDouble(1).toFloat() / 1600f, p.y, 0.02f)
        }

        onMain { vm.build() }
        val result = runBlocking { withTimeout(180_000) { vm.result.filterNotNull().first() } }
        runBlocking {
            val pdf = PdfEditor.open(result.file)
            val text = pdf.pageText(0)
            assertTrue("자동 모서리로 편 사진의 인식 텍스트: $text", "주민센터" in text && "수수료" in text)
            pdf.close()
        }
    }

    @Test
    fun processDeath_restoresPages_andCleansOnlyUnreferencedPhotos() {
        val handle = SavedStateHandle()
        val vm = newVm(handle)
        onMain { vm.cancel(); vm.start() }
        onMain { vm.addFromGallery(listOf(Uri.fromFile(assetFile("photo_perspective__doc2_contract.jpg")))) }
        val page = vm.await { it.pages.size == 1 }.pages.single()
        onMain { vm.setCorners(0, listOf(NormPoint(0.1f, 0.1f), NormPoint(0.9f, 0.1f), NormPoint(0.9f, 0.9f), NormPoint(0.1f, 0.9f))) }

        // 카메라가 열린 사이에 죽은 상황: 대기 사진 하나와, 아무도 가리키지 않는 옛 사진 하나
        lateinit var pending: File
        onMain { pending = vm.newCaptureFile() }
        pending.writeBytes(File(page.file).readBytes())
        val orphan = File(app.cacheDir, "scan/page-orphan.jpg").apply { writeText("old") }

        // 같은 저장 상태로 새 ViewModel(프로세스가 다시 살아난 것)
        val restored = newVm(handle)
        val state = restored.state.value
        assertTrue("스캔 화면 상태 유지", state.active)
        assertEquals(1, state.pages.size)
        assertEquals(0.1f, state.pages[0].corners[0].x, 1e-4f)
        assertTrue("페이지 사진은 남긴다", File(page.file).exists())
        assertTrue("대기 중인 촬영 사진은 남긴다", pending.exists())
        assertFalse("참조 없는 사진은 지운다", orphan.exists())

        // 카메라에서 돌아오면 대기 사진이 페이지가 된다
        onMain { restored.onCaptured(true) }
        assertEquals(2, restored.await { it.pages.size == 2 }.pages.size)
        onMain { restored.cancel() }
    }

    @Test
    fun ocrOff_buildsImageOnlyPdf_andRotateTurnsPhotoAndResetsCorners() {
        val vm = newVm(SavedStateHandle())
        onMain { vm.cancel(); vm.start(); vm.setOcr(false) }
        onMain { vm.addFromGallery(listOf(Uri.fromFile(assetFile("photo_perspective__doc4_article.jpg")))) }
        val page = vm.await { it.pages.size == 1 }.pages.single()
        val before = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            .also { android.graphics.BitmapFactory.decodeFile(page.file, it) }

        onMain { vm.setCorners(0, listOf(NormPoint(0.1f, 0.1f), NormPoint(0.9f, 0.1f), NormPoint(0.9f, 0.9f), NormPoint(0.1f, 0.9f))) }
        onMain { vm.rotate(0) }
        val rotated = vm.await { it.pages.single().rev == 1 }.pages.single()
        val after = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            .also { android.graphics.BitmapFactory.decodeFile(rotated.file, it) }
        assertEquals("가로·세로가 바뀐다", before.outWidth, after.outHeight)
        assertEquals(before.outHeight, after.outWidth)
        val expected = io.github.binseo771117.nanumpdf.scan.AutoCorners.detect(File(rotated.file)) ?: io.github.binseo771117.nanumpdf.scan.ScanPage.FULL
        assertEquals("돌린 사진에서 모서리를 다시 찾는다(손으로 맞춘 값은 버린다)", expected, rotated.corners)
        assertFalse(rotated.corners.first().x == 0.1f)

        onMain { vm.build() }
        val result = runBlocking { withTimeout(60_000) { vm.result.filterNotNull().first() } }
        runBlocking {
            val pdf = PdfEditor.open(result.file)
            assertEquals(1, pdf.pageCount())
            assertEquals("글자 인식을 껐으면 텍스트 층이 없다", "", pdf.pageText(0).trim())
            pdf.close()
        }
    }
}
