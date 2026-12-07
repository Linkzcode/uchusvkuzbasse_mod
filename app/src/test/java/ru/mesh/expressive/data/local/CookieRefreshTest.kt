package ru.mesh.expressive.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class CookieRefreshTest {
    @Test
    fun `parseJar accepts json object`() {
        val jar = CookieRefresh.parseJar("""{"aupd_token":"token","session-cookie":"abc"}""")
        assertEquals("token", jar["aupd_token"])
        assertEquals("abc", jar["session-cookie"])
    }

    @Test
    fun `parseJar accepts browser export array`() {
        val jar = CookieRefresh.parseJar(
            """
            [
              {"name":"aupd_token","value":"token","domain":"school.mos.ru"},
              {"name":"session-cookie","value":"abc","domain":"school.mos.ru"}
            ]
            """.trimIndent()
        )
        assertEquals("token", jar["aupd_token"])
        assertEquals("abc", jar["session-cookie"])
    }

    @Test
    fun `parseJar accepts cookie header and keeps values containing equals`() {
        val jar = CookieRefresh.parseJar("aupd_token=abc.def; session-cookie=x=y")
        assertEquals("abc.def", jar["aupd_token"])
        assertEquals("x=y", jar["session-cookie"])
    }

    @Test
    fun `jarToJson round trips`() {
        val jar = mapOf("one" to "1", "two" to "2")
        assertEquals(jar, CookieRefresh.parseJar(CookieRefresh.jarToJson(jar)))
    }
}
