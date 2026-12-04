package id.ruangakun.multi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Account(
    val id: String,
    var name: String,
    var color: Int,
    var homeUrl: String,
    var desktop: Boolean = false,
    /** Dinaikkan saat "Keluar", supaya akun mendapat profil WebView baru yang bersih. */
    var generation: Int = 0,
    var lastUrl: String? = null,
) {
    val profileName get() = "akun-$id-$generation"
}

class AccountStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("accounts", Context.MODE_PRIVATE)
    val accounts = mutableListOf<Account>()
    var activeId: String? = null
        set(value) { field = value; save() }

    init { load() }

    private fun load() {
        accounts.clear()
        val arr = JSONArray(prefs.getString("list", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            accounts += Account(
                id = o.getString("id"),
                name = o.getString("name"),
                color = o.getInt("color"),
                homeUrl = o.getString("url"),
                desktop = o.optBoolean("desktop", false),
                generation = o.optInt("gen", 0),
                lastUrl = o.optString("last").ifEmpty { null },
            )
        }
        activeId = prefs.getString("active", null)
    }

    fun save() {
        val arr = JSONArray()
        accounts.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("name", it.name); put("color", it.color)
                put("url", it.homeUrl); put("desktop", it.desktop); put("gen", it.generation)
                put("last", it.lastUrl ?: "")
            })
        }
        prefs.edit().putString("list", arr.toString()).putString("active", activeId).apply()
    }

    fun find(id: String?) = accounts.firstOrNull { it.id == id }

    fun add(name: String, url: String, desktop: Boolean): Account {
        val id = java.lang.Long.toString(System.currentTimeMillis(), 36) +
            java.lang.Integer.toString((0 until 1296).random(), 36)
        val used = accounts.map { it.color }.toSet()
        val color = PALETTE.firstOrNull { it !in used } ?: PALETTE[accounts.size % PALETTE.size]
        return Account(id, name, color, url, desktop).also { accounts += it; save() }
    }

    fun remove(acc: Account) { accounts.remove(acc); if (activeId == acc.id) activeId = null; save() }

    fun moveLeft(acc: Account) {
        val i = accounts.indexOf(acc)
        if (i > 0) { accounts.removeAt(i); accounts.add(i - 1, acc); save() }
    }

    // Profil WebView yang gagal dihapus (masih dipakai) dicoba lagi saat aplikasi dibuka.
    fun pendingProfileDeletes(): MutableSet<String> =
        prefs.getStringSet("pending_delete", emptySet())!!.toMutableSet()

    fun setPendingProfileDeletes(s: Set<String>) { prefs.edit().putStringSet("pending_delete", s).apply() }

    companion object {
        val PALETTE = intArrayOf(
            0xFF2DD4BF.toInt(), 0xFF38BDF8.toInt(), 0xFFA78BFA.toInt(), 0xFFF472B6.toInt(),
            0xFFFBBF24.toInt(), 0xFFA3E635.toInt(), 0xFFFB923C.toInt(), 0xFFFB7185.toInt(),
        )
    }
}
