package id.ruangakun.multi

import android.content.Context

/** Proxy HTTP untuk semua akun di aplikasi. Disimpan di penyimpanan privat aplikasi. */
class ProxySettings(ctx: Context) {
    data class Config(val host: String, val port: Int, val user: String, val pass: String) {
        val rule get() = "http://$host:$port"
        val hasAuth get() = user.isNotEmpty()
    }

    private val prefs = ctx.getSharedPreferences("proxy", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false) && config != null
        set(v) { prefs.edit().putBoolean("enabled", v).apply() }

    var config: Config?
        get() {
            val host = prefs.getString("host", "").orEmpty()
            val port = prefs.getInt("port", 0)
            if (host.isEmpty() || port !in 1..65535) return null
            return Config(host, port, prefs.getString("user", "").orEmpty(), prefs.getString("pass", "").orEmpty())
        }
        set(c) {
            prefs.edit()
                .putString("host", c?.host.orEmpty()).putInt("port", c?.port ?: 0)
                .putString("user", c?.user.orEmpty()).putString("pass", c?.pass.orEmpty())
                .apply()
        }

    companion object {
        /**
         * Baca format yang umum dari penjual proxy:
         *   host:port   host:port:user:pass   user:pass@host:port   http://user:pass@host:port
         */
        fun parse(raw: String): Config? {
            var s = raw.trim().substringBefore('\n').trim()
            s = s.removePrefix("http://").removePrefix("https://")
            if (s.isEmpty() || s.contains(' ')) return null
            var user = ""
            var pass = ""
            val at = s.lastIndexOf('@')
            val hostPart: String
            if (at >= 0) {
                val cred = s.substring(0, at)
                hostPart = s.substring(at + 1)
                user = cred.substringBefore(':')
                pass = cred.substringAfter(':', "")
            } else {
                val parts = s.split(':')
                when (parts.size) {
                    2 -> {}
                    4 -> { user = parts[2]; pass = parts[3] }
                    else -> if (parts.size > 4) { user = parts[2]; pass = parts.drop(3).joinToString(":") } else return null
                }
                hostPart = parts[0] + ":" + parts[1]
            }
            val host = hostPart.substringBefore(':').trim()
            val port = hostPart.substringAfter(':', "").trimEnd('/').toIntOrNull() ?: return null
            if (host.isEmpty() || port !in 1..65535) return null
            return Config(host, port, user, pass)
        }
    }
}
