// 사진에서 종이 문서의 네 모서리를 찾는다(밝은 영역 → 볼록 껍질 → 최대 사각형 → 경계 검증). 확신이 없으면 null.
package io.github.binseo771117.nanumpdf.scan

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 순수 Kotlin이라 JVM 단위 테스트로 바로 돌릴 수 있다. 잘못 잡은 모서리는 사용자가 하나하나 고쳐야 해서
 * 차라리 못 찾는 편이 낫다. 그래서 검증을 통과하지 못하면 null을 돌려주고, 화면은 사진 전체를 기본값으로 둔다.
 */
object CornerDetector {

    /** 계산용으로 줄인 이미지의 긴 변. 400px이면 모서리 오차가 긴 변의 0.5% 안쪽이다. */
    private const val WORK_SIZE = 400

    /** ARGB 픽셀 배열을 밝기(0~255)로 바꿔 검출한다. */
    fun detectArgb(pixels: IntArray, width: Int, height: Int): List<NormPoint>? {
        val gray = IntArray(pixels.size) { i ->
            val p = pixels[i]
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        return detect(gray, width, height)
    }

    /** [gray]는 행 우선 밝기 배열. 결과는 TL, TR, BR, BL 순서의 0..1 좌표. */
    fun detect(gray: IntArray, width: Int, height: Int): List<NormPoint>? {
        val img = blur(downsample(gray, width, height))
        // 한쪽이 어두운 조명이면 밝은 쪽 바탕이 문턱값을 넘어 종이와 붙는다. 그때는 조명 기울기를 빼고 한 번 더.
        val quad = findQuad(img) ?: findQuad(flatten(img)) ?: return null
        return order(quad).map { (x, y) ->
            NormPoint(((x + 0.5f) / img.w).coerceIn(0f, 1f), ((y + 0.5f) / img.h).coerceIn(0f, 1f))
        }
    }

    private fun findQuad(img: Gray): List<Pt>? {
        val threshold = otsu(img.px)
        val component = largestComponent(img, threshold) ?: return null
        val hull = convexHull(component.edgePoints)
        if (hull.size < 4) return null
        val quad = maxAreaQuad(hull)
        return quad.takeIf { plausible(img, component, hull, it, Background.of(img, threshold)) }
    }

    // ---- 이미지 준비 ----

    private class Gray(val px: IntArray, val w: Int, val h: Int) {
        operator fun get(x: Int, y: Int) = px[y * w + x]
    }

    /** 긴 변이 WORK_SIZE 이하가 되도록 칸 평균으로 줄인다. */
    private fun downsample(src: IntArray, w: Int, h: Int): Gray {
        val f = max(1, (max(w, h) + WORK_SIZE - 1) / WORK_SIZE)
        val sw = w / f
        val sh = h / f
        val out = IntArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            var sum = 0
            for (dy in 0 until f) {
                val row = (y * f + dy) * w + x * f
                for (dx in 0 until f) sum += src[row + dx]
            }
            out[y * sw + x] = sum / (f * f)
        }
        return Gray(out, sw, sh)
    }

    /** 반지름 2 상자 흐림을 두 번(글자·노이즈를 지워 종이를 한 덩어리로 만든다) */
    private fun blur(g: Gray): Gray {
        var cur = g.px
        repeat(2) {
            cur = boxPass(cur, g.w, g.h, horizontal = true)
            cur = boxPass(cur, g.w, g.h, horizontal = false)
        }
        return Gray(cur, g.w, g.h)
    }

    private fun boxPass(src: IntArray, w: Int, h: Int, horizontal: Boolean): IntArray {
        val r = 2
        val out = IntArray(src.size)
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (l in 0 until lines) {
            for (i in 0 until len) {
                var sum = 0
                var n = 0
                for (k in max(0, i - r)..min(len - 1, i + r)) {
                    sum += if (horizontal) src[l * w + k] else src[k * w + l]
                    n++
                }
                out[if (horizontal) l * w + i else i * w + l] = sum / n
            }
        }
        return out
    }

    /**
     * 밝기를 평면 a + bx + cy로 최소제곱 근사해 빼고 평균은 유지한다. 한 방향으로 어두워지는 조명을 없앤다.
     * 종이가 보통 가운데 있어 평면이 종이 쪽으로 크게 치우치지 않는다.
     */
    private fun flatten(img: Gray): Gray {
        // 정규방정식 3x3: [n Σx Σy; Σx Σxx Σxy; Σy Σxy Σyy] [a b c] = [Σv Σxv Σyv]
        var n = 0.0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0; var syy = 0.0
        var sv = 0.0; var sxv = 0.0; var syv = 0.0
        for (y in 0 until img.h) for (x in 0 until img.w) {
            val v = img[x, y].toDouble()
            n++; sx += x; sy += y; sxx += x.toDouble() * x; sxy += x.toDouble() * y; syy += y.toDouble() * y
            sv += v; sxv += x * v; syv += y * v
        }
        val m = arrayOf(doubleArrayOf(n, sx, sy), doubleArrayOf(sx, sxx, sxy), doubleArrayOf(sy, sxy, syy))
        val (a, b, c) = solve3(m, doubleArrayOf(sv, sxv, syv)) ?: return img
        val mean = sv / n
        val out = IntArray(img.px.size) { i ->
            val x = i % img.w
            val y = i / img.w
            (img.px[i] - (a + b * x + c * y - mean)).roundToInt().coerceIn(0, 255)
        }
        return Gray(out, img.w, img.h)
    }

    /** 크라메르 공식 */
    private fun solve3(m: Array<DoubleArray>, r: DoubleArray): List<Double>? {
        fun det(q: Array<DoubleArray>) =
            q[0][0] * (q[1][1] * q[2][2] - q[1][2] * q[2][1]) -
                q[0][1] * (q[1][0] * q[2][2] - q[1][2] * q[2][0]) +
                q[0][2] * (q[1][0] * q[2][1] - q[1][1] * q[2][0])
        val d = det(m)
        if (abs(d) < 1e-9) return null
        return (0 until 3).map { col ->
            det(Array(3) { row -> DoubleArray(3) { k -> if (k == col) r[row] else m[row][k] } }) / d
        }
    }

    /** 문턱값 이하(어두운 쪽) 픽셀의 평균·표준편차. 변 바깥이 정말 바탕인지 비교하는 기준이다. */
    private class Background(val mean: Double, val tolerance: Double) {
        companion object {
            fun of(img: Gray, threshold: Int): Background {
                var n = 0
                var sum = 0.0
                var sq = 0.0
                for (v in img.px) if (v <= threshold) { n++; sum += v; sq += v.toDouble() * v }
                if (n == 0) return Background(0.0, 0.0)
                val mean = sum / n
                val std = kotlin.math.sqrt(max(0.0, sq / n - mean * mean))
                return Background(mean, max(25.0, 2.5 * std))
            }
        }

        fun matches(v: Int) = abs(v - mean) <= tolerance
    }

    private fun otsu(px: IntArray): Int {
        val hist = IntArray(256)
        for (v in px) hist[v.coerceIn(0, 255)]++
        val total = px.size.toDouble()
        var sumAll = 0.0
        for (i in 0..255) sumAll += i * hist[i].toDouble()
        var sumB = 0.0
        var wB = 0.0
        var best = 0.0
        var threshold = 127
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += t * hist[t].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) {
                best = between
                threshold = t
            }
        }
        return threshold
    }

    // ---- 종이 영역 ----

    /** [area]는 행마다 왼쪽 끝~오른쪽 끝 폭의 합. 흐린 글자 줄이 문턱값 아래로 떨어져 생긴 안쪽 구멍은 넓이에 넣는다. */
    private class Component(val area: Int, val edgePoints: List<Pt>)

    private data class Pt(val x: Float, val y: Float)

    /** 문턱값보다 밝은 4-연결 영역 중 가장 큰 것. 각 행의 왼쪽·오른쪽 끝 점을 볼록 껍질 입력으로 모은다. */
    private fun largestComponent(img: Gray, threshold: Int): Component? {
        val w = img.w
        val h = img.h
        val label = IntArray(w * h)
        val queue = IntArray(w * h)
        var bestArea = 0
        var bestLabel = 0
        var next = 0
        for (start in 0 until w * h) {
            if (label[start] != 0 || img.px[start] <= threshold) continue
            next++
            var head = 0
            var tail = 0
            queue[tail++] = start
            label[start] = next
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                if (x > 0) tail = visit(p - 1, next, threshold, img.px, label, queue, tail)
                if (x < w - 1) tail = visit(p + 1, next, threshold, img.px, label, queue, tail)
                if (y > 0) tail = visit(p - w, next, threshold, img.px, label, queue, tail)
                if (y < h - 1) tail = visit(p + w, next, threshold, img.px, label, queue, tail)
            }
            if (tail > bestArea) {
                bestArea = tail
                bestLabel = next
            }
        }
        if (bestLabel == 0) return null
        val points = ArrayList<Pt>()
        var spanArea = 0
        for (y in 0 until h) {
            var left = -1
            var right = -1
            for (x in 0 until w) if (label[y * w + x] == bestLabel) {
                if (left < 0) left = x
                right = x
            }
            if (left >= 0) {
                points += Pt(left.toFloat(), y.toFloat())
                points += Pt(right.toFloat(), y.toFloat())
                spanArea += right - left + 1
            }
        }
        return Component(spanArea, points)
    }

    private fun visit(p: Int, id: Int, threshold: Int, px: IntArray, label: IntArray, queue: IntArray, tail: Int): Int {
        if (label[p] != 0 || px[p] <= threshold) return tail
        label[p] = id
        queue[tail] = p
        return tail + 1
    }

    // ---- 기하 ----

    private fun cross(o: Pt, a: Pt, b: Pt) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    /** Andrew 단조 사슬 */
    private fun convexHull(points: List<Pt>): List<Pt> {
        val sorted = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (sorted.size < 3) return sorted
        val lower = ArrayList<Pt>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0) lower.removeAt(lower.size - 1)
            lower += p
        }
        val upper = ArrayList<Pt>()
        for (p in sorted.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0) upper.removeAt(upper.size - 1)
            upper += p
        }
        return lower.dropLast(1) + upper.dropLast(1)
    }

    private fun area(poly: List<Pt>): Float {
        var s = 0f
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            s += a.x * b.y - b.x * a.y
        }
        return abs(s) / 2
    }

    private fun triangle(a: Pt, b: Pt, c: Pt) = abs(cross(a, b, c)) / 2

    /** 껍질 꼭짓점 중 넷을 골라 넓이가 가장 큰 사각형. i<k를 대각선으로 두고 양쪽에서 가장 먼 점을 고른다. */
    private fun maxAreaQuad(hull: List<Pt>): List<Pt> {
        val n = hull.size
        if (n == 4) return hull
        var best = 0f
        var result = hull.take(4)
        for (i in 0 until n) for (k in i + 2 until n) {
            var bestJ = -1
            var areaJ = 0f
            for (j in i + 1 until k) {
                val a = triangle(hull[i], hull[j], hull[k])
                if (a > areaJ) { areaJ = a; bestJ = j }
            }
            var bestL = -1
            var areaL = 0f
            for (l in (k + 1 until n) + (0 until i)) {
                val a = triangle(hull[k], hull[l], hull[i])
                if (a > areaL) { areaL = a; bestL = l }
            }
            if (bestJ < 0 || bestL < 0) continue
            if (areaJ + areaL > best) {
                best = areaJ + areaL
                result = listOf(hull[i], hull[bestJ], hull[k], hull[bestL])
            }
        }
        return result
    }

    // ---- 검증 ----

    private fun plausible(img: Gray, component: Component, hull: List<Pt>, quad: List<Pt>, background: Background): Boolean {
        val imageArea = img.w * img.h.toFloat()
        val quadArea = area(quad)
        // 너무 작으면 종이가 아니라 밝은 물건일 가능성이 크다
        if (quadArea < imageArea * 0.10f) return false
        // 껍질이 사각형에 가까워야 한다(둥근 덩어리·여러 물체가 이어진 모양은 사각형이 껍질을 다 못 덮는다)
        if (quadArea < area(hull) * 0.92f) return false
        // 밝은 영역이 사각형 안을 거의 채워야 한다(바탕 무늬가 붙어 껍질만 부푼 경우를 거른다)
        if (component.area < quadArea * 0.85f) return false
        // 네 모서리가 모두 사진 모서리면 사진 전체와 같다(검출이라 할 수 없다)
        val margin = max(img.w, img.h) * 0.02f
        val frame = listOf(Pt(0f, 0f), Pt(img.w - 1f, 0f), Pt(img.w - 1f, img.h - 1f), Pt(0f, img.h - 1f))
        if (quad.all { q -> frame.any { hypot(q.x - it.x, q.y - it.y) < margin } }) return false
        // 각 변이 실제 밝기 경계 위에 있어야 한다
        return quad.indices.all { i -> sideSupported(img, quad, i, background) }
    }

    /**
     * 변 위의 점마다 안쪽(사각형 중심 방향)과 바깥쪽 3px 밝기를 비교한다. 바깥이 사진 밖인 점(사진 가장자리에
     * 닿은 변)은 세지 않는다. 사진 안에서 확인한 점의 60% 이상이 "안쪽이 더 밝다"이고, 60% 이상에서 바깥이
     * 바탕 밝기와 비슷해야 한다.
     */
    private fun sideSupported(img: Gray, quad: List<Pt>, i: Int, background: Background): Boolean {
        val a = quad[i]
        val b = quad[(i + 1) % 4]
        val cx = quad.sumOf { it.x.toDouble() }.toFloat() / 4
        val cy = quad.sumOf { it.y.toDouble() }.toFloat() / 4
        val len = hypot(b.x - a.x, b.y - a.y)
        if (len < 1f) return false
        var nx = -(b.y - a.y) / len
        var ny = (b.x - a.x) / len
        val mx = (a.x + b.x) / 2
        val my = (a.y + b.y) / 2
        if ((cx - mx) * nx + (cy - my) * ny < 0) { nx = -nx; ny = -ny } // 안쪽을 향하게
        val d = 3f
        var checked = 0
        var good = 0
        var outsideIsBackground = 0
        val steps = max(8, len.roundToInt() / 2)
        for (s in 1 until steps) {
            val t = s / steps.toFloat()
            // 모서리 근처는 두 변이 섞이므로 가운데 80%만 본다
            if (t < 0.1f || t > 0.9f) continue
            val px = a.x + (b.x - a.x) * t
            val py = a.y + (b.y - a.y) * t
            val ox = (px - nx * d).roundToInt()
            val oy = (py - ny * d).roundToInt()
            val ix = (px + nx * d).roundToInt()
            val iy = (py + ny * d).roundToInt()
            if (ox !in 0 until img.w || oy !in 0 until img.h) continue
            if (ix !in 0 until img.w || iy !in 0 until img.h) continue
            checked++
            if (img[ix, iy] - img[ox, oy] >= 12) good++
            // 바탕 비교는 흐림(약 ±4px)이 섞이지 않는 6px 바깥에서
            val fx = (px - nx * 2 * d).roundToInt().coerceIn(0, img.w - 1)
            val fy = (py - ny * 2 * d).roundToInt().coerceIn(0, img.h - 1)
            if (background.matches(img[fx, fy])) outsideIsBackground++
        }
        // 거의 전부 사진 밖이면 사진 가장자리에 닿은 변으로 본다
        if (checked < steps / 4) return true
        // 바깥이 바탕과 다르면(종이 가장자리의 어두운 띠 등) 종이 안쪽 경계를 잡은 것일 수 있어 믿지 않는다
        return good >= checked * 0.6f && outsideIsBackground >= checked * 0.6f
    }

    /** 중심 기준 시계 방향으로 정렬하고 왼쪽 위(x+y 최소)에서 시작한다. */
    private fun order(quad: List<Pt>): List<Pair<Float, Float>> {
        val cx = quad.sumOf { it.x.toDouble() } / 4
        val cy = quad.sumOf { it.y.toDouble() } / 4
        val clockwise = quad.sortedBy { atan2(it.y - cy, it.x - cx) }
        val start = clockwise.indices.minBy { clockwise[it].x + clockwise[it].y }
        return (0 until 4).map { clockwise[(start + it) % 4] }.map { it.x to it.y }
    }
}
