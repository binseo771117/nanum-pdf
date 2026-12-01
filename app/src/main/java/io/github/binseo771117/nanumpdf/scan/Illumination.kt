// 펴진 문서 사진의 그림자·고르지 않은 조명을 걷어 종이를 하얗게 만든다(칸별 종이 밝기 추정 → 부드럽게 → 나누기)
package io.github.binseo771117.nanumpdf.scan

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object Illumination {

    /** 종이 밝기를 추정하는 칸 크기(px). 글자보다 커야 칸마다 종이가 섞인다. */
    private const val BLOCK = 48

    /** 칸 안에서 이 비율보다 밝은 픽셀을 종이로 본다(글자·노이즈를 피한 상위 밝기). */
    private const val PAPER_PERCENTILE = 0.90f

    /** 종이를 맞출 목표 밝기 */
    private const val TARGET = 245f

    /** 사진·도장처럼 원래 어두운 영역을 과하게 밝히지 않도록 밝기 배율을 제한한다. */
    private const val MAX_GAIN = 2.5f

    /** 이웃 종이보다 이 비율 아래로 어두운 칸은 종이가 아니라 어두운 내용(머리띠·사진)으로 본다. */
    private const val NON_PAPER_RATIO = 0.7f

    /**
     * [src]와 같은 크기의 보정된 새 비트맵을 돌려준다. 색은 세 채널에 같은 배율을 곱해 색조를 유지한다.
     * 칸의 종이 밝기를 구해 3x3으로 두 번 흐리고, 픽셀마다 이웃 칸 사이를 선형 보간해 경계가 보이지 않게 한다.
     */
    fun whitenPaper(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val gw = (w + BLOCK - 1) / BLOCK
        val gh = (h + BLOCK - 1) / BLOCK
        var paper = fillNonPaper(estimatePaper(src, gw, gh), gw, gh)
        repeat(2) { paper = smooth(paper, gw, gh) }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            src.getPixels(row, 0, w, 0, y, w, 1)
            // 칸 중심 기준 세로 보간 위치
            val gy = ((y + 0.5f) / BLOCK - 0.5f).coerceIn(0f, (gh - 1).toFloat())
            val y0 = gy.toInt()
            val y1 = min(y0 + 1, gh - 1)
            val fy = gy - y0
            for (x in 0 until w) {
                val gx = ((x + 0.5f) / BLOCK - 0.5f).coerceIn(0f, (gw - 1).toFloat())
                val x0 = gx.toInt()
                val x1 = min(x0 + 1, gw - 1)
                val fx = gx - x0
                val top = paper[y0 * gw + x0] * (1 - fx) + paper[y0 * gw + x1] * fx
                val bottom = paper[y1 * gw + x0] * (1 - fx) + paper[y1 * gw + x1] * fx
                val bg = max(1f, top * (1 - fy) + bottom * fy)
                val gain = min(MAX_GAIN, TARGET / bg)
                val p = row[x]
                val r = (((p shr 16) and 0xFF) * gain).roundToInt().coerceAtMost(255)
                val g = (((p shr 8) and 0xFF) * gain).roundToInt().coerceAtMost(255)
                val b = ((p and 0xFF) * gain).roundToInt().coerceAtMost(255)
                row[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }

    /** 칸마다 밝기 히스토그램의 상위 10% 지점(종이 밝기) */
    private fun estimatePaper(src: Bitmap, gw: Int, gh: Int): FloatArray {
        val w = src.width
        val h = src.height
        val hist = Array(gw) { IntArray(256) }
        val counts = IntArray(gw)
        val paper = FloatArray(gw * gh)
        val row = IntArray(w)
        for (by in 0 until gh) {
            hist.forEach { it.fill(0) }
            counts.fill(0)
            for (y in by * BLOCK until min(h, (by + 1) * BLOCK)) {
                src.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val p = row[x]
                    val lum = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
                    hist[x / BLOCK][lum]++
                    counts[x / BLOCK]++
                }
            }
            for (bx in 0 until gw) {
                val limit = counts[bx] * PAPER_PERCENTILE
                var acc = 0
                var level = 255
                for (v in 0..255) {
                    acc += hist[bx][v]
                    if (acc >= limit) { level = v; break }
                }
                paper[by * gw + bx] = level.toFloat()
            }
        }
        return paper
    }

    /**
     * 칸 전체가 머리띠·사진 같은 어두운 내용이면 그 칸의 "종이 밝기"는 실제로는 내용의 밝기라, 그대로 나누면
     * 내용이 씻겨 나간다. 이웃 칸(채운 값 포함) 중 가장 밝은 값보다 30% 넘게 어두운 칸을 종이 아님으로 표시하고
     * 이웃의 종이 밝기로 채운다. 표시는 가장자리에서 안쪽으로 번지므로 큰 영역도 덮는다. 그림자는 칸마다
     * 조금씩만 어두워져 표시되지 않는다.
     */
    private fun fillNonPaper(level: FloatArray, gw: Int, gh: Int): FloatArray {
        val value = level.copyOf()
        val paper = BooleanArray(level.size) { true }
        var changed = true
        var rounds = 0
        while (changed && rounds++ < gw + gh) {
            changed = false
            for (i in level.indices) {
                val ref = neighborMax(value, i, gw, gh)
                if (paper[i] && level[i] < NON_PAPER_RATIO * ref) {
                    paper[i] = false
                    changed = true
                }
                if (!paper[i] && ref > value[i]) value[i] = ref
            }
        }
        return value
    }

    private fun neighborMax(v: FloatArray, i: Int, gw: Int, gh: Int): Float {
        val x = i % gw
        val y = i / gw
        var best = 0f
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val xx = x + dx
            val yy = y + dy
            if (xx in 0 until gw && yy in 0 until gh) best = max(best, v[yy * gw + xx])
        }
        return best
    }

    private fun smooth(src: FloatArray, gw: Int, gh: Int): FloatArray = FloatArray(src.size) { i ->
        val x = i % gw
        val y = i / gw
        var sum = 0f
        var n = 0
        for (dy in -1..1) for (dx in -1..1) {
            val xx = x + dx
            val yy = y + dy
            if (xx in 0 until gw && yy in 0 until gh) { sum += src[yy * gw + xx]; n++ }
        }
        sum / n
    }
}
