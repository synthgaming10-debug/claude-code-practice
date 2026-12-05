package id.ruangakun.multi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProxyParseTest {
    private val full = ProxySettings.Config("gate.example.net", 8080, "res-sg", "p:ss")

    @Test fun hostPortUserPass() =
        assertEquals(full, ProxySettings.parse("gate.example.net:8080:res-sg:p:ss"))

    @Test fun userPassAtHostPort() =
        assertEquals(full, ProxySettings.parse("res-sg:p:ss@gate.example.net:8080"))

    @Test fun urlForm() =
        assertEquals(full, ProxySettings.parse("http://res-sg:p:ss@gate.example.net:8080/"))

    @Test fun hostPortOnly() =
        assertEquals(ProxySettings.Config("1.2.3.4", 3128, "", ""), ProxySettings.parse(" 1.2.3.4:3128 \n"))

    @Test fun invalid() {
        assertNull(ProxySettings.parse(""))
        assertNull(ProxySettings.parse("gate.example.net"))
        assertNull(ProxySettings.parse("gate.example.net:99999"))
        assertNull(ProxySettings.parse("a b:80"))
    }
}
