// 손글씨 서명: 저장·읽기·지우기, 백업·기기 이전 제외 설정, 서명 칸 → 쪽 좌표 변환, 그리기→놓기 화면 흐름 검증
package io.github.binseo771117.nanumpdf

import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.scan.FitMapping
import io.github.binseo771117.nanumpdf.sign.Signature
import io.github.binseo771117.nanumpdf.sign.SignatureStore
import io.github.binseo771117.nanumpdf.ui.AnnotateScreen
import io.github.binseo771117.nanumpdf.ui.AnnotateState
import io.github.binseo771117.nanumpdf.ui.InkStroke
import io.github.binseo771117.nanumpdf.ui.SIGNATURE_STROKE
import io.github.binseo771117.nanumpdf.ui.SignaturePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser
import java.io.File

@RunWith(AndroidJUnit4::class)
class SignatureTest {

    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun store_savesLoadsAndDeletes() {
        val store = SignatureStore(File(context.cacheDir, "sig-test").apply { deleteRecursively() })
        assertNull(store.load())
        val sig = Signature(listOf(listOf(PointF(0.1f, 0.2f), PointF(0.3f, 0.4f)), listOf(PointF(0.9f, 0.5f))), 3f)
        store.save(sig)
        assertEquals(sig, store.load())
        store.delete()
        assertNull(store.load())
    }

    @Test
    fun appData_isExcludedFromBackupAndDeviceTransfer() {
        val info = context.applicationInfo
        assertEquals("클라우드·adb 백업 꺼짐", 0, info.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        // 기기 간 이전(Android 12+)은 allowBackup=false로 막히지 않아 규칙 파일로 모두 뺀다
        val id = context.resources.getIdentifier("data_extraction_rules", "xml", context.packageName)
        val parser = context.resources.getXml(id)
        val excluded = mutableMapOf<String, MutableSet<String>>()
        var section = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "cloud-backup", "device-transfer" -> section = parser.name
                "exclude" -> if (parser.getAttributeValue(null, "path") == ".") {
                    excluded.getOrPut(section) { mutableSetOf() } += parser.getAttributeValue(null, "domain")
                }
                "include" -> throw AssertionError("포함 규칙이 있으면 안 된다")
            }
        }
        val all = setOf("root", "file", "database", "sharedpref", "external")
        for (s in listOf("cloud-backup", "device-transfer")) {
            assertTrue("$s 에서 모두 제외: ${excluded[s]}", excluded[s].orEmpty().containsAll(all))
        }
    }

    @Test
    fun placement_mapsPadStrokesOntoThePage() {
        // 400x400 영역에 200x400 쪽 그림: 화면에 폭 200, 높이 400으로 그려진다
        val mapping = FitMapping(400f, 400f, 200f, 400f)
        val sig = Signature(listOf(listOf(PointF(0f, 0f), PointF(1f, 1f))), aspect = 3f)
        val stroke = SignaturePlacement(sig, cx = 0.5f, cy = 0.5f, width = 0.5f).toPageStrokes(mapping, Color.BLACK).single()
        // 높이(쪽 높이 대비) = 0.5 / 3 × 200 / 400
        val h = 0.5f / 3f * 200f / 400f
        assertEquals(0.25f, stroke.points[0].x, 1e-4f)
        assertEquals(0.5f - h / 2, stroke.points[0].y, 1e-4f)
        assertEquals(0.75f, stroke.points[1].x, 1e-4f)
        assertEquals(0.5f + h / 2, stroke.points[1].y, 1e-4f)
        assertEquals(SIGNATURE_STROKE * 0.5f, stroke.width, 1e-6f)
    }

    @Test
    fun drawSignature_placeIt_andItArrivesAsStrokes() {
        val strokes = mutableListOf<InkStroke>()
        val saved = mutableListOf<Signature>()
        val page = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        rule.setContent {
            Box(Modifier.size(400.dp, 760.dp)) {
                AnnotateScreen(
                    state = AnnotateState(page = 0),
                    renderVersion = 0,
                    busy = false,
                    render = { _, _ -> page },
                    onStroke = { strokes += it },
                    onUndo = {},
                    onPen = { _, _ -> },
                    onRemoveSessionInk = {},
                    onCancel = {},
                    onDone = {},
                    onSaveSignature = { saved += it },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("drawing")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("서명").performClick()
        rule.onNodeWithTag("signaturePad").performTouchInput {
            down(Offset(width * 0.2f, height * 0.6f))
            moveTo(Offset(width * 0.5f, height * 0.3f))
            moveTo(Offset(width * 0.8f, height * 0.6f))
            up()
        }
        rule.onNodeWithText("이 기기에만 저장해 다음에도 쓰기").performClick()
        rule.onNodeWithText("넣기").performClick()
        rule.waitForIdle()
        assertEquals("저장을 골랐으니 저장 요청", 1, saved.size)

        // 놓는 동안 쪽 위를 끌면 새 획이 아니라 서명 이동이다
        rule.onNodeWithTag("signaturePlacement").performTouchInput {
            down(center)
            moveBy(Offset(0f, 100f))
            up()
        }
        assertTrue("놓기 전에는 획이 들어가지 않는다", strokes.isEmpty())
        rule.onNodeWithText("크게").performClick()
        rule.onNodeWithText("여기에 놓기").performClick()
        rule.waitForIdle()

        val placed = strokes.single()
        val ys = placed.points.map { it.y }
        val xs = placed.points.map { it.x }
        assertTrue("아래로 옮겼으니 가운데보다 아래: $ys", ys.average() > 0.5)
        assertTrue("크게 했으니 폭이 0.4보다 넓다", (xs.max() - xs.min()) > 0.4f * 0.6f * 1.18f - 0.01f)
        assertEquals(SIGNATURE_STROKE * 0.4f * 1.18f, placed.width, 1e-3f)
    }
}
