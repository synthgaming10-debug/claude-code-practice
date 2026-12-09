package id.ruangakun.multi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionBackupTest {
    private val now = 1_800_000_000L

    @Test fun headerFromEditorCookie() {
        val c = SiteCookie(".google.com", "SID", "abc", "/", hostOnly = false, secure = true, httpOnly = true,
            sameSite = "no_restriction", expires = now + 100)
        assertEquals("SID=abc; Path=/; Domain=google.com; Secure; HttpOnly; SameSite=None; Max-Age=100", c.header(now))
        assertEquals("https://google.com/", c.url)
        val host = SiteCookie("accounts.google.com", "__Host-GAPS", "x", "/x", hostOnly = false)
        assertEquals("__Host-GAPS=x; Path=/; Secure; Max-Age=${SiteCookie.MAX_AGE}", host.header(now))
    }

    @Test fun parsesCookieEditorJson() {
        val list = SiteCookie.parseList("""[{"domain":".x.com","name":"auth_token","value":"t","path":"/","hostOnly":false,
            "secure":true,"httpOnly":true,"sameSite":"lax","expirationDate":1900000000.5},
            {"domain":"x.com","name":"lang","value":"id","session":true}]""")!!
        assertEquals(2, list.size)
        assertEquals(1_900_000_000L, list[0].expires)
        assertEquals(null, list[1].expires)
        assertTrue(list[1].hostOnly)
    }

    @Test fun parsesNetscape() {
        val list = SiteCookie.parseList("# Netscape HTTP Cookie File\n" +
            ".tiktok.com\tTRUE\t/\tTRUE\t1900000000\tsessionid\tS1\n" +
            "#HttpOnly_www.tiktok.com\tFALSE\t/\tTRUE\t0\tcsrf\tC\n")!!
        assertEquals(listOf("sessionid", "csrf"), list.map { it.name })
        assertTrue(list[1].httpOnly && list[1].hostOnly && list[1].expires == null)
        assertFalse(list[0].hostOnly)
    }

    @Test fun mergeKeepsDomainCookieOnceAtShortestHost() {
        val merged = CookieDomains.merge(listOf(
            "accounts.google.com" to "SID=1; __Host-GAPS=2",
            "google.com" to "SID=1",
            "gemini.google.com" to "SID=1; G=3",
        ), now)
        assertEquals(listOf("google.com:SID", "accounts.google.com:__Host-GAPS", "gemini.google.com:G"),
            merged.map { it.host + ":" + it.name })
    }

    @Test fun hostsForSite() {
        val h = CookieDomains.hosts(listOf("https://chatgpt.com/", "https://chatgpt.com/c/123"))
        assertTrue(h.containsAll(listOf("chatgpt.com", "auth.openai.com")))
        assertEquals("tokopedia.com", CookieDomains.parentOf("www.tokopedia.com"))
        assertEquals("shopee.co.id", CookieDomains.parentOf("shopee.co.id"))
        assertEquals("whatsapp.com", CookieDomains.parentOf("web.whatsapp.com"))
    }

    @Test fun backupRoundTripWithPassword() {
        val e = BackupFile.Entry("a1", "Toko Rina", "https://www.instagram.com/", false, 123,
            listOf(SiteCookie("instagram.com", "sessionid", "s:1", expires = now)))
        val text = BackupFile.encode(listOf(e), "rahasia")
        assertTrue(BackupFile.isBackup(text) && BackupFile.isEncrypted(text))
        assertFalse(text.contains("sessionid"))
        try { BackupFile.decode(text, null); fail() } catch (_: BackupFile.NeedPassword) {}
        try { BackupFile.decode(text, "salah"); fail() } catch (_: BackupFile.WrongPassword) {}
        val back = BackupFile.decode(text, "rahasia").single()
        assertEquals("Toko Rina", back.name)
        assertEquals(e.cookies, back.cookies)
    }

    @Test fun backupWithoutPassword() {
        val e = BackupFile.Entry("a1", "Kopi Senja", "https://x.com/", true, 5, listOf(SiteCookie("x.com", "a", "b")))
        val text = BackupFile.encode(listOf(e), null)
        assertFalse(BackupFile.isEncrypted(text))
        assertEquals(e.cookies, BackupFile.decode(text, null).single().cookies)
    }
}
