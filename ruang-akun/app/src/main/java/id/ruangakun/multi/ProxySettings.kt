package id.ruangakun.multi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Daftar proxy tersimpan; satu yang aktif dipakai semua akun di aplikasi.
 * Lalu lintas WebView lewat [ProxyTunnel] di HP, yang meneruskannya ke proxy ini (HTTP, SOCKS5 atau SOCKS4).
 */
class ProxySettings(ctx: Context) {

    enum class Type(val label: String) { AUTO("Otomatis"), HTTP("HTTP"), SOCKS5("SOCKS5"), SOCKS4("SOCKS4") }

    data class Config(
        val host: String,
        val port: Int,
        val user: String = "",
        val pass: String = "",
        val type: Type = Type.AUTO,
    ) {
        val hasAuth get() = user.isNotEmpty()
        val address get() = if (host.contains(':')) "[$host]:$port" else "$host:$port"
        /** Untuk ditampilkan: "SOCKS5 · host:port". */
        val summary get() = (if (type == Type.AUTO) "" else type.label + " · ") + address
    }

    class Profile(val id: String, var name: String, var config: Config)

    private val prefs = ctx.getSharedPreferences("proxy", Context.MODE_PRIVATE)
    val profiles = ArrayList<Profile>()
    var activeId: String? = null
        private set

    init { load() }

    val active: Profile? get() = profiles.firstOrNull { it.id == activeId } ?: profiles.firstOrNull()
    val config: Config? get() = active?.config

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false) && config != null
        set(v) { prefs.edit().putBoolean("enabled", v).apply() }

    fun select(p: Profile) { activeId = p.id; save() }

    fun add(name: String, c: Config): Profile =
        Profile(UUID.randomUUID().toString().take(8), name, c).also { profiles += it; if (activeId == null) activeId = it.id; save() }

    fun remove(p: Profile) {
        profiles.remove(p)
        if (activeId == p.id) activeId = profiles.firstOrNull()?.id
        if (profiles.isEmpty()) enabled = false
        save()
    }

    fun nextName(): String {
        var i = profiles.size + 1
        while (profiles.any { it.name == "Proxy $i" }) i++
        return "Proxy $i"
    }

    private fun load() {
        profiles.clear()
        val raw = prefs.getString("profiles", null)
        if (raw == null) {
            // Versi 1.3.x: satu proxy HTTP di kunci host/port/user/pass.
            val host = prefs.getString("host", "").orEmpty()
            val port = prefs.getInt("port", 0)
            if (host.isNotEmpty() && port in 1..65535) {
                val c = Config(host, port, prefs.getString("user", "").orEmpty(), prefs.getString("pass", "").orEmpty(), Type.HTTP)
                profiles += Profile("p1", "Proxy 1", c)
                activeId = "p1"
                save()
            }
            return
        }
        runCatching {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val type = runCatching { Type.valueOf(o.optString("type")) }.getOrDefault(Type.AUTO)
                profiles += Profile(o.getString("id"), o.optString("name"),
                    Config(o.getString("host"), o.getInt("port"), o.optString("user"), o.optString("pass"), type))
            }
        }
        activeId = prefs.getString("active", null)
    }

    fun save() {
        val a = JSONArray()
        for (p in profiles) {
            val c = p.config
            a.put(JSONObject().put("id", p.id).put("name", p.name).put("host", c.host).put("port", c.port)
                .put("user", c.user).put("pass", c.pass).put("type", c.type.name))
        }
        prefs.edit().putString("profiles", a.toString()).putString("active", activeId)
            .remove("host").remove("port").remove("user").remove("pass")
            .apply()
    }

    companion object {
        private val SCHEME = Regex("^(https?|socks5h?|socks4a?|socks)://", RegexOption.IGNORE_CASE)

        private fun typeOf(word: String?): Type = when (word?.trim()?.lowercase()?.removeSuffix("://")) {
            "http", "https" -> Type.HTTP
            "socks5", "socks5h", "socks" -> Type.SOCKS5
            "socks4", "socks4a" -> Type.SOCKS4
            else -> Type.AUTO
        }

        private fun valid(host: String, port: Int?): Boolean =
            host.isNotEmpty() && !host.any { it.isWhitespace() } && port != null && port in 1..65535

        /**
         * Baca format yang umum dari penjual proxy:
         *   host:port   host:port:user:pass   user:pass@host:port   socks5://user:pass@host:port
         *   JSON {"host","port","username","password","type"}   teks berlabel "Host: … Port: …"
         */
        fun parse(raw: String): Config? {
            val text = raw.trim()
            if (text.isEmpty()) return null
            if (text.startsWith("{")) return parseJson(text)
            parseLabeled(text)?.let { return it }
            return parseLine(text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null)
        }

        /** Beberapa proxy sekaligus (satu per baris, atau array JSON). */
        fun parseAll(raw: String): List<Config> {
            val text = raw.trim()
            if (text.startsWith("[")) {
                return runCatching {
                    val a = JSONArray(text)
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> parseJson(o.toString()) } }
                }.getOrDefault(emptyList())
            }
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val each = lines.mapNotNull { parseLine(it) }
            return if (each.size >= 2 && each.size == lines.size) each else listOfNotNull(parse(text))
        }

        private fun parseLine(line: String): Config? {
            var s = line.trim()
            var type = Type.AUTO
            SCHEME.find(s)?.let { m -> type = typeOf(m.groupValues[1]); s = s.substring(m.range.last + 1) }
            s = s.trimEnd('/')
            if (s.isEmpty() || s.any { it.isWhitespace() }) return null
            var user = ""
            var pass = ""
            val host: String
            val port: Int?
            val at = s.lastIndexOf('@')
            if (at >= 0) {
                val cred = s.substring(0, at)
                user = cred.substringBefore(':')
                pass = cred.substringAfter(':', "")
                val hp = s.substring(at + 1)
                host = hp.substringBeforeLast(':').removePrefix("[").removeSuffix("]")
                port = hp.substringAfterLast(':', "").toIntOrNull()
            } else {
                val parts = s.split(':')
                if (parts.size < 2 || parts.size == 3) return null
                host = parts[0]
                port = parts[1].toIntOrNull()
                if (parts.size >= 4) { user = parts[2]; pass = parts.drop(3).joinToString(":") }
            }
            if (!valid(host, port)) return null
            return Config(host, port!!, user, pass, type)
        }

        private fun parseJson(text: String): Config? = runCatching {
            val o = JSONObject(text)
            fun pick(vararg keys: String) = keys.firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() } }.orEmpty()
            val host = pick("host", "hostname", "server", "ip", "address", "proxy_address")
            val port = pick("port", "proxy_port").toIntOrNull()
            if (!valid(host, port)) return null
            Config(host, port!!, pick("username", "user", "login"), pick("password", "pass"),
                typeOf(pick("type", "protocol", "scheme")))
        }.getOrNull()

        private val LABEL = Regex("^\\s*([A-Za-z ]+?)\\s*[:=]\\s*(.+?)\\s*$")

        private fun parseLabeled(text: String): Config? {
            val map = HashMap<String, String>()
            for (line in text.lines()) {
                val m = LABEL.find(line) ?: continue
                map[m.groupValues[1].lowercase().replace(" ", "")] = m.groupValues[2]
            }
            val host = map["host"] ?: map["hostname"] ?: map["server"] ?: map["ip"] ?: map["address"] ?: return null
            val port = (map["port"] ?: return null).toIntOrNull()
            if (!valid(host, port)) return null
            return Config(host, port!!, map["username"] ?: map["user"] ?: map["login"] ?: "",
                map["password"] ?: map["pass"] ?: "", typeOf(map["type"] ?: map["protocol"]))
        }
    }
}
