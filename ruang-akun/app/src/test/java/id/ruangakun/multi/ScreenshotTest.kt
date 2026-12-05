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
}
