// 앱 정보 화면: 버전, 개인정보 약속, 이 앱의 라이선스(AGPL-3.0), 포함한 오픈소스 구성 요소와 라이선스 전문 보기
package io.github.binseo771117.nanumpdf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 앱에 들어 있는 구성 요소 하나와 그 라이선스 전문 파일(assets/licenses/) */
data class Component(val name: String, val use: String, val license: String, val file: String, val url: String)

/** THIRD_PARTY_NOTICES.md와 같은 목록. 구성 요소를 더하면 둘 다 고친다. */
val COMPONENTS = listOf(
    Component("MuPDF 1.28.5", "PDF 렌더링·편집 엔진", "AGPL-3.0", "AGPL-3.0.txt", "https://mupdf.com"),
    Component("Tesseract OCR", "글자 인식 엔진", "Apache-2.0", "Apache-2.0.txt", "https://github.com/tesseract-ocr/tesseract"),
    Component("Tesseract4Android 4.9.0", "Tesseract Android 연결", "Apache-2.0", "Apache-2.0.txt", "https://github.com/adaptech-cz/Tesseract4Android"),
    Component("tessdata_fast (kor, eng)", "한국어·영어 인식 학습 데이터", "Apache-2.0", "Apache-2.0.txt", "https://github.com/tesseract-ocr/tessdata_fast"),
    Component("GlyphLessFont (pdf.ttf)", "검색 가능한 PDF의 보이지 않는 글자 층", "Apache-2.0", "Apache-2.0.txt", "https://github.com/tesseract-ocr/tesseract"),
    Component("Leptonica", "이미지 처리(Tesseract에 포함)", "BSD-2-Clause", "Leptonica.txt", "http://www.leptonica.org"),
    Component("libjpeg-turbo", "JPEG 처리(Tesseract에 포함)", "IJG · BSD-3-Clause · zlib", "libjpeg-turbo.txt", "https://libjpeg-turbo.org"),
    Component("libpng", "PNG 처리(Tesseract에 포함)", "PNG Reference Library License v2", "libpng.txt", "http://www.libpng.org"),
    Component("AndroidX · Jetpack Compose · Kotlin · kotlinx.coroutines", "앱 프레임워크", "Apache-2.0", "Apache-2.0.txt", "https://developer.android.com"),
)

/** 이 앱 자체의 라이선스 전문 */
const val APP_LICENSE_FILE = "AGPL-3.0.txt"

/** 이 앱의 소스 코드 공개 저장소(AGPL-3.0의 소스 제공 의무) */
const val SOURCE_URL = "https://github.com/binseo771117/nanum-pdf"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onClose: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler { if (open != null) open = null else onClose() }
    open?.let { file ->
        LicenseText(file, onClose = { open = null })
        return
    }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("앱 정보") },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text("나눔 PDF $version", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "인터넷 권한이 없는 앱이에요. 문서·사진·서명은 모두 기기 안에서만 처리하고, 앱이 스스로 밖으로 보내지 않아요. 공유 버튼을 누를 때만 직접 고른 앱으로 전달돼요.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            item { SectionTitle("이 앱의 라이선스") }
            item {
                InfoRow(
                    title = "GNU Affero General Public License v3.0",
                    detail = "자유롭게 쓰고 고치고 나눌 수 있어요. 고친 앱을 배포하면 그 소스 코드도 같은 조건으로 공개해야 해요.",
                    onClick = { open = APP_LICENSE_FILE },
                )
            }
            item {
                InfoRow(
                    title = "소스 코드",
                    detail = "누구나 받아 볼 수 있어요.\n$SOURCE_URL",
                    onClick = { runCatching { uriHandler.openUri(SOURCE_URL) } },
                )
            }
            item { SectionTitle("포함한 오픈소스") }
            items(COMPONENTS) { c ->
                InfoRow(title = c.name, detail = "${c.use} · ${c.license}\n${c.url}", onClick = { open = c.file })
            }
            item {
                Text(
                    "This software is based in part on the work of the Independent JPEG Group.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun InfoRow(title: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.padding(horizontal = 20.dp))
}

/** 라이선스 전문(영문 원문 그대로). 길어서 세로로 스크롤하고 복사할 수 있게 한다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LicenseText(file: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val text by produceState("", file) {
        value = withContext(Dispatchers.IO) { context.assets.open("licenses/$file").bufferedReader().readText() }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(file.removeSuffix(".txt")) },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") } },
            )
        },
    ) { padding ->
        SelectionContainer {
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            )
        }
    }
}
