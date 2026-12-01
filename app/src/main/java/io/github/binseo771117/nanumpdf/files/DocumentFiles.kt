// SAF content Uri와 앱 내부 캐시 파일 사이의 복사, 표시 이름 조회를 담당
package io.github.binseo771117.nanumpdf.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

object DocumentFiles {

    private fun openDir(context: Context) = File(context.cacheDir, "open").apply { mkdirs() }

    /** 열 문서를 앱 내부 캐시에 새 이름으로 복사한다. 이전에 열었던 파일은 호출자가 [discard]로 지운다. */
    fun copyToCache(context: Context, uri: Uri): File {
        val target = newOpenFile(context)
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("열 수 없는 Uri: $uri")
        input.use { src -> target.outputStream().use { src.copyTo(it) } }
        return target
    }

    /** 앱 안에서 새로 만든 문서(예: 이미지→PDF)를 둘 캐시 파일 경로. 열린 문서와 같은 규칙으로 정리된다. */
    fun newOpenFile(context: Context): File = File(openDir(context), "doc-${System.nanoTime()}.pdf")

    fun copyToUri(context: Context, file: File, uri: Uri) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("쓸 수 없는 Uri: $uri")
        output.use { dst -> file.inputStream().use { it.copyTo(dst) } }
    }

    fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    fun tempSaveFile(context: Context): File = File(context.cacheDir, "save-${System.nanoTime()}.pdf")

    fun discard(file: File?) {
        file?.delete()
    }

    /** 프로세스가 강제 종료돼 남은 문서 사본·임시 저장 파일을 지운다. 새 ViewModel이 만들어질 때 부른다. */
    /** 되돌리기 스냅샷을 두는 폴더 */
    fun undoDir(context: Context): File = File(context.cacheDir, "undo").apply { mkdirs() }

    fun clearLeftovers(context: Context) {
        openDir(context).listFiles()?.forEach { it.delete() }
        context.cacheDir.listFiles { f -> f.name.startsWith("save-") }?.forEach { it.delete() }
        undoDir(context).listFiles()?.forEach { it.delete() }
    }
}
