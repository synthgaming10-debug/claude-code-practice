package id.ruangakun.multi

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Satu cookie dengan atributnya (format Cookie-Editor / EditThisCookie / Netscape). */
data class SiteCookie(
    val domain: String,
    val name: String,
    val value: String,
    val path: String = "/",
    val hostOnly: Boolean = false,
    val secure: Boolean = true,
    val httpOnly: Boolean = false,
    val sameSite: String? = null,
    /** Detik epoch; null = cookie sesi. */
    val expires: Long? = null,
) {
    val host get() = domain.trimStart('.')

    /** URL untuk CookieManager.setCookie. */
    val url get() = (if (secure) "https://" else "http://") + host + path.ifEmpty { "/" }

    /** Nilai untuk CookieManager.setCookie, lengkap dengan atribut. */
    fun header(nowSec: Long = System.currentTimeMillis() / 1000): String = buildString {
        append(name).append('=').append(value)
        val hostPrefixed = name.startsWith("__Host-")
        append("; Path=").append(if (hostPrefixed) "/" else path.ifEmpty { "/" })
        if (!hostOnly && !hostPrefixed) append("; Domain=").append(host)
        if (secure || hostPrefixed || name.startsWith("__Secure-")) append("; Secure")
        if (httpOnly) append("; HttpOnly")
        when (sameSite?.lowercase()) {
            "no_restriction", "none" -> if (secure) append("; SameSite=None")
            "lax" -> append("; SameSite=Lax")
            "strict" -> append("; SameSite=Strict")
        }
        // Cookie sesi dibuat bertahan agar login tetap ada setelah aplikasi ditutup.
        val maxAge = if (expires == null) MAX_AGE else expires - nowSec
        append("; Max-Age=").append(maxAge.coerceAtMost(MAX_AGE))
    }

    fun toJson(): JSONObject = JSONObject()
        .put("domain", domain).put("hostOnly", hostOnly).put("path", path).put("name", name).put("value", value)
        .put("secure", secure).put("httpOnly", httpOnly).put("sameSite", sameSite ?: "unspecified")
        .put("session", expires == null).apply { if (expires != null) put("expirationDate", expires) }

    companion object {
        const val MAX_AGE = 400L * 24 * 3600
        private const val BOM = "\uFEFF"

        /**
         * Hasil CookieManager.getCookie("https://host/") hanya "a=1; b=2" tanpa atribut.
         * Disimpan sebagai cookie domain [host], aman, SameSite=None, berlaku lama.
         */
        fun fromHeader(host: String, header: String?, nowSec: Long = System.currentTimeMillis() / 1000): List<SiteCookie> =
            header.orEmpty().split(';').mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val name = part.substring(0, eq).trim()
                if (name.isEmpty()) null
                else SiteCookie(host, name, part.substring(eq + 1).trim(), "/", hostOnly = name.startsWith("__Host-"),
                    secure = true, httpOnly = false, sameSite = "no_restriction", expires = nowSec + MAX_AGE)
            }

        fun fromJson(o: JSONObject): SiteCookie? {
            val domain = o.optString("domain").ifEmpty { o.optString("host") }
            val name = o.optString("name")
            if (domain.isEmpty() || name.isEmpty()) return null
            val exp = when {
                o.optBoolean("session", false) -> null
                o.has("expirationDate") -> o.optDouble("expirationDate").toLong()
                o.has("expires") -> o.optDouble("expires").toLong().takeIf { it > 0 }
                else -> null
            }
            return SiteCookie(domain, name, o.optString("value"), o.optString("path", "/").ifEmpty { "/" },
                o.optBoolean("hostOnly", !domain.startsWith(".")), o.optBoolean("secure", true),
                o.optBoolean("httpOnly", false), o.optString("sameSite").takeIf { it.isNotEmpty() && it != "unspecified" }, exp)
        }

        /**
         * Daftar cookie dari file: array JSON (Cookie-Editor, EditThisCookie) atau cookies.txt (Netscape).
         * null jika formatnya tidak dikenali.
         */
        fun parseList(text: String): List<SiteCookie>? {
            val t = text.trim().removePrefix(BOM)
            if (t.startsWith("[")) return runCatching {
                val a = JSONArray(t)
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::fromJson) }
            }.getOrNull()
            val out = ArrayList<SiteCookie>()
            for (raw in t.lines()) {
                var line = raw.trim()
                var httpOnly = false
                if (line.startsWith("#HttpOnly_")) { httpOnly = true; line = line.removePrefix("#HttpOnly_") }
                if (line.isEmpty() || line.startsWith("#")) continue
                val f = line.split('\t')
                if (f.size < 7) continue
                val exp = f[4].toLongOrNull()?.takeIf { it > 0 }
                out += SiteCookie(f[0], f[5], f[6], f[2], hostOnly = !f[1].equals("TRUE", true),
                    secure = f[3].equals("TRUE", true), httpOnly = httpOnly, expires = exp)
            }
            return out.takeIf { it.isNotEmpty() }
        }
    }
}

/** File cadangan sesi Ruang Akun, opsional dikunci kata sandi (AES-GCM, kunci dari PBKDF2). */
object BackupFile {
    class Entry(
        val id: String, val name: String, val url: String, val desktop: Boolean, val color: Int,
        val cookies: List<SiteCookie>,
    )

    class NeedPassword : Exception("File ini dikunci kata sandi.")
    class WrongPassword : Exception("Kata sandi salah atau file rusak.")
    class NotBackup : Exception("Bukan file cadangan Ruang Akun.")

    private const val ITER = 120_000

    fun encode(entries: List<Entry>, password: String?, nowMs: Long = System.currentTimeMillis()): String {
        val accounts = JSONArray()
        for (e in entries) {
            accounts.put(JSONObject().put("id", e.id).put("name", e.name).put("url", e.url).put("desktop", e.desktop)
                .put("color", e.color).put("cookies", JSONArray().apply { e.cookies.forEach { put(it.toJson()) } }))
        }
        val plain = JSONObject().put("accounts", accounts)
        val root = JSONObject().put("app", "Ruang Akun").put("format", 1).put("exported", nowMs)
        if (password.isNullOrEmpty()) return root.put("accounts", accounts).toString(2)
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        val data = c.doFinal(plain.toString().toByteArray(Charsets.UTF_8))
        return root.put("encrypted", JSONObject().put("kdf", "PBKDF2WithHmacSHA256").put("iter", ITER)
            .put("salt", b64(salt)).put("iv", b64(iv)).put("data", b64(data))).toString(2)
    }

    fun isEncrypted(text: String) = runCatching { JSONObject(text.trim()).has("encrypted") }.getOrDefault(false)

    fun isBackup(text: String) = runCatching { JSONObject(text.trim()).optString("app") == "Ruang Akun" }.getOrDefault(false)

    fun decode(text: String, password: String?): List<Entry> {
        val root = runCatching { JSONObject(text.trim()) }.getOrNull() ?: throw NotBackup()
        if (root.optString("app") != "Ruang Akun") throw NotBackup()
        val body = root.optJSONObject("encrypted")?.let { enc ->
            if (password.isNullOrEmpty()) throw NeedPassword()
            try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key(password, unb64(enc.getString("salt")), enc.optInt("iter", ITER)),
                    GCMParameterSpec(128, unb64(enc.getString("iv"))))
                JSONObject(String(c.doFinal(unb64(enc.getString("data"))), Charsets.UTF_8))
            } catch (e: Exception) {
                throw WrongPassword()
            }
        } ?: root
        val a = body.optJSONArray("accounts") ?: throw NotBackup()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val cs = o.optJSONArray("cookies") ?: JSONArray()
            Entry(o.optString("id"), o.optString("name"), o.optString("url"), o.optBoolean("desktop"), o.optInt("color"),
                (0 until cs.length()).mapNotNull { cs.optJSONObject(it)?.let(SiteCookie::fromJson) })
        }
    }

    private fun key(password: String, salt: ByteArray, iter: Int = ITER): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iter, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.DEFAULT)
}

/** Domain tempat situs menyimpan cookie login, selain host alamat akun itu sendiri. */
object CookieDomains {
    private val google = listOf("google.com", "accounts.google.com", "www.google.com", "youtube.com", "www.youtube.com", "m.youtube.com")
    private val extra = mapOf(
        "chatgpt.com" to listOf("chatgpt.com", "auth.openai.com", "openai.com"),
        "gemini.google.com" to google + "gemini.google.com",
        "mail.google.com" to google + "mail.google.com",
        "youtube.com" to google,
        "meta.ai" to listOf("meta.ai", "www.meta.ai", "facebook.com", "www.facebook.com"),
        "facebook.com" to listOf("facebook.com", "www.facebook.com", "m.facebook.com"),
        "instagram.com" to listOf("instagram.com", "www.instagram.com"),
        "threads.net" to listOf("threads.net", "www.threads.net", "instagram.com", "www.instagram.com"),
        "x.com" to listOf("x.com", "twitter.com"),
        "tiktok.com" to listOf("tiktok.com", "www.tiktok.com"),
        "copilot.microsoft.com" to listOf("copilot.microsoft.com", "microsoft.com", "login.live.com", "login.microsoftonline.com", "bing.com", "www.bing.com"),
        "perplexity.ai" to listOf("perplexity.ai", "www.perplexity.ai"),
        "claude.ai" to listOf("claude.ai"),
    )

    /** Host yang dibaca cookie-nya untuk akun dengan alamat [urls] (alamat utama + halaman terakhir). */
    fun hosts(urls: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (u in urls) {
            val host = runCatching { java.net.URI(u).host }.getOrNull()?.lowercase() ?: continue
            val key = host.removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
            extra[key]?.let(out::addAll)
            out += parentOf(host)
            out += host
        }
        return out.toList()
    }

    /** "a.b.example.co.id" → "example.co.id"; "web.whatsapp.com" → "whatsapp.com". */
    fun parentOf(host: String): String {
        val parts = host.split('.')
        val second = setOf("co", "com", "net", "org", "ac", "go", "or", "my", "web", "sch", "gov", "edu")
        val n = if (parts.size >= 3 && parts[parts.size - 2] in second && parts.last().length == 2) 3 else 2
        return parts.takeLast(minOf(n, parts.size)).joinToString(".")
    }

    /**
     * Gabungkan hasil getCookie dari beberapa host. Cookie domain yang terlihat di induk dan anak
     * disimpan sekali saja, di host terpendek (paling umum).
     */
    fun merge(perHost: List<Pair<String, String?>>, nowSec: Long = System.currentTimeMillis() / 1000): List<SiteCookie> {
        val kept = ArrayList<SiteCookie>()
        for ((host, header) in perHost.distinctBy { it.first }.sortedBy { it.first.count { c -> c == '.' } }) {
            for (c in SiteCookie.fromHeader(host, header, nowSec)) {
                val dup = kept.any {
                    it.name == c.name && it.value == c.value && (host == it.host || host.endsWith("." + it.host))
                }
                if (!dup) kept += c
            }
        }
        return kept
    }
}
