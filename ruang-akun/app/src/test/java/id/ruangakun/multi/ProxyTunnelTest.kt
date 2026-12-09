package id.ruangakun.multi

import id.ruangakun.multi.ProxySettings.Config
import id.ruangakun.multi.ProxySettings.Type
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Proxy hulu tiruan (HTTP, SOCKS5, SOCKS4) + server tujuan, semuanya di 127.0.0.1. */
class ProxyTunnelTest {
    private val servers = mutableListOf<ServerSocket>()

    @After fun tearDown() = servers.forEach { runCatching { it.close() } }

    private fun listen(handler: (Socket) -> Unit): Int {
        val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        servers += ss
        thread(isDaemon = true) {
            while (true) {
                val c = try { ss.accept() } catch (e: Exception) { break }
                thread(isDaemon = true) { runCatching { handler(c) }; runCatching { c.close() } }
            }
        }
        return ss.localPort
    }

    /** Tujuan: membalas "echo:<baris>" atau jawaban HTTP sederhana. */
    private val target = listen { s ->
        val input = s.getInputStream()
        val first = readLine(input)
        val out = s.getOutputStream()
        if (first.startsWith("GET ")) {
            while (readLine(input).isNotEmpty()) {}
            val body = "path=" + first.split(' ')[1]
            out.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
        } else {
            out.write("echo:$first\n".toByteArray())
        }
        out.flush()
    }

    private fun readLine(input: InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun pipe(a: Socket, b: Socket) {
        thread(isDaemon = true) { runCatching { a.getInputStream().copyTo(b.getOutputStream()) }; runCatching { b.shutdownOutput() } }
        runCatching { b.getInputStream().copyTo(a.getOutputStream()) }
    }

    /** Hanya tujuan lokal yang dibuka; selain itu (mis. www.google.com saat deteksi) ditolak. */
    private fun connectTarget(host: String, port: Int): Socket? =
        if (host == "127.0.0.1" || host == "localhost") Socket("127.0.0.1", port) else null

    private fun socks5(user: String?, pass: String?) = listen { s ->
        val i = DataInputStream(s.getInputStream())
        val o = s.getOutputStream()
        check(i.read() == 5)
        val methods = ByteArray(i.read()).also { i.readFully(it) }
        if (user != null) {
            if (2.toByte() !in methods) { o.write(byteArrayOf(5, 0xFF.toByte())); return@listen }
            o.write(byteArrayOf(5, 2))
            check(i.read() == 1)
            val u = String(ByteArray(i.read()).also { i.readFully(it) })
            val p = String(ByteArray(i.read()).also { i.readFully(it) })
            val ok = u == user && p == pass
            o.write(byteArrayOf(1, if (ok) 0 else 1))
            if (!ok) return@listen
        } else o.write(byteArrayOf(5, 0))
        i.read(); i.read(); i.read()
        val host = when (i.read()) {
            1 -> ByteArray(4).also { i.readFully(it) }.joinToString(".") { (it.toInt() and 0xFF).toString() }
            3 -> String(ByteArray(i.read()).also { i.readFully(it) })
            else -> error("atyp")
        }
        val port = i.readUnsignedShort()
        val t = connectTarget(host, port)
        o.write(byteArrayOf(5, if (t == null) 2 else 0, 0, 1, 0, 0, 0, 0, 0, 0))
        if (t == null) return@listen
        pipe(s, t)
    }

    private fun socks4() = listen { s ->
        val i = DataInputStream(s.getInputStream())
        check(i.read() == 4); check(i.read() == 1)
        val port = i.readUnsignedShort()
        val ip = ByteArray(4).also { i.readFully(it) }
        while (i.read() != 0) {}
        val host = if (ip[0].toInt() == 0) generateSequence { i.read().takeIf { it > 0 } }.map { it.toChar() }.joinToString("")
        else ip.joinToString(".") { (it.toInt() and 0xFF).toString() }
        val t = connectTarget(host, port)
        s.getOutputStream().write(byteArrayOf(0, if (t == null) 0x5B else 0x5A, 0, 0, 0, 0, 0, 0))
        if (t == null) return@listen
        pipe(s, t)
    }

    private fun http(auth: String?) = listen { s ->
        val input = s.getInputStream()
        val head = ProxyClient.readHead(input)!!
        val o = s.getOutputStream()
        if (auth != null && !head.contains("Proxy-Authorization: $auth")) {
            o.write("HTTP/1.1 407 Proxy Authentication Required\r\nContent-Length: 0\r\n\r\n".toByteArray()); return@listen
        }
        val (method, target) = head.substringBefore("\r\n").split(' ')
        if (method == "CONNECT") {
            val t = connectTarget(target.substringBefore(':'), target.substringAfter(':').toInt())
            if (t == null) { o.write("HTTP/1.1 403 Forbidden\r\n\r\n".toByteArray()); return@listen }
            o.write("HTTP/1.1 200 OK\r\n\r\n".toByteArray())
            pipe(s, t)
        } else {
            val url = java.net.URI(target)
            val t = connectTarget(url.host, url.port)!!
            t.getOutputStream().write(head.replaceFirst(target, url.rawPath).toByteArray())
            pipe(s, t)
        }
    }

    private fun echoVia(cfg: Config, host: String = "localhost"): String =
        ProxyClient.openTunnel(cfg, host, target, 5000).use { s ->
            s.getOutputStream().write("halo\n".toByteArray())
            readLine(s.getInputStream())
        }

    @Test fun socks5WithLogin() {
        val port = socks5("u", "p@ss")
        assertEquals("echo:halo", echoVia(Config("127.0.0.1", port, "u", "p@ss", Type.SOCKS5)))
        assertEquals("echo:halo", echoVia(Config("127.0.0.1", port, "u", "p@ss", Type.SOCKS5), host = "127.0.0.1"))
    }

    @Test fun socks5WrongPasswordIsAuthError() {
        val port = socks5("u", "p")
        try {
            echoVia(Config("127.0.0.1", port, "u", "salah", Type.SOCKS5)); fail()
        } catch (e: ProxyClient.ProxyError) {
            assertEquals(ProxyClient.Stage.AUTH, e.stage)
        }
    }

    @Test fun socks4a() = assertEquals("echo:halo", echoVia(Config("127.0.0.1", socks4(), "id", "", Type.SOCKS4)))

    @Test fun httpConnectWithLogin() {
        val cfg = Config("127.0.0.1", http(ProxyClient.basicAuth(Config("x", 1, "u", "p"))), "u", "p", Type.HTTP)
        assertEquals("echo:halo", echoVia(cfg))
        try {
            echoVia(cfg.copy(pass = "salah")); fail()
        } catch (e: ProxyClient.ProxyError) {
            assertEquals(ProxyClient.Stage.AUTH, e.stage)
        }
    }

    @Test fun detectsType() {
        // Tujuan deteksi adalah www.google.com; proxy tiruan menolaknya, tapi jenisnya tetap terbaca.
        assertEquals(Type.HTTP, ProxyClient.detect(Config("127.0.0.1", http("x")), 3000))
        assertEquals(Type.SOCKS5, ProxyClient.detect(Config("127.0.0.1", socks5("u", "p"), "u", "salah"), 3000))
    }

    /** WebView → tunnel lokal (CONNECT & http biasa) → SOCKS5 hulu dengan login → tujuan. */
    @Test fun localTunnelForwardsConnectAndPlainHttp() {
        val tunnel = ProxyTunnel(Config("127.0.0.1", socks5("u", "p"), "u", "p", Type.SOCKS5)).start()
        try {
            Socket("127.0.0.1", tunnel.port).use { s ->
                s.getOutputStream().write("CONNECT localhost:$target HTTP/1.1\r\nHost: localhost:$target\r\n\r\n".toByteArray())
                val head = ProxyClient.readHead(s.getInputStream())!!
                assertTrue(head, head.startsWith("HTTP/1.1 200"))
                s.getOutputStream().write("lewat tunnel\n".toByteArray())
                assertEquals("echo:lewat tunnel", readLine(s.getInputStream()))
            }
            Socket("127.0.0.1", tunnel.port).use { s ->
                s.getOutputStream().write(("GET http://localhost:$target/a?b=1 HTTP/1.1\r\nHost: localhost:$target\r\n" +
                    "Proxy-Connection: keep-alive\r\n\r\n").toByteArray())
                val text = s.getInputStream().readBytes().toString(Charsets.UTF_8)
                assertTrue(text, text.startsWith("HTTP/1.1 200") && text.endsWith("path=/a?b=1"))
            }
        } finally { tunnel.stop() }
    }

    @Test fun localTunnelReports502WhenUpstreamDown() {
        val dead = ServerSocket(0).use { it.localPort }
        val tunnel = ProxyTunnel(Config("127.0.0.1", dead, type = Type.SOCKS5)).start()
        try {
            Socket("127.0.0.1", tunnel.port).use { s ->
                s.getOutputStream().write("CONNECT example.com:443 HTTP/1.1\r\n\r\n".toByteArray())
                val head = ProxyClient.readHead(s.getInputStream())!!
                assertTrue(head, head.startsWith("HTTP/1.1 502"))
            }
        } finally { tunnel.stop() }
    }

    @Test fun autoTypeResolvedOnFirstUse() {
        val tunnel = ProxyTunnel(Config("127.0.0.1", socks4(), "id")).start()
        try {
            Socket("127.0.0.1", tunnel.port).use { s ->
                s.getOutputStream().write("CONNECT localhost:$target HTTP/1.1\r\n\r\n".toByteArray())
                assertTrue(ProxyClient.readHead(s.getInputStream())!!.startsWith("HTTP/1.1 200"))
            }
            assertEquals(Type.SOCKS4, tunnel.upstream.type)
        } finally { tunnel.stop() }
    }
}
