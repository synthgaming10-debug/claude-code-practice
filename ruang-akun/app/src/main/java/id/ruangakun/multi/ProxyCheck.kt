package id.ruangakun.multi

import id.ruangakun.multi.ProxyClient.ProxyError
import id.ruangakun.multi.ProxyClient.Stage
import id.ruangakun.multi.ProxySettings.Config
import id.ruangakun.multi.ProxySettings.Type
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Diagnosa proxy langkah demi langkah dan tes kecepatan. Berjalan di thread latar;
 * [update] dipanggil di thread itu juga setiap kali ada langkah yang berubah.
 */
class ProxyCheck(private val update: (List<Step>) -> Unit) {

    enum class State { RUNNING, OK, FAIL, SKIP }

    class Step(val title: String) {
        @Volatile var state = State.RUNNING
        @Volatile var detail = ""
    }

    private val steps = ArrayList<Step>()
    @Volatile var cancelled = false

    private fun push() { if (!cancelled) update(steps.toList()) }
    private fun begin(title: String) = Step(title).also { steps += it; push() }
    private fun ok(s: Step, d: String) { s.state = State.OK; s.detail = d; push() }
    private fun fail(s: Step, d: String) { s.state = State.FAIL; s.detail = d; push() }
    private fun skip(s: Step, d: String) { s.state = State.SKIP; s.detail = d; push() }
    private fun now() = System.currentTimeMillis()

    /** Jalankan semua langkah. Hasilnya konfigurasi dengan jenis yang sudah pasti, atau null jika gagal. */
    fun diagnose(cfg: Config): Config? {
        val dns = begin("Alamat proxy (DNS)")
        var t = now()
        val addr = try {
            InetAddress.getAllByName(cfg.host).first()
        } catch (e: UnknownHostException) {
            fail(dns, "Host \"${cfg.host}\" tidak ditemukan. Periksa penulisan host dan koneksi internet HP.")
            return null
        }
        ok(dns, "${addr.hostAddress} · ${now() - t} ms")

        val tcp = begin("Koneksi ke proxy (port ${cfg.port})")
        t = now()
        try {
            ProxyClient.connectProxy(cfg, 10_000).close()
        } catch (e: ProxyError) {
            fail(tcp, "${e.message}\nPort tertutup, proxy mati, atau IP HP ini belum di-whitelist oleh penjual proxy.")
            return null
        }
        ok(tcp, "Terhubung · ${now() - t} ms")

        val kind = begin("Jenis proxy")
        var c = cfg
        if (cfg.type == Type.AUTO) {
            val found = runCatching { ProxyClient.detect(cfg) }.getOrNull()
            if (found == null) {
                fail(kind, "Tidak menjawab sebagai HTTP, SOCKS5, maupun SOCKS4.")
                return null
            }
            c = cfg.copy(type = found)
        }
        val login = begin("Login proxy")
        val route = begin("Membuka ${ProxyClient.PROBE_HOST} lewat proxy")
        t = now()
        val sock = try {
            ProxyClient.openTunnel(c, ProxyClient.PROBE_HOST, ProxyClient.PROBE_PORT, 15_000)
        } catch (e: ProxyError) {
            when (e.stage) {
                Stage.CONNECT, Stage.HANDSHAKE -> {
                    fail(kind, "Proxy tidak menjawab sebagai ${c.type.label}. ${e.message}\nCoba pilih jenis Otomatis.")
                    skip(login, "—"); skip(route, "—")
                }
                Stage.AUTH -> {
                    ok(kind, kindLabel(cfg, c)); fail(login, e.message.orEmpty()); skip(route, "—")
                }
                Stage.TARGET -> {
                    ok(kind, kindLabel(cfg, c)); ok(login, loginLabel(c)); fail(route, e.message.orEmpty())
                }
            }
            return null
        }
        ok(kind, kindLabel(cfg, c))
        ok(login, loginLabel(c))
        ok(route, "Terbuka · ${now() - t} ms")

        val tls = begin("Koneksi aman (HTTPS)")
        t = now()
        try {
            sock.soTimeout = 15_000
            val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(sock, ProxyClient.PROBE_HOST, ProxyClient.PROBE_PORT, true) as SSLSocket
            ssl.startHandshake()
            ok(tls, "${ssl.session.protocol} · ${now() - t} ms")
            runCatching { ssl.close() }
        } catch (e: IOException) {
            fail(tls, "Gagal: ${e.message ?: e.javaClass.simpleName}")
            runCatching { sock.close() }
            return null
        }

        val ip = begin("IP publik lewat proxy")
        withTunnel(c) { tunnel ->
            val info = runCatching { ipInfo(tunnel) }.getOrNull()
            if (info == null) fail(ip, "Tidak bisa membaca IP (ipwho.is / ipinfo.io tidak terjangkau).")
            else ok(ip, info)
        }
        return c
    }

    /** Waktu respons, kecepatan unduh dan unggah lewat proxy. */
    fun speed(cfg: Config) {
        var c = cfg
        if (c.type == Type.AUTO) {
            val s = begin("Mengenali jenis proxy")
            val found = runCatching { ProxyClient.detect(c) }.getOrNull()
            if (found == null) { fail(s, "Proxy tidak terjangkau. Jalankan Diagnosa untuk detailnya."); return }
            c = c.copy(type = found); ok(s, found.label)
        }
        withTunnel(c) { tunnel ->
            val ping = begin("Waktu respons (3×)")
            val times = (1..3).mapNotNull {
                if (cancelled) return@withTunnel
                runCatching {
                    val t = now()
                    val conn = open(tunnel, "https://www.google.com/generate_204")
                    conn.setRequestProperty("Connection", "close")
                    conn.responseCode
                    conn.disconnect()
                    now() - t
                }.getOrNull()
            }.sorted()
            if (times.isEmpty()) { fail(ping, "Proxy tidak menjawab."); return@withTunnel }
            ok(ping, "${times[times.size / 2]} ms (tercepat ${times.first()} ms)")

            val down = begin("Kecepatan unduh")
            try {
                val conn = open(tunnel, "https://speed.cloudflare.com/__down?bytes=$DOWN_BYTES")
                val t = now()
                var total = 0L
                conn.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (!cancelled && now() - t < DOWN_MAX_MS) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                    }
                }
                conn.disconnect()
                ok(down, rate(total, now() - t))
            } catch (e: IOException) {
                fail(down, "Gagal: ${e.message ?: e.javaClass.simpleName}")
            }
            if (cancelled) return@withTunnel

            val up = begin("Kecepatan unggah")
            try {
                val conn = open(tunnel, "https://speed.cloudflare.com/__up")
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(UP_BYTES)
                conn.setRequestProperty("Content-Type", "application/octet-stream")
                val t = now()
                conn.outputStream.use { out ->
                    val chunk = ByteArray(64 * 1024) { (it * 31).toByte() }
                    var left = UP_BYTES
                    while (left > 0 && !cancelled) {
                        val n = minOf(left, chunk.size)
                        out.write(chunk, 0, n)
                        left -= n
                    }
                }
                conn.responseCode
                ok(up, rate(UP_BYTES.toLong(), now() - t))
                conn.disconnect()
            } catch (e: IOException) {
                fail(up, "Gagal: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun kindLabel(asked: Config, used: Config) =
        used.type.label + if (asked.type == Type.AUTO) " (terdeteksi otomatis)" else " (cocok)"

    private fun loginLabel(c: Config) = if (c.hasAuth) "Diterima" else "Tanpa login"

    private fun rate(bytes: Long, ms: Long): String {
        val secs = maxOf(ms, 1) / 1000.0
        val mbps = bytes * 8 / secs / 1_000_000
        return String.format(java.util.Locale.US, "%.1f Mbps (%.1f MB dalam %.1f detik)", mbps, bytes / 1_000_000.0, secs)
    }

    private inline fun withTunnel(c: Config, block: (ProxyTunnel) -> Unit) {
        val tunnel = ProxyTunnel(c).start()
        try { block(tunnel) } finally { tunnel.stop() }
    }

    private fun open(tunnel: ProxyTunnel, url: String): HttpURLConnection {
        val p = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", tunnel.port))
        return (URL(url).openConnection(p) as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 20_000
            useCaches = false
            setRequestProperty("User-Agent", "RuangAkun")
        }
    }

    private fun ipInfo(tunnel: ProxyTunnel): String? {
        runCatching {
            val o = JSONObject(open(tunnel, "https://ipwho.is/").inputStream.bufferedReader().use { it.readText() })
            if (o.optBoolean("success", false)) {
                val place = listOf(o.optString("city"), o.optString("region"), o.optString("country"))
                    .filter { it.isNotBlank() }.distinct().joinToString(", ")
                val isp = o.optJSONObject("connection")?.let { it.optString("isp").ifBlank { it.optString("org") } }.orEmpty()
                return listOf(o.optString("ip"), place, isp).filter { it.isNotBlank() }.joinToString("\n")
            }
        }
        val o = JSONObject(open(tunnel, "https://ipinfo.io/json").inputStream.bufferedReader().use { it.readText() })
        if (!o.has("ip")) return null
        val place = listOf(o.optString("city"), o.optString("region"), o.optString("country"))
            .filter { it.isNotBlank() }.joinToString(", ")
        return listOf(o.optString("ip"), place, o.optString("org")).filter { it.isNotBlank() }.joinToString("\n")
    }

    companion object {
        private const val DOWN_BYTES = 25_000_000
        private const val DOWN_MAX_MS = 10_000L
        private const val UP_BYTES = 4_000_000
    }
}
