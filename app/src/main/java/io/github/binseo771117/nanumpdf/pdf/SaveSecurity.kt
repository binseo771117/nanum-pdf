// 저장할 때 적용할 PDF 비밀번호 정책과 MuPDF 저장 옵션 문자열 생성
package io.github.binseo771117.nanumpdf.pdf

sealed interface SaveSecurity {
    /** 원본의 암호화 상태를 그대로 둔다. */
    data object Keep : SaveSecurity

    /** 비밀번호를 없애고 저장한다. */
    data object Remove : SaveSecurity

    /** AES-256으로 암호화한다. 열기·권한 비밀번호를 같은 값으로 둔다. */
    data class Protect(val password: String) : SaveSecurity
}

object PdfPassword {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 32

    /**
     * 비밀번호로 쓸 수 없으면 사용자에게 보여 줄 이유를, 쓸 수 있으면 null을 돌려준다.
     * MuPDF 저장 옵션은 쉼표로 구분된 문자열이라 쉼표를 넣을 수 없다. 다른 PDF 뷰어와의
     * 호환을 위해 공백 없는 영문·숫자·기호(ASCII)만 허용한다.
     */
    fun problem(password: String): String? = when {
        password.length < MIN_LENGTH -> "비밀번호는 ${MIN_LENGTH}자 이상이어야 해요."
        password.length > MAX_LENGTH -> "비밀번호는 ${MAX_LENGTH}자 이하여야 해요."
        password.any { it !in '!'..'~' } -> "영문, 숫자, 기호만 쓸 수 있어요. 한글과 공백은 안 돼요."
        ',' in password -> "쉼표(,)는 쓸 수 없어요."
        else -> null
    }
}

internal fun SaveSecurity.toWriteOptions(base: String): String = when (this) {
    SaveSecurity.Keep -> base
    SaveSecurity.Remove -> "$base,decrypt"
    is SaveSecurity.Protect -> {
        require(PdfPassword.problem(password) == null) { "허용되지 않는 비밀번호" }
        "$base,decrypt,encrypt=aes-256,user-password=$password,owner-password=$password"
    }
}
