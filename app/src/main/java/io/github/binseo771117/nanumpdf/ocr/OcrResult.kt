// OCR 결과 모델(줄·어절·픽셀 위치)과, Tesseract의 잘게 쪼갠 단어 조각을 띄어쓰기 기준 어절로 다시 묶는 도구
package io.github.binseo771117.nanumpdf.ocr

import android.graphics.Rect

/** 한 어절과 그 위치(원본 이미지 픽셀). */
data class OcrWord(val text: String, val box: Rect)

/** 한 줄. [box]는 줄 전체 위치다. */
data class OcrLine(val box: Rect, val words: List<OcrWord>)

data class OcrPage(val widthPx: Int, val heightPx: Int, val lines: List<OcrLine>) {
    val text: String get() = lines.joinToString("\n") { line -> line.words.joinToString(" ") { it.text } }
}

/** Tesseract가 돌려준 단어 조각 하나와 그 조각이 속한 줄. */
data class RawPiece(val text: String, val box: Rect, val lineIndex: Int, val lineBox: Rect)

object WordGrouping {
    /**
     * 한국어에서 Tesseract의 "단어"는 어절보다 작은 조각이다(예: `수`,`수`,`료`,`는`). 띄어쓰기는 전체 텍스트
     * 출력([fullText], `GetUTF8Text`)에만 제대로 반영되므로, 조각을 그 텍스트에 차례로 맞춰 보며 조각 사이에
     * 공백이 없으면 한 어절로 묶는다. 맞지 않는 조각을 만나면 그 자리에서 새 어절로 시작해 다시 맞춘다.
     */
    fun group(pieces: List<RawPiece>, fullText: String): List<OcrLine> {
        val lines = mutableListOf<OcrLine>()
        var cursor = 0
        var currentLine = -1
        var lineBox = Rect()
        val words = mutableListOf<OcrWord>()
        var groupText = StringBuilder()
        var groupBox: Rect? = null
        // 직전 조각이 전체 텍스트에 맞지 않았으면 다음 조각은 그것과 붙이지 않는다
        var previousMismatched = false

        fun closeWord() {
            groupBox?.let { if (groupText.isNotBlank()) words += OcrWord(groupText.toString(), it) }
            groupText = StringBuilder()
            groupBox = null
        }

        fun closeLine() {
            closeWord()
            if (words.isNotEmpty()) lines += OcrLine(Rect(lineBox), words.toList())
            words.clear()
        }

        for (piece in pieces) {
            if (piece.text.isBlank()) continue
            if (piece.lineIndex != currentLine) {
                closeLine()
                currentLine = piece.lineIndex
                lineBox = piece.lineBox
            }
            // 조각 앞의 공백을 건너뛴다. 공백이 있었으면 새 어절이다.
            val start = cursor
            while (cursor < fullText.length && fullText[cursor].isWhitespace()) cursor++
            val spaced = cursor > start
            val matches = fullText.startsWith(piece.text, cursor)
            if (spaced || !matches || previousMismatched) closeWord()
            previousMismatched = !matches
            cursor = if (matches) {
                cursor + piece.text.length
            } else {
                // 다시 맞출 곳을 찾는다. 못 찾으면 커서는 그대로 두고 이 조각만 따로 쓴다.
                val found = fullText.indexOf(piece.text, cursor)
                if (found >= 0) found + piece.text.length else cursor
            }
            groupText.append(piece.text)
            groupBox = groupBox?.apply { union(piece.box) } ?: Rect(piece.box)
        }
        closeLine()
        return lines
    }
}
