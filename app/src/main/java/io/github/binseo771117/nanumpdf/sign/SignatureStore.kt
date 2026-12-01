// 다시 쓸 손글씨 서명(획 좌표)을 앱 전용 폴더에만 저장·읽기·지우기. 백업·기기 이전 대상에서 빠져 있다(data_extraction_rules).
package io.github.binseo771117.nanumpdf.sign

import android.graphics.PointF
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 서명 칸 기준 0..1 좌표의 획들. [aspect]는 서명 칸의 가로/세로 비. */
data class Signature(val strokes: List<List<PointF>>, val aspect: Float)

class SignatureStore(private val dir: File) {

    private val file get() = File(dir, "signature.json")

    fun load(): Signature? = runCatching {
        if (!file.exists()) return null
        val json = JSONObject(file.readText())
        val strokes = json.getJSONArray("strokes")
        Signature(
            strokes = (0 until strokes.length()).map { i ->
                val pts = strokes.getJSONArray(i)
                (0 until pts.length() / 2).map { j -> PointF(pts.getDouble(j * 2).toFloat(), pts.getDouble(j * 2 + 1).toFloat()) }
            },
            aspect = json.getDouble("aspect").toFloat(),
        )
    }.getOrNull()

    fun save(signature: Signature) {
        dir.mkdirs()
        val strokes = JSONArray()
        for (stroke in signature.strokes) {
            strokes.put(JSONArray().apply { stroke.forEach { put(it.x.toDouble()); put(it.y.toDouble()) } })
        }
        // 쓰다 죽어도 반쯤 쓴 파일이 남지 않게 임시 파일에 쓴 뒤 이름을 바꾼다
        val tmp = File(dir, "signature.json.tmp")
        tmp.writeText(JSONObject().put("aspect", signature.aspect.toDouble()).put("strokes", strokes).toString())
        tmp.renameTo(file)
    }

    fun delete() {
        file.delete()
    }

    companion object {
        fun forApp(filesDir: File) = SignatureStore(File(filesDir, "signature"))
    }
}
