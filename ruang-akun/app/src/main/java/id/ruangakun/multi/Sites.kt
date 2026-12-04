package id.ruangakun.multi

import android.net.Uri

object Sites {
    class Site(val label: String, val url: String, val desktop: Boolean = false)

    val presets = listOf(
        Site("Muse (muse.ai)", "https://muse.ai"),
        Site("Instagram", "https://www.instagram.com/"),
        Site("Facebook", "https://m.facebook.com/"),
        Site("Threads", "https://www.threads.net/"),
        Site("WhatsApp Web", "https://web.whatsapp.com/", desktop = true),
        Site("TikTok", "https://www.tiktok.com/"),
        Site("X (Twitter)", "https://x.com/"),
        Site("YouTube", "https://m.youtube.com/"),
        Site("Gmail", "https://mail.google.com/"),
        Site("Shopee", "https://shopee.co.id/"),
        Site("Tokopedia", "https://www.tokopedia.com/"),
    )

    /** Terima "instagram.com" atau "https://..."; kembalikan null jika tidak valid. */
    fun normalize(input: String): String? {
        var s = input.trim()
        if (s.isEmpty() || s.contains(' ')) return null
        if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "https://$s"
        val host = Uri.parse(s).host ?: return null
        return if (host.contains('.')) s else null
    }
}
