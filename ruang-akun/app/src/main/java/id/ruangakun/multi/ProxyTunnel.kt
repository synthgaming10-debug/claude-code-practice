package id.ruangakun.multi

import id.ruangakun.multi.ProxySettings.Config
import id.ruangakun.multi.ProxySettings.Type
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Proxy HTTP kecil di 127.0.0.1 untuk WebView. WebView hanya bisa memakai proxy HTTP tanpa login yang
 * andal, jadi setiap permintaan diteruskan dari sini ke proxy hulu (HTTP/SOCKS5/SOCKS4) dengan loginnya.
 * Jika proxy hulu gagal, WebView menerima 502: halaman gagal dimuat, tidak pernah lewat IP asli.
 */
class ProxyTunnel(val requested: Config) {

    /** [requested], dengan jenis yang sudah dikenali bila awalnya "Otomatis". */
    @Volatile var upstream: Config = requested
        private set
    @Volatile var lastError: String? = null
        private set

    private var server: ServerSocket? = null
    private val pool: ExecutorService = Executors.newCachedThreadPool { r ->
        Thread(r, "ruang-proxy-" + counter.incrementAndGet()).apply { isDaemon = true }
    }
    private val open = Collections.synchronizedSet(HashSet<Socket>())
    @Volatile private var stopped = false

    val port: Int get() = server?.localPort ?: 0
    val url: String get() = "http://127.0.0.1:$port"

    fun start(): ProxyTunnel {
        val s = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        server = s
        pool.execute {
            while (!stopped) {
                val c = try { s.accept() } catch (e: IOException) { break }
                open += c
                pool.execute { serve(c) }
            }
        }
        return this
    }

    fun stop() {
        stopped = true
        runCatching { server?.close() }
        synchronized(open) { open.forEach { runCatching { it.close() } }; open.clear() }
        pool.shutdownNow()
    }

    /** Jenis "Otomatis" dikenali sekali saat koneksi pertama. */
    private fun resolved(): Config {
        val c = upstream
        if (c.type != Type.AUTO) return c
        synchronized(this) {
            if (upstream.type != Type.AUTO) return upstream
            val t = ProxyClient.detect(c) ?: throw ProxyClient.ProxyError(ProxyClient.Stage.HANDSHAKE, "Jenis proxy tidak dikenali.")
            upstream = c.copy(type = t)
            return upstream
        }
    }

    private fun serve(client: Socket) {
        var remote: Socket? = null
        try {
            client.soTimeout = HEAD_TIMEOUT
            client.tcpNoDelay = true
            val input = BufferedInputStream(client.getInputStream())
            val out = client.getOutputStream()
            val head = ProxyClient.readHead(input) ?: return
            val lines = head.split("\r\n").filter { it.isNotEmpty() }
            val parts = lines.first().split(' ')
            if (parts.size < 3) { reply(out, 400, "Permintaan tidak valid"); return }
            val (method, target, version) = parts
            val cfg = try { resolved() } catch (e: IOException) { fail(out, e); return }

            if (method.equals("CONNECT", true)) {
                val (host, port) = splitHostPort(target, 443) ?: run { reply(out, 400, "Tujuan tidak valid"); return }
                remote = try { ProxyClient.openTunnel(cfg, host, port) } catch (e: IOException) { fail(out, e); return }
                open += remote
                out.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                out.flush()
                lastError = null
                pipe(client, input, remote)
                return
            }

            // HTTP biasa (tanpa TLS): bentuk absolut "GET http://host/path HTTP/1.1".
            val uri = runCatching { URI(target) }.getOrNull()
            val host = uri?.host
            if (uri == null || host == null || !uri.scheme.equals("http", true)) { reply(out, 400, "Hanya http:// atau CONNECT"); return }
            val port = if (uri.port > 0) uri.port else 80
            val headers = lines.drop(1).filter {
                val name = it.substringBefore(':').trim().lowercase()
                name != "proxy-authorization" && name != "proxy-connection" && name != "connection" && name != "keep-alive"
            }
            val requestLine: String
            remote = try {
                if (cfg.type == Type.HTTP) {
                    requestLine = "$method $target $version"
                    ProxyClient.connectProxy(cfg, CONNECT_TIMEOUT)
                } else {
                    val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")
                    requestLine = "$method $path $version"
                    ProxyClient.openTunnel(cfg, host, port)
                }
            } catch (e: IOException) { fail(out, e); return }
            open += remote
            val req = buildString {
                append(requestLine).append("\r\n")
                headers.forEach { append(it).append("\r\n") }
                if (cfg.type == Type.HTTP && cfg.hasAuth) append("Proxy-Authorization: ").append(ProxyClient.basicAuth(cfg)).append("\r\n")
                // Satu koneksi per permintaan: permintaan berikutnya bisa ke host lain.
                append("Connection: close\r\n\r\n")
            }
            remote.getOutputStream().apply { write(req.toByteArray(Charsets.ISO_8859_1)); flush() }
            lastError = null
            pipe(client, input, remote)
        } catch (_: Exception) {
        } finally {
            close(client); remote?.let { close(it) }
        }
    }

    private fun fail(out: OutputStream, e: IOException) {
        lastError = e.message
        reply(out, 502, "Ruang Akun: proxy gagal. " + (e.message ?: ""))
    }

    private fun reply(out: OutputStream, code: Int, msg: String) {
        val body = msg.toByteArray(Charsets.UTF_8)
        val status = if (code == 502) "Bad Gateway" else "Bad Request"
        runCatching {
            out.write(("HTTP/1.1 $code $status\r\nContent-Type: text/plain; charset=utf-8\r\n" +
                "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
            out.write(body)
            out.flush()
        }
    }

    /** Salin dua arah sampai salah satu pihak menutup. */
    private fun pipe(client: Socket, clientIn: InputStream, remote: Socket) {
        client.soTimeout = IDLE_TIMEOUT
        remote.soTimeout = IDLE_TIMEOUT
        val up = pool.submit { copy(clientIn, remote.getOutputStream()); runCatching { remote.shutdownOutput() } }
        copy(remote.getInputStream(), client.getOutputStream())
        runCatching { client.shutdownOutput() }
        // Pihak WebView biasanya menutup sendiri; jangan menunggu lama.
        runCatching { up.get(2, java.util.concurrent.TimeUnit.SECONDS) }
    }

    private fun copy(src: InputStream, dst: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = src.read(buf)
                if (n < 0) break
                dst.write(buf, 0, n)
                dst.flush()
            }
        } catch (_: IOException) {}
    }

    private fun close(s: Socket) { open -= s; runCatching { s.close() } }

    companion object {
        private val counter = AtomicInteger()
        private const val HEAD_TIMEOUT = 30_000
        private const val CONNECT_TIMEOUT = 15_000
        private const val IDLE_TIMEOUT = 10 * 60_000

        /** "host:443", "[::1]:443" → host & port. */
        fun splitHostPort(s: String, defaultPort: Int): Pair<String, Int>? {
            val t = s.trim()
            if (t.startsWith("[")) {
                val end = t.indexOf(']')
                if (end < 0) return null
                val port = t.substring(end + 1).removePrefix(":").ifEmpty { defaultPort.toString() }.toIntOrNull() ?: return null
                return t.substring(1, end) to port
            }
            val i = t.lastIndexOf(':')
            if (i < 0) return t to defaultPort
            val port = t.substring(i + 1).toIntOrNull() ?: return null
            if (port !in 1..65535 || i == 0) return null
            return t.substring(0, i) to port
        }
    }
}
