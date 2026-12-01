// 스캔 페이지 직렬화와 화면↔이미지 좌표 변환(모서리 손잡이 위치)을 검증하는 JVM 단위 테스트
package io.github.binseo771117.nanumpdf

import io.github.binseo771117.nanumpdf.scan.FitMapping
import io.github.binseo771117.nanumpdf.scan.NormPoint
import io.github.binseo771117.nanumpdf.scan.ScanPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScanPageTest {

    @Test
    fun serializeRoundTrip() {
        val page = ScanPage("/data/scan/page-1.jpg", listOf(NormPoint(0.1f, 0.2f), NormPoint(0.9f, 0.15f), NormPoint(0.95f, 0.9f), NormPoint(0.05f, 0.85f)))
        assertEquals(page, ScanPage.deserialize(page.serialize()))
        assertNull(ScanPage.deserialize("broken"))
        assertNull(ScanPage.deserialize("a|1,2;3,4"))
    }

    @Test
    fun fitMapping_tallImageInWideView_isCenteredHorizontally() {
        // 1000x2000 이미지를 800x800 화면에 맞추면 400x800으로 그려지고 좌우에 200씩 여백
        val m = FitMapping(800f, 800f, 1000f, 2000f)
        assertEquals(Pair(200f, 0f), m.toView(NormPoint(0f, 0f)))
        assertEquals(Pair(600f, 800f), m.toView(NormPoint(1f, 1f)))
        assertEquals(NormPoint(0.5f, 0.25f), m.toImage(400f, 200f))
    }

    @Test
    fun fitMapping_roundTrip_andClampsOutsideImage() {
        val m = FitMapping(1080f, 1500f, 4000f, 3000f)
        val p = NormPoint(0.3f, 0.7f)
        val (vx, vy) = m.toView(p)
        val back = m.toImage(vx, vy)
        assertEquals(p.x, back.x, 1e-4f)
        assertEquals(p.y, back.y, 1e-4f)
        assertEquals(NormPoint(0f, 1f), m.toImage(-50f, 5000f))
    }

    @Test
    fun fitMapping_inset_keepsCornersInsideView() {
        // 1000x1000 화면에 정사각 이미지를 24px 안쪽으로 그리면 모서리가 (24,24)~(976,976)
        val m = FitMapping(1000f, 1000f, 500f, 500f, inset = 24f)
        assertEquals(Pair(24f, 24f), m.toView(NormPoint(0f, 0f)))
        assertEquals(Pair(976f, 976f), m.toView(NormPoint(1f, 1f)))
        assertEquals(NormPoint(1f, 1f), m.toImage(976f, 976f))
    }
}
