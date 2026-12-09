package id.ruangakun.multi

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Pratinjau tampilan tanpa HP/emulator. Jalankan dengan -Pscreenshots=1. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-xxhdpi")
class ScreenshotTest {

    @Before
    fun setUp() {
        assumeTrue(System.getProperty("screenshots").orEmpty().isNotEmpty())
        MainActivity.previewMultiProfile = true
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val list = JSONArray()
        fun add(id: String, name: String, color: Long, url: String, fav: Boolean, opened: Long) {
            list.put(JSONObject().apply {
                put("id", id); put("name", name); put("color", color.toInt()); put("url", url)
                put("fav", fav); put("opened", opened)
            })
        }
        add("a1", "Muse - b3", 0xFF0D9488, "https://muse.ai", true, now - 2 * hour)
        add("a2", "Muse - tj", 0xFF0284C7, "https://muse.ai", true, now - 26 * hour)
        add("a3", "Muse - pa", 0xFF7C3AED, "https://muse.ai", false, 0)
        add("a4", "Muse - rp", 0xFFDB2777, "https://muse.ai", false, 0)
        add("a5", "Toko Batik", 0xFFD97706, "https://www.instagram.com/", false, 0)
        add("a6", "Pribadi", 0xFF16A34A, "https://www.instagram.com/", false, 0)
        add("a7", "CS Toko", 0xFFEA580C, "https://web.whatsapp.com/", false, 0)
        RuntimeEnvironment.getApplication().getSharedPreferences("accounts", Context.MODE_PRIVATE)
            .edit().putString("list", list.toString()).commit()
    }

    private fun save(view: View, name: String) {
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File(System.getProperty("screenshotDir")!!).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun home() {
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        save(act.window.decorView, "1-beranda")
    }

    @Test
    fun premium() {
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        act.showPremium(null)
        ShadowLooper.idleMainLooper()
        val d: Dialog = ShadowDialog.getLatestDialog()
        save(d.window!!.decorView, "2-premium")
    }

    @Test
    fun proxy() {
        RuntimeEnvironment.getApplication().getSharedPreferences("proxy", Context.MODE_PRIVATE).edit()
            .putString("host", "gate.example.net").putInt("port", 8080)
            .putString("user", "res-sg").putString("pass", "rahasia123").putBoolean("enabled", true).commit()
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        act.network.showProxyDialog()
        ShadowLooper.idleMainLooper()
        save(ShadowDialog.getLatestDialog().window!!.decorView, "3-proxy")
        act.network.showVpnDialog()
        ShadowLooper.idleMainLooper()
        save(ShadowDialog.getLatestDialog().window!!.decorView, "4-vpn")
    }

    @Test
    fun chat() {
        val now = System.currentTimeMillis()
        val msgs = JSONArray()
        fun msg(id: Long, author: String, name: String, color: Long, text: String, state: String = "DONE") {
            msgs.put(JSONObject().put("id", id).put("author", author).put("name", name).put("color", color.toInt())
                .put("text", text).put("time", now).put("state", state))
        }
        // Lampiran foto + teks pada pesan pengguna.
        val dir = File(RuntimeEnvironment.getApplication().filesDir, "chat_files").apply { mkdirs() }
        val photo = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).apply { drawColor(0xFF0F766E.toInt()); drawCircle(320f, 240f, 150f, android.graphics.Paint().apply { color = 0xFFF59E0B.toInt() }) }
        }
        File(dir, "img_t.jpg").outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        File(dir, "txt_t.txt").writeText("Menu: kopi susu, americano")
        msg(1, "user", "Kamu", 0xFF0F766E, "Ide nama untuk toko kopi kecil di Bandung? Saling kasih masukan ya.")
        msgs.getJSONObject(0).put("att", JSONArray()
            .put(JSONObject().put("kind", "IMAGE").put("name", "etalase.jpg").put("file", "img_t.jpg"))
            .put(JSONObject().put("kind", "TEXT").put("name", "menu.txt").put("file", "txt_t.txt")))
        msg(2, "acc:a1", "Muse - b3", 0xFF0D9488, "Coba \"Seduh Lembang\": dekat dengan suasana sejuk Bandung dan mudah diingat.")
        msg(3, "bot:k1", "Analis", 0xFF7C3AED, "Setuju dengan Muse - b3 soal nuansa lokal. Tapi \"Lembang\" bisa membatasi jika nanti buka cabang. Alternatif: \"Seduh Priangan\".")
        msg(4, "acc:a2", "Muse - tj", 0xFF0284C7, "", "PENDING")
        val bots = JSONArray().put(JSONObject().put("id", "k1").put("name", "Analis").put("base", "https://api.openai.com/v1")
            .put("key", "").put("model", "gpt-4o-mini").put("persona", "").put("color", 0xFF7C3AED.toInt()))
        RuntimeEnvironment.getApplication().getSharedPreferences("chat", Context.MODE_PRIVATE).edit()
            .putString("members", JSONArray(listOf("acc:a1", "acc:a2", "bot:k1")).toString())
            .putString("bots", bots.toString()).putString("messages", msgs.toString()).commit()
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        act.showChat()
        ShadowLooper.idleMainLooper()
        save(act.window.decorView, "5-ruang-chat")
    }

    @Test
    fun lockAndBackup() {
        RuntimeEnvironment.getApplication().getSharedPreferences("lock", Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", true).commit()
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        save(act.window.decorView, "6-kunci")
    }

    @Test
    fun proxyProfiles() {
        val profiles = JSONArray()
            .put(JSONObject().put("id", "p1").put("name", "Proxy SG").put("host", "gate.example.net").put("port", 1080)
                .put("user", "res-sg").put("pass", "x").put("type", "SOCKS5"))
            .put(JSONObject().put("id", "p2").put("name", "Proxy ID").put("host", "203.0.113.7").put("port", 3128)
                .put("user", "").put("pass", "").put("type", "HTTP"))
            .put(JSONObject().put("id", "p3").put("name", "Proxy baru").put("host", "198.51.100.2").put("port", 9000)
                .put("user", "a").put("pass", "b").put("type", "AUTO"))
        RuntimeEnvironment.getApplication().getSharedPreferences("proxy", Context.MODE_PRIVATE).edit()
            .putString("profiles", profiles.toString()).putString("active", "p1").putBoolean("enabled", true).commit()
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        act.network.showProxyDialog()
        ShadowLooper.idleMainLooper()
        save(ShadowDialog.getLatestDialog().window!!.decorView, "7-proxy-profil")
    }
}
