package id.ruangakun.multi

import android.net.Uri

object Sites {
    enum class Category { AI, SOCIAL, OTHER }

    class Site(val label: String, val url: String, val category: Category, val desktop: Boolean = false) {
        val key get() = key(url)
    }

    val presets = listOf(
        Site("Muse AI", "https://muse.ai", Category.AI),
        Site("Meta AI", "https://www.meta.ai/", Category.AI),
        Site("ChatGPT", "https://chatgpt.com/", Category.AI),
        Site("Gemini", "https://gemini.google.com/", Category.AI),
        Site("Claude", "https://claude.ai/", Category.AI),
        Site("Perplexity", "https://www.perplexity.ai/", Category.AI),
        Site("Copilot", "https://copilot.microsoft.com/", Category.AI),
        Site("Instagram", "https://www.instagram.com/", Category.SOCIAL),
        Site("Facebook", "https://m.facebook.com/", Category.SOCIAL),
        Site("Threads", "https://www.threads.net/", Category.SOCIAL),
        Site("TikTok", "https://www.tiktok.com/", Category.SOCIAL),
        Site("X (Twitter)", "https://x.com/", Category.SOCIAL),
        Site("YouTube", "https://m.youtube.com/", Category.SOCIAL),
        Site("WhatsApp Web", "https://web.whatsapp.com/", Category.SOCIAL, desktop = true),
        Site("Telegram Web", "https://web.telegram.org/", Category.SOCIAL),
        Site("Gmail", "https://mail.google.com/", Category.OTHER),
        Site("Shopee", "https://shopee.co.id/", Category.OTHER),
        Site("Tokopedia", "https://www.tokopedia.com/", Category.OTHER),
    )

    /** Kunci pengelompokan: host tanpa awalan www./m./mobile. */
    fun key(url: String): String {
        val host = Uri.parse(url).host?.lowercase() ?: return url
        return host.removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
    }

    fun find(url: String): Site? {
        val k = key(url)
        return presets.firstOrNull { it.key == k }
    }

    fun title(url: String) = find(url)?.label ?: key(url)

    fun category(url: String) = find(url)?.category ?: Category.OTHER

    /** Terima "instagram.com" atau "https://..."; kembalikan null jika tidak valid. */
    fun normalize(input: String): String? {
        var s = input.trim()
        if (s.isEmpty() || s.contains(' ')) return null
        if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "https://$s"
        val host = Uri.parse(s).host ?: return null
        return if (host.contains('.')) s else null
    }
}
