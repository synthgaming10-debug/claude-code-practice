package id.ruangakun.multi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadsTest {
    @Test fun base64DataUrl() {
        val d = DataUrl.parse("data:image/png;base64,iVBORw0KGgo=")!!
        assertEquals("image/png", d.mime)
        assertArrayEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10), d.bytes)
    }

    @Test fun textDataUrl() {
        val d = DataUrl.parse("data:text/plain;charset=utf-8,halo%20dunia+1")!!
        assertEquals("text/plain", d.mime)
        assertEquals("halo dunia+1", String(d.bytes))
    }

    @Test fun notDataUrl() {
        assertNull(DataUrl.parse("https://x/y.png"))
        assertNull(DataUrl.parse("data:image/png;base64"))
    }

    @Test fun fileNames() {
        assertEquals("gambar.png", Downloads.fileName("gambar.png", "image/png"))
        assertEquals("kucing.png", Downloads.fileName("kucing", "image/png"))
        assertEquals("a_b_c.jpg", Downloads.fileName("a:b*c.jpg", "image/jpeg"))
        assertEquals("x.webp", Downloads.fileName("../../x.webp", null))
        val auto = Downloads.fileName("", "image/webp")
        assertTrue(auto, auto.startsWith("RuangAkun_") && auto.endsWith(".webp"))
    }
}
