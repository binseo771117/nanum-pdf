// 저장하지 않은 편집을 버리고 다른 동작(열기·스캔·나가기)을 계속할지 묻는 대화상자
package io.github.binseo771117.nanumpdf.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
fun DiscardEditsDialog(
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
    title: String = "편집을 버릴까요?",
    text: String = "저장하지 않은 편집 내용이 사라져요. 남기려면 취소하고 저장 버튼을 누르세요.",
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDiscard) { Text("버리고 계속") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
