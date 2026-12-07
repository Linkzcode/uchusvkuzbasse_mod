package ru.mesh.expressive.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class TokenUtilsTest {

    private fun jwt(expSeconds: Long): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"none"}""".toByteArray())
        val payload = encoder.encodeToString("""{"exp":$expSeconds}""".toByteArray())
        return "$header.$payload.signature"
    }

    @Test
    fun `fresh jwt from cookie import is accepted`() {
        val token = jwt(System.currentTimeMillis() / 1000L + 3600L)
        assertTrue(TokenUtils.isFreshJwt(token))
    }

    @Test
    fun `expired or opaque cookie token is rejected`() {
        val expired = jwt(System.currentTimeMillis() / 1000L - 3600L)
        assertFalse(TokenUtils.isFreshJwt(expired))
        assertFalse(TokenUtils.isFreshJwt("opaque-token-that-is-not-a-jwt-but-long"))
        assertFalse(TokenUtils.isFreshJwt(null))
    }
}
