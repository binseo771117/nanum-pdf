// 스캔 중인 페이지 한 장(바로 세운 사진 파일 + 문서 영역 네 모서리)과 저장 상태용 직렬화, 화면↔이미지 좌표 변환
package io.github.binseo771117.nanumpdf.scan

/** 0..1로 정규화한 이미지 좌표. 이미지 크기가 바뀌어도(미리보기 축소) 같은 위치를 가리킨다. */
data class NormPoint(val x: Float, val y: Float)

/**
 * [file]은 EXIF 방향을 반영해 바로 세운 JPEG이다. [corners]는 왼쪽 위, 오른쪽 위, 오른쪽 아래, 왼쪽 아래 순서.
 */
data class ScanPage(
    val file: String,
    val corners: List<NormPoint> = FULL,
    /** 같은 파일을 고쳐 썼을 때(회전) 미리보기를 다시 읽게 하는 번호. 저장 상태에는 넣지 않는다. */
    val rev: Int = 0,
) {
    fun serialize(): String = file + "|" + corners.joinToString(";") { "${it.x},${it.y}" }

    companion object {
        val FULL = listOf(NormPoint(0f, 0f), NormPoint(1f, 0f), NormPoint(1f, 1f), NormPoint(0f, 1f))

        fun deserialize(s: String): ScanPage? {
            val parts = s.split("|")
            if (parts.size != 2) return null
            val pts = parts[1].split(";").mapNotNull { p ->
                p.split(",").takeIf { it.size == 2 }?.let { (x, y) ->
                    val fx = x.toFloatOrNull()
                    val fy = y.toFloatOrNull()
                    if (fx != null && fy != null) NormPoint(fx, fy) else null
                }
            }
            return if (pts.size == 4) ScanPage(parts[0], pts) else null
        }
    }
}

/**
 * 이미지가 화면 영역 안에 비율을 유지한 채 가운데 맞춰 그려질 때(ContentScale.Fit), 화면 좌표와
 * 정규화 이미지 좌표를 오간다. 모서리 손잡이는 화면에서 끌고, 원근 보정은 원본 해상도에서 하므로 이 변환이 정확해야 한다.
 */
class FitMapping(
    viewW: Float,
    viewH: Float,
    private val imageW: Float,
    private val imageH: Float,
    /** 이미지를 화면 영역 가장자리에서 이만큼 안으로 그린다. 모서리 손잡이 전체가 터치 영역 안에 들도록 한다. */
    inset: Float = 0f,
) {
    private val scale = minOf((viewW - 2 * inset) / imageW, (viewH - 2 * inset) / imageH)
    private val offsetX = (viewW - imageW * scale) / 2f
    private val offsetY = (viewH - imageH * scale) / 2f

    /** 화면에 그려지는 이미지 폭(px) */
    val shownWidth: Float get() = imageW * scale

    /** 화면에 그려지는 이미지 높이(px) */
    val shownHeight: Float get() = imageH * scale

    fun toView(p: NormPoint): Pair<Float, Float> = Pair(offsetX + p.x * imageW * scale, offsetY + p.y * imageH * scale)

    /** 화면 좌표를 이미지 좌표로. 이미지 밖으로 끌면 가장자리에 붙인다. */
    fun toImage(x: Float, y: Float): NormPoint = NormPoint(
        ((x - offsetX) / (imageW * scale)).coerceIn(0f, 1f),
        ((y - offsetY) / (imageH * scale)).coerceIn(0f, 1f),
    )
}
