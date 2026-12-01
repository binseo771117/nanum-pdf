// 비밀번호 규칙과 저장 옵션 문자열을 검증하는 JVM 단위 테스트
package io.github.binseo771117.nanumpdf

import io.github.binseo771117.nanumpdf.pdf.PdfPassword
import io.github.binseo771117.nanumpdf.pdf.SaveSecurity
import io.github.binseo771117.nanumpdf.pdf.toWriteOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PdfPasswordTest {

    @Test
    fun acceptsAsciiPasswords() {
        assertNull(PdfPassword.problem("abcd"))
        assertNull(PdfPassword.problem("P@ss-w0rd!#"))
    }

    @Test
    fun rejectsInvalidPasswords() {
        assertNotNull("너무 짧음", PdfPassword.problem("abc"))
        assertNotNull("너무 김", PdfPassword.problem("a".repeat(33)))
        assertNotNull("쉼표는 옵션 구분자", PdfPassword.problem("ab,cd"))
        assertNotNull("공백", PdfPassword.problem("ab cd"))
        assertNotNull("한글", PdfPassword.problem("비밀번호1234"))
    }

    @Test
    fun buildsWriteOptions() {
        assertEquals("g", SaveSecurity.Keep.toWriteOptions("g"))
        assertEquals("g,decrypt", SaveSecurity.Remove.toWriteOptions("g"))
        assertEquals(
            "g,decrypt,encrypt=aes-256,user-password=abcd,owner-password=abcd",
            SaveSecurity.Protect("abcd").toWriteOptions("g"),
        )
    }
}
