// Tesseract 학습 데이터(assets/tessdata)를 앱 전용 저장소에 설치하고 Tesseract가 읽을 경로를 돌려주는 도우미
package io.github.binseo771117.nanumpdf.ocr

import android.content.Context
import android.os.Build
import java.io.File

object TessData {
    /**
     * 모델 계열. 측정 결과 fast로 정했다(tools/ocrbench/README.md). best로 바꾸려면
     * assets/tessdata 의 학습 데이터와 이 값을 함께 바꾼다. 값이 바뀌면 새 폴더에 다시 설치된다.
     */
    const val MODEL = "fast"
    const val LANGUAGES = "kor+eng"

    /** eng가 없으면 숫자·라틴 문자·문장부호가 흔들린다. pdf.ttf는 검색 가능한 PDF용 무형 글꼴이다. */
    private val FILES = listOf("kor.traineddata", "eng.traineddata", "pdf.ttf")
    private const val ASSET_DIR = "tessdata"

    /**
     * 설치된 데이터 경로(그 아래에 `tessdata/`가 있는 폴더)를 돌려준다. 처음이거나 앱이 업데이트됐으면 새로 설치한다.
     * 임시 폴더에 전부 복사한 뒤 이름을 바꾸므로, 복사 중 앱이 죽어도 반쪽짜리 파일이 남아 쓰이지 않는다.
     */
    fun install(context: Context): String {
        val base = File(context.filesDir, "ocr").apply { mkdirs() }
        val root = File(base, "tess-$MODEL-${versionCode(context)}")
        if (File(root, ASSET_DIR).isDirectory) return root.absolutePath

        // 이전 버전·중단된 설치를 지운다(학습 데이터는 APK와 여기 두 곳에 있으니 하나만 남긴다)
        base.listFiles()?.forEach { it.deleteRecursively() }
        val staging = File(base, "staging").apply { mkdirs() }
        for (name in FILES) {
            context.assets.open("$ASSET_DIR/$name").use { input ->
                File(staging, name).outputStream().use { input.copyTo(it) }
            }
        }
        root.mkdirs()
        check(staging.renameTo(File(root, ASSET_DIR))) { "학습 데이터 설치 실패" }
        return root.absolutePath
    }

    private fun versionCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }
}
