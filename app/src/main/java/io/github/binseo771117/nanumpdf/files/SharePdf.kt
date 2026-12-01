// 공유할 PDF를 안드로이드 공유 창 인텐트로 만들고, 다른 앱이 보낸 인텐트에서 열 PDF Uri를 꺼낸다
package io.github.binseo771117.nanumpdf.files

import android.content.ClipData
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import io.github.binseo771117.nanumpdf.MainActivity
import java.io.File

object SharePdf {

    /** 앱 캐시의 [file]을 받는 앱이 읽을 수 있는 content Uri로 바꾼다. */
    fun uri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** 사용자가 받을 앱을 고르는 공유 창. 고른 앱에만 이 파일 하나의 읽기 권한을 준다. */
    fun chooser(context: Context, file: File): Intent {
        val uri = uri(context, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // 공유 창을 거쳐도 권한이 받는 앱까지 이어지게 ClipData에도 넣는다
        send.clipData = ClipData.newRawUri(file.name, uri)
        return Intent.createChooser(send, "PDF 공유")
            // 이 앱도 PDF를 받을 수 있지만, 지금 연 문서를 자기에게 보내는 것은 뜻이 없다
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
    }

    /**
     * 다른 앱이 "열기"(ACTION_VIEW)나 "공유"(ACTION_SEND)로 보낸 PDF Uri. content Uri만 받는다.
     * 액티비티가 외부에 열려 있어 file:// 같은 경로로 앱 내부 파일을 열게 만드는 인텐트를 막는다.
     */
    fun receivedUri(intent: Intent?): Uri? {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        return uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
    }
}
