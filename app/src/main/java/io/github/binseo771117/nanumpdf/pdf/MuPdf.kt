// MuPDF 호출을 한 스레드로 직렬화하는 전용 디스패처 (MuPDF 객체는 스레드 안전하지 않음)
package io.github.binseo771117.nanumpdf.pdf

import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

object MuPdf {
    val dispatcher: ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { r -> Thread(r, "mupdf") }.asCoroutineDispatcher()
}

class NotPdfException : Exception("PDF 파일이 아닙니다")

class PasswordRequiredException : Exception("암호가 걸린 PDF입니다")

class WrongPasswordException : Exception("비밀번호가 맞지 않습니다")
