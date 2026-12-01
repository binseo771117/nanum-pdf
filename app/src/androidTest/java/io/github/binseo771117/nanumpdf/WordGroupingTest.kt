// Tesseract의 단어 조각을 전체 텍스트의 띄어쓰기에 맞춰 어절로 묶는 규칙 검증
package io.github.binseo771117.nanumpdf

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.binseo771117.nanumpdf.ocr.RawPiece
import io.github.binseo771117.nanumpdf.ocr.WordGrouping
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WordGroupingTest {

    private fun pieces(line: Int, vararg texts: String): List<RawPiece> {
        val lineBox = Rect(0, line * 100, 1000, line * 100 + 50)
        return texts.mapIndexed { i, t -> RawPiece(t, Rect(i * 60, line * 100, i * 60 + 50, line * 100 + 50), line, lineBox) }
    }

    @Test
    fun piecesWithoutSpaceBetweenThem_becomeOneEojeol_withUnionBox() {
        val raw = pieces(0, "수", "수", "료", "는") + pieces(0, "50,000", "원", "입니다").map { it.copy(box = Rect(it.box).apply { offset(300, 0) }) }
        val lines = WordGrouping.group(raw, "수수료는 50,000원입니다\n")

        assertEquals(1, lines.size)
        assertEquals(listOf("수수료는", "50,000원입니다"), lines[0].words.map { it.text })
        assertEquals(Rect(0, 0, 230, 50), lines[0].words[0].box)
    }

    @Test
    fun linesAreKeptApart() {
        val raw = pieces(0, "주", "민", "센터", "이용") + pieces(1, "민원", "창구")
        val lines = WordGrouping.group(raw, "주민센터 이용\n민원 창구\n")
        assertEquals(listOf("주민센터", "이용"), lines[0].words.map { it.text })
        assertEquals(listOf("민원", "창구"), lines[1].words.map { it.text })
    }

    @Test
    fun mismatchedPiece_startsNewWord_andResyncs() {
        // 전체 텍스트에 없는 조각이 끼어도 뒤 조각들은 다시 맞춰진다
        val raw = pieces(0, "가", "X", "나", "다")
        val lines = WordGrouping.group(raw, "가 나다\n")
        assertEquals(listOf("가", "X", "나다"), lines[0].words.map { it.text })
    }
}
