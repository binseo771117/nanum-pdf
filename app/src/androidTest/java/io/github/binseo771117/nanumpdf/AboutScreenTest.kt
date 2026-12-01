// 앱 정보 화면: 모든 구성 요소의 라이선스 전문이 앱에 들어 있고, 누르면 원문이 열리며, IJG 고지 문구가 보이는지 검증
package io.github.binseo771117.nanumpdf

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.binseo771117.nanumpdf.ui.APP_LICENSE_FILE
import io.github.binseo771117.nanumpdf.ui.AboutScreen
import io.github.binseo771117.nanumpdf.ui.COMPONENTS
import io.github.binseo771117.nanumpdf.ui.SOURCE_URL
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets

    @Test
    fun everyLicenseFile_isBundled_andLooksLikeTheRightText() {
        val expected = mapOf(
            "AGPL-3.0.txt" to "GNU AFFERO GENERAL PUBLIC LICENSE",
            "Apache-2.0.txt" to "Apache License",
            "Leptonica.txt" to "Leptonica",
            "libjpeg-turbo.txt" to "Independent JPEG Group",
            "libpng.txt" to "PNG Reference Library License",
        )
        val files = COMPONENTS.map { it.file }.toSet() + APP_LICENSE_FILE
        for (file in files) {
            val text = assets.open("licenses/$file").bufferedReader().readText()
            assertTrue("$file 내용", expected.getValue(file) in text)
        }
    }

    @Test
    fun tappingAComponent_opensItsLicense_andBackReturns() {
        var closed = false
        rule.setContent { AboutScreen(onClose = { closed = true }) }
        rule.onNodeWithText("MuPDF 1.28.5").performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("GNU AFFERO GENERAL PUBLIC LICENSE", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("뒤로").assertExists()

        // 목록 맨 아래의 IJG 고지(libjpeg-turbo 이진 배포 조건)
        rule.onNodeWithContentDescription("뒤로").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Independent JPEG Group", substring = true))
        rule.onNodeWithText("This software is based in part on the work of the Independent JPEG Group.").assertExists()
        assertTrue(!closed)
    }

    @Test
    fun sourceCodeLink_isShown() {
        rule.setContent { AboutScreen(onClose = {}) }
        rule.onNodeWithText("소스 코드").assertExists()
        rule.onNodeWithText(SOURCE_URL, substring = true).assertExists()
    }
}
