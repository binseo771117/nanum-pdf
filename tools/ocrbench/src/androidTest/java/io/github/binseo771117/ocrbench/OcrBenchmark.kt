// 같은 이미지를 ML Kit(한국어)과 Tesseract(fast/best × 원본/전처리)로 인식해 원문 출력과 처리 시간을 파일로 남기는 측정기
package io.github.binseo771117.ocrbench

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class OcrBenchmark {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val assets = instrumentation.context.assets
    private val target = instrumentation.targetContext

    /** 결과 폴더. adb pull 로 바로 꺼낼 수 있는 앱 전용 외부 저장소. */
    private val outDir = File(target.getExternalFilesDir(null), "ocrbench")

    /** -e only <문자열> 로 이미지 이름을 걸러 일부만 돌릴 수 있다(사전 점검용). */
    private val filter: String? = InstrumentationRegistry.getArguments().getString("only")

    /** -e lang kor 처럼 Tesseract 언어 조합을 바꿔 돌린다(기본 kor+eng). 영어 모델을 빼도 되는지 볼 때 쓴다. */
    private val tessLang: String = InstrumentationRegistry.getArguments().getString("lang") ?: "kor+eng"

    /** -e variants fast,best,mix 처럼 학습 데이터 조합을 고른다. mix = 한국어 best + 영어 fast(용량 절충안). */
    /** -e psm 3 처럼 페이지 분할 모드를 바꾼다(기본 6 = 단일 블록). */
    private val tessPsm: Int =
        InstrumentationRegistry.getArguments().getString("psm")?.toInt() ?: TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK

    private val tessVariants: List<String> =
        (InstrumentationRegistry.getArguments().getString("variants") ?: "fast,best").split(",")

    private fun interface Engine {
        fun recognize(bitmap: Bitmap): String
    }

    @Test
    fun run() {
        outDir.deleteRecursively()
        outDir.mkdirs()
        val images = assets.list("images")!!.sorted().filter { filter == null || filter in it }

        val mlkit = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        val engines = linkedMapOf<String, Engine>(
            "mlkit" to Engine { bmp -> mlkitText(mlkit, bmp) },
        )
        val tessApis = mutableListOf<TessBaseAPI>()
        for (variant in tessVariants) {
            val dataPath = installTessdata(variant)
            for (prep in listOf(false, true)) {
                val api = TessBaseAPI()
                check(api.init(dataPath, tessLang, TessBaseAPI.OEM_LSTM_ONLY)) { "Tesseract 초기화 실패: $variant" }
                // 자동 분할(PSM 3)은 깨끗한 한국어 문서도 조각내서(사전 점검 결과) 단일 블록(PSM 6)으로 고정한다
                api.pageSegMode = tessPsm
                if (prep) {
                    api.setVariable("user_defined_dpi", "300")
                    // 그림자처럼 고르지 않은 조명에서는 전역 Otsu 이진화가 어두운 쪽 글자를 통째로 날린다(1차 측정).
                    // 스캔 앱이 실제로 하는 지역 적응형 이진화(Sauvola)를 쓴다. 0=Otsu, 1=LeptonicaOtsu, 2=Sauvola
                    api.setVariable("thresholding_method", "2")
                }
                tessApis += api
                engines["tess_${variant}_${if (prep) "prep" else "raw"}"] = Engine { bmp ->
                    val input = if (prep) preprocess(bmp) else bmp
                    api.setImage(input)
                    api.getUTF8Text().orEmpty().also { api.clear() }
                }
            }
        }

        // 첫 호출에 모델 로딩 시간이 섞이지 않게 한 번씩 미리 돌린다
        load(images.first()).let { bmp -> engines.values.forEach { it.recognize(bmp) } }

        val tsv = StringBuilder("engine\timage\tms\n")
        for (name in images) {
            val bmp = load(name)
            for ((engine, e) in engines) {
                val start = SystemClock.elapsedRealtime()
                val text = e.recognize(bmp)
                val ms = SystemClock.elapsedRealtime() - start
                File(outDir, "${engine}__${name.substringBeforeLast('.')}.txt").writeText(text)
                tsv.append("$engine\t$name\t$ms\n")
                Log.i(TAG, "$engine $name ${ms}ms")
            }
        }
        File(outDir, "timings.tsv").writeText(tsv.toString())
        tessApis.forEach { it.recycle() }
        mlkit.close()
        Log.i(TAG, "완료: ${outDir.absolutePath}")
    }

    /**
     * 설정 점검용: 깨끗한 이미지 한 장을 언어·페이지 분할 모드 조합별로 Tesseract fast에 넣어 본다.
     * -e class io.github.binseo771117.ocrbench.OcrBenchmark#probe 로 따로 실행한다.
     */
    @Test
    fun probe() {
        val dir = File(target.getExternalFilesDir(null), "probe").apply { deleteRecursively(); mkdirs() }
        val name = filter ?: "scan_gothic__doc1_notice.png"
        val bmp = load(assets.list("images")!!.first { name in it })
        val dataPath = installTessdata("fast")
        for (lang in listOf("kor", "kor+eng", "eng+kor")) {
            for (psm in listOf(3, 4, 6)) {
                val api = TessBaseAPI()
                check(api.init(dataPath, lang, TessBaseAPI.OEM_LSTM_ONLY))
                api.pageSegMode = psm
                api.setImage(bmp)
                File(dir, "${lang}_psm$psm.txt").writeText(api.getUTF8Text().orEmpty())
                api.recycle()
            }
        }
    }

    private fun load(name: String): Bitmap =
        assets.open("images/$name").use { BitmapFactory.decodeStream(it) }
            .copy(Bitmap.Config.ARGB_8888, false)

    /**
     * ML Kit은 영수증의 품목·수량·금액을 따로 떨어진 줄로 돌려준다. 앱이 하듯이 세로 위치가 겹치는 줄을
     * 한 행으로 묶고, 행 안에서는 왼쪽부터 이어 붙인다. 이렇게 해야 읽는 순서가 인식 오류로 잡히지 않는다.
     */
    private fun mlkitText(recognizer: TextRecognizer, bmp: Bitmap): String {
        val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)))
        val lines = result.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }
            .sortedBy { it.boundingBox!!.centerY() }
        val rows = mutableListOf<MutableList<Text.Line>>()
        for (line in lines) {
            val row = rows.lastOrNull()
            val rowBox = row?.first()?.boundingBox
            if (rowBox != null && abs(line.boundingBox!!.centerY() - rowBox.centerY()) < rowBox.height() / 2) {
                row.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }
        return rows.joinToString("\n") { row -> row.sortedBy { it.boundingBox!!.left }.joinToString(" ") { it.text } }
    }

    /** 앱이 실제로 할 법한 기본 전처리: 회색조로 바꾸고, 폭이 2000px보다 작으면 최대 3배까지 키운다. */
    private fun preprocess(src: Bitmap): Bitmap {
        val factor = if (src.width < 2000) minOf(3f, 2000f / src.width) else 1f
        val w = (src.width * factor).toInt()
        val h = (src.height * factor).toInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        Canvas(out).apply {
            scale(factor, factor)
            drawBitmap(src, 0f, 0f, paint)
        }
        return out
    }

    /** 테스트 APK assets의 학습 데이터를 Tesseract가 읽을 수 있는 <dataPath>/tessdata/ 로 복사한다. */
    private fun installTessdata(variant: String): String {
        val root = File(target.filesDir, "tess_$variant")
        val dir = File(root, "tessdata").apply { mkdirs() }
        // 파일 이름별 출처 폴더. mix는 한국어만 best, 영어는 fast에서 가져온다.
        val sources = if (variant == "mix") {
            mapOf("kor.traineddata" to "tessdata_best", "eng.traineddata" to "tessdata_fast")
        } else {
            assets.list("tessdata_$variant")!!.associateWith { "tessdata_$variant" }
        }
        for ((file, folder) in sources) {
            val dst = File(dir, file)
            if (!dst.exists()) assets.open("$folder/$file").use { input -> dst.outputStream().use { input.copyTo(it) } }
        }
        return root.absolutePath
    }

    private companion object {
        const val TAG = "OCRBENCH"
    }
}
