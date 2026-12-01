// 앱 진입점. 외부에서 받은 PDF 인텐트를 전달하고 Compose 화면을 띄운다.
package io.github.binseo771117.nanumpdf

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.binseo771117.nanumpdf.ui.PdfToolkitApp
import io.github.binseo771117.nanumpdf.ui.ScanViewModel
import io.github.binseo771117.nanumpdf.ui.ViewerViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: ViewerViewModel by viewModels()

    /** 처음부터 만들어 두어야 이전 실행이 남긴 스캔 사진 정리가 바로 돈다. */
    private val scanViewModel: ScanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) intent.viewUri()?.let(viewModel::open)
        scanViewModel.state // 생성 시점 고정
        setContent { PdfToolkitApp(viewModel, scanViewModel) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 앱이 이미 떠 있으면 편집 중인 문서가 있을 수 있어 확인을 거친다
        intent.viewUri()?.let(viewModel::requestOpen)
    }

    private fun Intent?.viewUri() = if (this?.action == Intent.ACTION_VIEW) data else null
}
