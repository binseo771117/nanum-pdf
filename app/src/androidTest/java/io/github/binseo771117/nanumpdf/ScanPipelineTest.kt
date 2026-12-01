// 원근 왜곡된 문서 사진을 알려진 모서리로 펴고(조명 보정 끔/켬) OCR까지 돌려, 바로 세운 촬영본 수준의 인식률이 나오는지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.BitmapFactory
import android.graphics.PointF
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.ocr.OcrEngine
import io.github.binseo771117.nanumpdf.ocr.TessData
import io.github.binseo771117.nanumpdf.scan.Illumination
import io.github.binseo771117.nanumpdf.scan.Perspective
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.Normalizer

@RunWith(AndroidJUnit4::class)
class ScanPipelineTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val assets = instrumentation.context.assets
    private val target = instrumentation.targetContext

    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).replace(Regex("\\s+"), "")

    private fun editDistance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    @Test
    fun perspectivePhotos_afterWarp_readLikeRectifiedPhotos() = run(whiten = false)

    /** 앱 기본값(종이 하얗게 켬)에서도 인식률이 나빠지지 않아야 한다 */
    @Test
    fun perspectivePhotos_afterWarpAndWhitening_readLikeRectifiedPhotos() = run(whiten = true)

    private fun run(whiten: Boolean) = runBlocking {
        val corners = JSONObject(assets.open("scan/corners.json").bufferedReader().readText())
        val outDir = File(target.getExternalFilesDir(null), "scan-pipeline").apply { deleteRecursively(); mkdirs() }
        val engine = OcrEngine(TessData.install(target))
        var totalEdits = 0
        var totalChars = 0
        val report = StringBuilder()
        for (name in corners.keys()) {
            val arr = corners.getJSONArray(name)
            val quad = (0 until 4).map { arr.getJSONArray(it).let { p -> PointF(p.getDouble(0).toFloat(), p.getDouble(1).toFloat()) } }
            val photo = assets.open("scan/$name").use { BitmapFactory.decodeStream(it) }
            val warped = Perspective.warp(photo, quad)
            val flat = if (whiten) Illumination.whitenPaper(warped) else warped
            val text = engine.recognize(flat).text
            val doc = name.substringAfter("__").substringBeforeLast('.')
            val truth = assets.open("scan/$doc.txt").bufferedReader().readText()
            val edits = editDistance(norm(text), norm(truth))
            totalEdits += edits
            totalChars += norm(truth).length
            report.append("$doc\t${"%.1f".format(edits * 100f / norm(truth).length)}%\n")
            File(outDir, "tess_fast_warp__photo_perspective__$doc.txt").writeText(text)
        }
        engine.close()
        val cer = totalEdits * 100f / totalChars
        android.util.Log.i("ScanPipelineTest", "whiten=$whiten CER=${"%.2f".format(cer)}% $report")
        File(outDir, if (whiten) "report_whiten.tsv" else "report.tsv").writeText(report.append("전체\t${"%.1f".format(cer)}%\n").toString())
        // 펴지 않은 원근 사진은 8.8%였다. 바로 세운 촬영본 수준(약 1~3%)이면 통과로 본다.
        assertTrue("원근 보정 후 CER ${"%.1f".format(cer)}%\n$report", cer < 4f)
    }
}
