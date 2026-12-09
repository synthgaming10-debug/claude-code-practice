package id.ruangakun.multi

import id.ruangakun.multi.ProxySettings.Config
import id.ruangakun.multi.ProxySettings.Type
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64

/** Membuka koneksi ke tujuan lewat proxy hulu: HTTP CONNECT, SOCKS5 (login RFC 1929) atau SOCKS4a. */
object ProxyClient {

    /** Tahap yang gagal, supaya diagnosa bisa menunjuk penyebabnya. */
    enum class Stage { CONNECT, HANDSHAKE, AUTH, TARGET }

    class ProxyError(val stage: Stage, message: String, cause: Throwable? = null) : IOException(message, cause)

    const val PROBE_HOST = "www.google.com"
    const val PROBE_PORT = 443

    /** Koneksi TCP ke server proxy saja. */
    fun connectProxy(cfg: Config, timeoutMs: Int): Socket {
        val s = Socket()
        try {
            s.connect(InetSocketAddress(cfg.host, cfg.port), timeoutMs)
        } catch (e: IOException) {
            runCatching { s.close() }
            throw ProxyError(Stage.CONNECT, "Tidak bisa terhubung ke ${cfg.address}: ${e.message ?: e.javaClass.simpleName}", e)
        }
        s.soTimeout = timeoutMs
        s.tcpNoDelay = true
        return s
    }

    /** Socket yang sudah tersambung ke [host]:[port] lewat proxy. [Config.type] tidak boleh AUTO. */
    fun openTunnel(cfg: Config, host: String, port: Int, timeoutMs: Int = 15_000): Socket {
        require(cfg.type != Type.AUTO) { "jenis proxy belum diketahui" }
        val s = connectProxy(cfg, timeoutMs)
        try {
            handshake(s, cfg, host, port)
            return s
        } catch (e: Exception) {
            runCatching { s.close() }
            throw when (e) {
                is ProxyError -> e
                is java.net.SocketTimeoutException -> ProxyError(Stage.HANDSHAKE, "Proxy tidak menjawab (waktu habis). Jenis proxy mungkin salah.", e)
                is EOFException -> ProxyError(Stage.HANDSHAKE, "Proxy memutus koneksi. Jenis proxy mungkin salah.", e)
                is IOException -> ProxyError(Stage.HANDSHAKE, "Gagal bicara dengan proxy: ${e.message}", e)
                else -> ProxyError(Stage.HANDSHAKE, e.message ?: e.javaClass.simpleName, e)
            }
        }
    }

    fun handshake(s: Socket, cfg: Config, host: String, port: Int) = when (cfg.type) {
        Type.HTTP -> httpConnect(s, cfg, host, port)
        Type.SOCKS5 -> socks5(s, cfg, host, port)
        Type.SOCKS4 -> socks4(s, cfg, host, port)
        Type.AUTO -> throw IllegalArgumentException("AUTO")
    }

    /**
     * Coba HTTP, SOCKS5, lalu SOCKS4. Jenis dianggap cocok bila proxy menjawab dengan protokolnya,
     * walaupun login atau tujuannya ditolak (galat itu dilaporkan terpisah oleh diagnosa).
     */
    fun detect(cfg: Config, timeoutMs: Int = 8_000): Type? {
        var lastConnectError: ProxyError? = null
        for (t in listOf(Type.HTTP, Type.SOCKS5, Type.SOCKS4)) {
            try {
                openTunnel(cfg.copy(type = t), PROBE_HOST, PROBE_PORT, timeoutMs).close()
                return t
            } catch (e: ProxyError) {
                when (e.stage) {
                    Stage.AUTH, Stage.TARGET -> return t
                    Stage.CONNECT -> { lastConnectError = e; break }
                    Stage.HANDSHAKE -> {}
                }
            }
        }
        lastConnectError?.let { throw it }
        return null
    }

    // ---------------------------------------------------------------- HTTP

    fun basicAuth(cfg: Config): String =
        "Basic " + Base64.getEncoder().encodeToString("${cfg.user}:${cfg.pass}".toByteArray(Charsets.UTF_8))

    private fun hostHeader(host: String, port: Int) = if (host.contains(':')) "[$host]:$port" else "$host:$port"

    private fun httpConnect(s: Socket, cfg: Config, host: String, port: Int) {
        val target = hostHeader(host, port)
        val req = buildString {
            append("CONNECT ").append(target).append(" HTTP/1.1\r\n")
            append("Host: ").append(target).append("\r\n")
            if (cfg.hasAuth) append("Proxy-Authorization: ").append(basicAuth(cfg)).append("\r\n")
            append("Proxy-Connection: Keep-Alive\r\n\r\n")
        }
        s.getOutputStream().apply { write(req.toByteArray(Charsets.ISO_8859_1)); flush() }
        val head = readHead(s.getInputStream()) ?: throw ProxyError(Stage.HANDSHAKE, "Proxy memutus koneksi tanpa jawaban.")
        val status = head.substringBefore("\r\n")
        if (!status.startsWith("HTTP/")) throw ProxyError(Stage.HANDSHAKE, "Bukan proxy HTTP.")
        val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
        when {
            code in 200..299 -> {}
            code == 407 -> throw ProxyError(Stage.AUTH,
                if (cfg.hasAuth) "Login proxy ditolak (407). Periksa username dan password." else "Proxy ini butuh username dan password (407).")
            code == 403 -> throw ProxyError(Stage.TARGET, "Proxy menolak tujuan $target (403).")
            else -> throw ProxyError(Stage.TARGET, "Proxy gagal membuka $target ($code).")
        }
    }

    /** Header HTTP sampai baris kosong, dibaca per byte agar data sesudahnya tidak ikut terbaca. */
    fun readHead(input: InputStream, max: Int = 64 * 1024): String? {
        val buf = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else throw EOFException("header terpotong")
            buf.write(b)
            state = when {
                b == '\r'.code && (state == 0 || state == 2) -> state + 1
                b == '\n'.code && (state == 1 || state == 3) -> state + 1
                else -> 0
            }
            if (state == 4) return buf.toString("ISO-8859-1")
            if (buf.size() > max) throw IOException("header terlalu panjang")
        }
    }

    // ---------------------------------------------------------------- SOCKS

    private val IPV4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    private fun ipv4(host: String): ByteArray? {
        val m = IPV4.find(host) ?: return null
        val parts = m.groupValues.drop(1).map { it.toInt() }
        if (parts.any { it > 255 }) return null
        return ByteArray(4) { parts[it].toByte() }
    }

    private fun readFully(input: InputStream, n: Int): ByteArray {
        val out = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(out, off, n - off)
            if (r < 0) throw EOFException()
            off += r
        }
        return out
    }

    private fun socks5(s: Socket, cfg: Config, host: String, port: Int) {
        val out = s.getOutputStream()
        val input = s.getInputStream()
        out.write(if (cfg.hasAuth) byteArrayOf(5, 2, 0, 2) else byteArrayOf(5, 1, 0))
        out.flush()
        val hello = readFully(input, 2)
        if (hello[0].toInt() != 5) throw ProxyError(Stage.HANDSHAKE, "Bukan proxy SOCKS5.")
        when (hello[1].toInt() and 0xFF) {
            0 -> {}
            2 -> {
                if (!cfg.hasAuth) throw ProxyError(Stage.AUTH, "Proxy ini butuh username dan password.")
                val u = cfg.user.toByteArray(Charsets.UTF_8)
                val p = cfg.pass.toByteArray(Charsets.UTF_8)
                if (u.size > 255 || p.size > 255) throw ProxyError(Stage.AUTH, "Username/password terlalu panjang untuk SOCKS5.")
                out.write(byteArrayOf(1, u.size.toByte()) + u + byteArrayOf(p.size.toByte()) + p)
                out.flush()
                val r = readFully(input, 2)
                if (r[1].toInt() != 0) throw ProxyError(Stage.AUTH, "Login proxy ditolak. Periksa username dan password.")
            }
            0xFF -> throw ProxyError(Stage.AUTH,
                if (cfg.hasAuth) "Proxy menolak cara login ini." else "Proxy ini butuh username dan password.")
            else -> throw ProxyError(Stage.HANDSHAKE, "Metode SOCKS5 tidak dikenal.")
        }
        val ip = ipv4(host)
        val addr = when {
            ip != null -> byteArrayOf(1) + ip
            host.contains(':') -> byteArrayOf(4) + java.net.InetAddress.getByName(host).address
            else -> {
                val h = host.toByteArray(Charsets.US_ASCII)
                if (h.size > 255) throw ProxyError(Stage.TARGET, "Nama host terlalu panjang.")
                byteArrayOf(3, h.size.toByte()) + h // DNS dikerjakan oleh proxy
            }
        }
        out.write(byteArrayOf(5, 1, 0) + addr + byteArrayOf((port shr 8).toByte(), port.toByte()))
        out.flush()
        val head = readFully(input, 4)
        val rep = head[1].toInt() and 0xFF
        if (rep != 0) throw ProxyError(Stage.TARGET, "Proxy gagal membuka ${hostHeader(host, port)}: " + socks5Reply(rep))
        val skip = when (head[3].toInt()) {
            1 -> 4
            4 -> 16
            3 -> input.read().also { if (it < 0) throw EOFException() }
            else -> throw ProxyError(Stage.HANDSHAKE, "Jawaban SOCKS5 tidak dikenal.")
        }
        readFully(input, skip + 2)
    }

    private fun socks5Reply(code: Int) = when (code) {
        1 -> "galat server proxy"
        2 -> "dilarang aturan proxy"
        3 -> "jaringan tidak terjangkau"
        4 -> "host tidak terjangkau"
        5 -> "koneksi ditolak"
        6 -> "waktu habis"
        7 -> "perintah tidak didukung"
        8 -> "jenis alamat tidak didukung"
        else -> "kode $code"
    }

    private fun socks4(s: Socket, cfg: Config, host: String, port: Int) {
        if (host.contains(':')) throw ProxyError(Stage.TARGET, "SOCKS4 tidak mendukung IPv6.")
        val ip = ipv4(host)
        val req = ByteArrayOutputStream()
        req.write(byteArrayOf(4, 1, (port shr 8).toByte(), port.toByte()))
        req.write(ip ?: byteArrayOf(0, 0, 0, 1)) // 0.0.0.x = SOCKS4a: nama host dikirim ke proxy
        req.write(cfg.user.toByteArray(Charsets.UTF_8)); req.write(0)
        if (ip == null) { req.write(host.toByteArray(Charsets.US_ASCII)); req.write(0) }
        s.getOutputStream().apply { write(req.toByteArray()); flush() }
        val r = readFully(s.getInputStream(), 8)
        val cd = r[1].toInt() and 0xFF
        if ((r[0].toInt() != 0 && r[0].toInt() != 4) || cd !in 0x5A..0x5D) throw ProxyError(Stage.HANDSHAKE, "Bukan proxy SOCKS4.")
        when (cd) {
            0x5A -> {}
            0x5C, 0x5D -> throw ProxyError(Stage.AUTH, "Proxy SOCKS4 menolak user ID.")
            else -> throw ProxyError(Stage.TARGET, "Proxy SOCKS4 menolak ${hostHeader(host, port)}.")
        }
    }
}
