package id.ruangakun.multi

/**
 * Membersihkan teks balasan yang dibaca dari halaman chat: membuang label status
 * ("Still sending", "Muse is idle", "Thinking…") dan tombol (Copy, Retry) di awal/akhir.
 * Gagasan daftar status diadaptasi dari multi-agent-account-manager (Apache-2.0).
 */
object ReplyText {

    /** [busy]: ada label "masih bekerja". [idle]: ada label "selesai/diam". */
    data class Parsed(val text: String, val busy: Boolean, val idle: Boolean)

    private const val NAMES = "muse|hark|meta ai|chatgpt|gemini|claude|copilot|perplexity|ai"

    private val BUSY = Regex(
        "^(?:(?:$NAMES)\\s+)?(?:is\\s+)?(?:" +
            "still\\s+sending|sending|warming\\s*up|thinking|working(?:\\s+hard)?|searching(?:\\s+[\\w\\s]{0,30})?|" +
            "researching(?:\\s+[\\w\\s]{0,30})?|replying|retrieving|loading|reading|analy[sz]ing|generating|processing|" +
            "preparing|typing|connecting|writing|thought\\s+for\\s+\\d+\\s*s(?:econds)?|" +
            "sedang\\s+[\\p{L} ]{1,30}|mengetik|berpikir|mencari|memuat|mengirim|menganalisis|menyiapkan|" +
            "仍在发送中|发送中|正在[\\p{IsHan}]{1,10}|[\\p{IsHan}]{1,6}中" +
            ")[….\\s]*$",
        RegexOption.IGNORE_CASE,
    )

    private val IDLE = Regex(
        "^(?:(?:$NAMES)\\s+)?(?:is\\s+)?(?:idle|connected|online|ready|done|sent|read|seen|" +
            "siap|terhubung|terkirim|dibaca|selesai|空闲中|已连接|已阅读)[….\\s]*$",
        RegexOption.IGNORE_CASE,
    )

    private val CHROME = Regex(
        "^(?:$NAMES|message|messages|message\\s+(?:$NAMES)|pesan|copy|copy code|retry|share|edit|like|dislike|" +
            "regenerate|stop|send|salin|bagikan|coba lagi|ulangi|kirim|hentikan|消息|复制|重试|停止|发送|" +
            "\\d{1,2}[:.]\\d{2}(?:\\s*[ap]\\.?m\\.?)?|" +
            ".*(?:can make mistakes|bisa membuat kesalahan|bisa salah|ask anything|tanya apa saja).*)$",
        RegexOption.IGNORE_CASE,
    )

    private fun norm(s: String) = s.replace(Regex("\\s+"), " ").trim()

    fun clean(raw: String, prompt: String = ""): Parsed {
        var busy = false
        var idle = false
        val lines = raw.lines().map { it.trim() }.toMutableList()

        fun edge(line: String): Boolean {
            if (line.isEmpty()) return true
            return when {
                BUSY.matches(line) -> { busy = true; true }
                IDLE.matches(line) -> { idle = true; true }
                CHROME.matches(line) -> true
                else -> false
            }
        }
        while (lines.isNotEmpty() && edge(lines.first())) lines.removeAt(0)
        while (lines.isNotEmpty() && edge(lines.last())) lines.removeAt(lines.size - 1)

        var text = lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
        // Teks prompt kita sendiri (gelembung pengguna) bukan balasan.
        if (text.isNotEmpty() && prompt.isNotEmpty()) {
            val t = norm(text)
            val p = norm(prompt)
            if (t.contains("[Ruang Chat]") || (t.length >= 12 && p.contains(t))) text = ""
        }
        return Parsed(text, busy, idle)
    }
}
