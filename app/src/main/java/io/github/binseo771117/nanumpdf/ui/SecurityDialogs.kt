// 암호 PDF 열기 입력, 비밀번호 걸기 입력 대화상자와 저장 시 보안 상태 안내 줄
package io.github.binseo771117.nanumpdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.binseo771117.nanumpdf.pdf.PdfPassword
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity

@Composable
fun OpenPasswordDialog(prompt: PasswordPrompt, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember(prompt) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("비밀번호 입력") },
        text = {
            Column {
                Text(if (prompt.wrongPassword) "비밀번호가 맞지 않아요. 다시 입력하세요." else "이 PDF는 비밀번호로 보호돼 있어요.")
                Spacer(Modifier.height(12.dp))
                PasswordField(password, { password = it }, "비밀번호")
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(password) }, enabled = password.isNotEmpty()) { Text("열기") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
fun SetPasswordDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val problem = if (password.isEmpty()) null else PdfPassword.problem(password)
    val mismatch = confirm.isNotEmpty() && confirm != password
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("비밀번호 걸기") },
        text = {
            Column {
                Text("저장한 PDF를 열 때 이 비밀번호가 필요해요. 잊어버리면 되찾을 방법이 없어요.")
                Spacer(Modifier.height(12.dp))
                PasswordField(password, { password = it }, "비밀번호", error = problem)
                Spacer(Modifier.height(8.dp))
                PasswordField(confirm, { confirm = it }, "비밀번호 확인", error = if (mismatch) "비밀번호가 서로 달라요." else null)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty() && problem == null && confirm == password,
            ) { Text("확인") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String, error: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** 저장할 때 비밀번호가 어떻게 처리되는지 한 줄로 알려 준다. 알릴 것이 없으면 아무것도 그리지 않는다. */
@Composable
fun SecurityBanner(state: ViewerUiState) {
    val text = when (state.saveSecurity) {
        is SaveSecurity.Protect -> "저장할 때 비밀번호가 걸려요."
        SaveSecurity.Remove -> "저장할 때 비밀번호가 해제돼요."
        SaveSecurity.Keep -> if (state.isEncrypted) "비밀번호로 보호된 문서예요. 저장해도 비밀번호가 유지돼요." else null
    } ?: return
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
