// 모서리 자동 검출: 합성 촬영 사진에서 정답 모서리와의 거리, 못 찾을 때는 틀린 답 대신 null인지 검증
package io.github.binseo771117.nanumpdf

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.scan.AutoCorners
import io.github.binseo771117.nanumpdf.scan.CornerDetector
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.hypot

@RunWith(AndroidJUnit4::class)
class CornerDetectorTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val assets = instrumentation.context.assets

    private class Case(val file: File, val truth: List<Pair<Double, Double>>)

    /** 정답 파일(이름 → [TL, TR, BR, BL] 픽셀)과 사진을 읽는다. 사진은 앱과 같은 경로로 읽도록 파일로 복사한다. */
    private fun cases(dir: String, truthFile: String): List<Case> {
        val json = JSONObject(assets.open("$dir/$truthFile").bufferedReader().readText())
        return json.keys().asSequence().toList().sorted().map { name ->
            val file = File(instrumentation.targetContext.cacheDir, "corners-$name")
            assets.open("$dir/$name").use { i -> file.outputStream().use { i.copyTo(it) } }
            val arr = json.getJSONArray(name)
            Case(file, (0 until 4).map { arr.getJSONArray(it).let { p -> p.getDouble(0) to p.getDouble(1) } })
        }
    }

    /** 정답과 가장 먼 모서리까지의 거리(사진 대각선 대비 비율). null이면 못 찾음. */
    private fun error(case: Case): Double? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            .also { BitmapFactory.decodeFile(case.file.path, it) }
        val w = bounds.outWidth.toDouble()
        val h = bounds.outHeight.toDouble()
        val found = AutoCorners.detect(case.file) ?: return null
        val diagonal = hypot(w, h)
        return found.zip(case.truth).maxOf { (p, t) ->
            hypot(p.x * w - t.first.coerceIn(0.0, w), p.y * h - t.second.coerceIn(0.0, h)) / diagonal
        }
    }

    private fun check(cases: List<Case>, mayDecline: Set<String>) {
        val report = StringBuilder()
        var failed = false
        for (case in cases) {
            val err = error(case)
            val name = case.file.name.removePrefix("corners-")
            val line = if (err == null) "못 찾음" else "최대 오차 ${"%.2f".format(err * 100)}%"
            report.appendLine("$name: $line")
            when {
                err == null && name !in mayDecline -> failed = true
                err != null && err > TOLERANCE -> failed = true // 틀린 모서리는 어떤 경우에도 안 된다
            }
        }
        Log.i("CornerDetectorTest", report.toString())
        if (failed) fail("허용 오차 ${TOLERANCE * 100}%\n$report")
    }

    @Test
    fun paperOnVariousBackgrounds() = check(
        cases("corners", "truth.json"),
        // 찾지 못해도 되는 경우(틀리지만 않으면). 체크무늬 식탁보는 흰 칸이 종이에 붙고, 종이 가장자리에 닿은
        // 어두운 머리띠는 밝기만으로는 종이 안쪽 경계와 구분되지 않는다(바깥이 바탕과 달라 검증에서 거른다).
        mayDecline = setOf("checker_cloth.jpg", "gray_dark_header.jpg"),
    )

    @Test
    fun paperTouchingTheFrame() = check(cases("scan", "corners.json"), mayDecline = emptySet())

    @Test
    fun plainImagesWithoutPaper_returnNull() {
        val w = 300
        val h = 400
        // 고른 회색, 위아래 밝기 차이만 있는 그라데이션
        val flat = IntArray(w * h) { 128 }
        val gradient = IntArray(w * h) { i -> 60 + (i / w) * 150 / h }
        assertTrue(CornerDetector.detect(flat, w, h) == null)
        assertTrue(CornerDetector.detect(gradient, w, h) == null)
    }

    private companion object {
        /** 대각선의 1.5%: 1200x1600 사진에서 30px, 앱 편집기 손잡이 반지름 정도 */
        const val TOLERANCE = 0.015
    }
}
