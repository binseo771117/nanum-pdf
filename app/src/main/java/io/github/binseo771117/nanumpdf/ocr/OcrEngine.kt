// Tesseract를 전용 스레드 하나에서만 쓰도록 감싸고, 페이지 사진들로 검색 가능한 PDF(이미지 + 보이지 않는 글자 층)를 만드는 엔진
package io.github.binseo771117.nanumpdf.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.googlecode.tesseract.android.TessBaseAPI
import com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
import com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_WORD
import io.github.binseo771117.nanumpdf.pdf.SearchablePage
import io.github.binseo771117.nanumpdf.pdf.SearchablePdfWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

class OcrEngine(private val dataPath: String) {

    private var api: TessBaseAPI? = null

    /** 이미지 한 장을 인식해 줄·어절·위치를 돌려준다. [dpi]는 글자 크기 추정에 쓰는 해상도 힌트다. */
    suspend fun recognize(bitmap: Bitmap, dpi: Int = dpiForA4(bitmap.width, bitmap.height)): OcrPage = onTess {
        val tess = api()
        tess.setVariable("user_defined_dpi", dpi.coerceIn(70, 600).toString())
        tess.setImage(bitmap)
        try {
            val fullText = tess.getUTF8Text().orEmpty()
            val pieces = mutableListOf<RawPiece>()
            val it = tess.resultIterator ?: return@onTess OcrPage(bitmap.width, bitmap.height, emptyList())
            try {
                it.begin()
                var line = -1
                var lineBox = android.graphics.Rect()
                do {
                    if (it.isAtBeginningOf(RIL_TEXTLINE)) {
                        line++
                        lineBox = it.getBoundingRect(RIL_TEXTLINE)
                    }
                    val text = it.getUTF8Text(RIL_WORD) ?: continue
                    pieces += RawPiece(text, it.getBoundingRect(RIL_WORD), line, lineBox)
                } while (it.next(RIL_WORD))
            } finally {
                it.delete()
            }
            OcrPage(bitmap.width, bitmap.height, WordGrouping.group(pieces, fullText))
        } finally {
            tess.clear()
        }
    }

    /**
     * [pages]의 JPEG 파일을 한 쪽씩 인식해 [target]에 검색 가능한 PDF를 쓴다. 각 쪽 이미지는 JPEG 그대로 들어가고
     * 그 위에 어절이 보이지 않는 글자로 놓인다. 쪽 크기는 이미지 긴 변이 A4 긴 변이 되도록 정한다.
     */
    suspend fun createSearchablePdf(pages: List<File>, target: File, onProgress: (done: Int) -> Unit = {}) {
        require(pages.isNotEmpty()) { "페이지가 없습니다" }
        val result = pages.mapIndexed { i, jpeg ->
            // 파일 읽기는 호출자(보통 메인 스레드)가 아니라 IO 스레드에서 한다
            val bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(jpeg.absolutePath) }
                ?: error("이미지를 읽지 못했습니다: ${jpeg.name}")
            val ocr = recognize(bitmap)
            bitmap.recycle()
            onProgress(i + 1)
            SearchablePage(jpeg, ocr, dpiForA4(ocr.widthPx, ocr.heightPx))
        }
        val font = withContext(Dispatchers.IO) { File(dataPath, "tessdata/pdf.ttf").readBytes() }
        SearchablePdfWriter.write(result, font, target)
    }

    /** 인식기를 내린다. 학습 데이터가 메모리에서 빠진다. */
    suspend fun close() = onTess {
        api?.recycle()
        api = null
    }

    private fun api(): TessBaseAPI = api ?: TessBaseAPI().also {
        check(it.init(dataPath, TessData.LANGUAGES, TessBaseAPI.OEM_LSTM_ONLY)) { "OCR 엔진을 시작하지 못했습니다" }
        // 자동 분할(PSM 3)은 한국어 문서를 조각내서 단일 블록(PSM 6)으로 고정한다(tools/ocrbench/README.md)
        it.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
        // 그림자·고르지 않은 조명에 강한 지역 적응형 이진화(Sauvola). 0=Otsu, 1=LeptonicaOtsu, 2=Sauvola
        it.setVariable("thresholding_method", "2")
        api = it
    }

    private suspend fun <T> onTess(block: () -> T): T = withContext(dispatcher) { block() }

    companion object {
        private const val A4_LONG_PT = 842f

        /** Tesseract 객체는 스레드 안전하지 않아 모든 호출을 한 스레드로 보낸다. */
        private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "tesseract") }.asCoroutineDispatcher()

        fun dpiForA4(width: Int, height: Int): Int = (max(width, height) * 72f / A4_LONG_PT).roundToInt().coerceIn(70, 600)
    }
}
