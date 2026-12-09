package id.ruangakun.multi

import id.ruangakun.multi.ProxySettings.Config
import id.ruangakun.multi.ProxySettings.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class ProxyParseTest {
    private val full = Config("gate.example.net", 8080, "res-sg", "p:ss")

    @Test fun hostPortUserPass() =
        assertEquals(full, ProxySettings.parse("gate.example.net:8080:res-sg:p:ss"))

    @Test fun userPassAtHostPort() =
        assertEquals(full, ProxySettings.parse("res-sg:p:ss@gate.example.net:8080"))

    @Test fun urlForm() =
        assertEquals(full.copy(type = Type.HTTP), ProxySettings.parse("http://res-sg:p:ss@gate.example.net:8080/"))

    @Test fun socksSchemes() {
        assertEquals(full.copy(type = Type.SOCKS5), ProxySettings.parse("socks5://res-sg:p:ss@gate.example.net:8080"))
        assertEquals(full.copy(type = Type.SOCKS5), ProxySettings.parse("SOCKS5H://res-sg:p:ss@gate.example.net:8080"))
        assertEquals(Config("10.0.0.2", 1080, type = Type.SOCKS4), ProxySettings.parse("socks4://10.0.0.2:1080"))
    }

    @Test fun hostPortOnly() =
        assertEquals(Config("1.2.3.4", 3128), ProxySettings.parse(" 1.2.3.4:3128 \n"))

    @Test fun json() = assertEquals(
        full.copy(type = Type.SOCKS5),
        ProxySettings.parse("""{"host":"gate.example.net","port":"8080","username":"res-sg","password":"p:ss","protocol":"socks5"}"""),
    )

    @Test fun labeled() = assertEquals(
        full,
        ProxySettings.parse("Host: gate.example.net\nPort: 8080\nUsername: res-sg\nPassword: p:ss"),
    )

    @Test fun many() {
        val all = ProxySettings.parseAll("1.2.3.4:3128\nsocks5://u:p@5.6.7.8:1080\n")
        assertEquals(listOf(Config("1.2.3.4", 3128), Config("5.6.7.8", 1080, "u", "p", Type.SOCKS5)), all)
        assertEquals(listOf(full), ProxySettings.parseAll("Host: gate.example.net\nPort: 8080\nUsername: res-sg\nPassword: p:ss"))
    }

    @Test fun invalid() {
        assertNull(ProxySettings.parse(""))
        assertNull(ProxySettings.parse("gate.example.net"))
        assertNull(ProxySettings.parse("gate.example.net:99999"))
        assertNull(ProxySettings.parse("a b:80"))
    }

    @Test fun splitHostPort() {
        assertEquals("example.com" to 443, ProxyTunnel.splitHostPort("example.com:443", 80))
        assertEquals("::1" to 8443, ProxyTunnel.splitHostPort("[::1]:8443", 80))
        assertEquals("example.com" to 80, ProxyTunnel.splitHostPort("example.com", 80))
        assertNull(ProxyTunnel.splitHostPort("example.com:x", 80))
    }
}
