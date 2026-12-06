package id.ruangakun.multi

import org.json.JSONObject

/**
 * Logika Ruang Chat tanpa tampilan: siapa yang menjawab, apa yang dikirim ke tiap peserta.
 * Pola mode & ringkasan konteks diadaptasi dari multi-agent-account-manager (Apache-2.0).
 */
object ChatPrompt {
    const val USER = "user"

    /** Satu baris percakapan yang sudah selesai. [id] selalu naik. */
    data class Line(val id: Long, val authorId: String, val name: String, val text: String)

    enum class Role { ANSWER, RELAY, REVIEW, DISCUSS }

    private const val LINE_MAX = 1500
    private const val PROMPT_MAX = 6000
    private const val FIRST_TURN_LINES = 8
    private const val API_HISTORY = 24

    fun clip(s: String, max: Int): String {
        val t = s.trim()
        return if (t.length <= max) t else t.take(max - 1).trimEnd() + "…"
    }

    /**
     * Peserta yang disebut dengan @Nama. Kosong berarti semua menjawab.
     * Nama terpanjang dicocokkan lebih dulu agar "@Gemini 2" tidak tertukar dengan "@Gemini".
     */
    fun mentioned(text: String, members: List<Pair<String, String>>): List<String> {
        val lower = text.lowercase()
        val hits = mutableListOf<String>()
        var masked = lower
        for ((id, name) in members.sortedByDescending { it.second.length }) {
            val tag = "@" + name.lowercase()
            var at = masked.indexOf(tag)
            var found = false
            while (at >= 0) {
                val end = at + tag.length
                val boundary = end >= masked.length || !masked[end].isLetterOrDigit()
                if (boundary) {
                    found = true
                    masked = masked.substring(0, at) + " ".repeat(tag.length) + masked.substring(end)
                }
                at = masked.indexOf(tag, if (boundary) at else end)
            }
            if (found) hits += id
        }
        // Urutan jawaban mengikuti urutan peserta, bukan urutan sebutan.
        return members.map { it.first }.filter { it in hits }
    }

    /** Pesan yang belum dilihat peserta [memberId] (tanpa pesannya sendiri). */
    fun delta(history: List<Line>, memberId: String, seenId: Long?): List<Line> {
        val others = history.filter { it.authorId != memberId }
        return if (seenId == null) others.takeLast(FIRST_TURN_LINES) else others.filter { it.id > seenId }
    }

    private fun instruction(role: Role, me: String, reviewOf: String?): String = when (role) {
        Role.ANSWER -> "Jawab pesan terakhir pengguna."
        Role.RELAY -> "Jawab pesan terakhir pengguna. Jika peserta lain sudah menjawab, tanggapi atau lengkapi jawaban mereka, jangan mengulang."
        Role.REVIEW -> "Tinjau jawaban ${reviewOf ?: "peserta sebelumnya"}: sebutkan yang keliru atau kurang, lalu beri perbaikan singkat."
        Role.DISCUSS -> "Lanjutkan diskusi: tanggapi pendapat peserta lain, katakan setuju atau tidak beserta alasannya, dan tambahkan sudut pandangmu sebagai $me."
    }

    fun closingLine(me: String) = "Balas sebagai $me saja, langsung ke isi, tanpa menyalin percakapan di atas."

    /** Teks yang diketik ke kolom chat situs web (akun yang sudah login). */
    fun webPrompt(me: String, others: List<String>, delta: List<Line>, role: Role, reviewOf: String? = null): String {
        val head = buildString {
            append("[Ruang Chat] Kamu adalah \"").append(me).append("\" dalam obrolan grup")
            if (others.isNotEmpty()) append(" bersama ").append(others.joinToString(", "))
            append(" dan pengguna. Jawab dengan bahasa yang dipakai pengguna.")
        }
        val tail = "Tugasmu: " + instruction(role, me, reviewOf) + "\n" + closingLine(me)
        val budget = PROMPT_MAX - head.length - tail.length - 40
        val lines = ArrayList<String>()
        var used = 0
        for (l in delta.asReversed()) {
            val who = if (l.authorId == USER) "Pengguna" else l.name
            val s = "— $who: " + clip(l.text, LINE_MAX)
            if (used + s.length > budget && lines.isNotEmpty()) break
            lines.add(0, s)
            used += s.length + 1
        }
        return buildString {
            append(head).append("\n\n")
            if (lines.isNotEmpty()) {
                append("Percakapan terbaru:\n")
                lines.forEach { append(it).append('\n') }
                append('\n')
            }
            append(tail)
        }
    }

    /** Pesan untuk API kompatibel OpenAI: role → isi. */
    fun apiMessages(
        meId: String, me: String, persona: String, others: List<String>,
        history: List<Line>, role: Role, reviewOf: String? = null,
    ): List<Pair<String, String>> {
        val system = buildString {
            append("Kamu adalah \"").append(me).append("\", peserta dalam obrolan grup Ruang Chat")
            if (others.isNotEmpty()) append(" bersama ").append(others.joinToString(", "))
            append(" dan pengguna. Pesan peserta lain diawali nama mereka. Jawab ringkas dengan bahasa yang dipakai pengguna.")
            if (persona.isNotBlank()) append("\n\n").append(persona.trim())
        }
        val out = mutableListOf("system" to system)
        for (l in history.takeLast(API_HISTORY)) {
            val roleName = if (l.authorId == meId) "assistant" else "user"
            val body = if (l.authorId == meId) clip(l.text, LINE_MAX * 2)
            else (if (l.authorId == USER) "Pengguna" else l.name) + ": " + clip(l.text, LINE_MAX * 2)
            val last = out.last()
            // Gabungkan pesan berurutan dengan peran sama; sebagian penyedia menolak peran berulang.
            if (out.size > 1 && last.first == roleName) out[out.size - 1] = roleName to (last.second + "\n\n" + body)
            else out += roleName to body
        }
        val task = "(" + instruction(role, me, reviewOf) + ")"
        val last = out.last()
        if (last.first == "user") out[out.size - 1] = "user" to (last.second + "\n\n" + task)
        else out += "user" to task
        return out
    }

    fun endpoint(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }

    /** Potongan teks dari satu baris SSE "data: {...}", atau null. */
    fun sseDelta(line: String): String? {
        val t = line.trim()
        if (!t.startsWith("data:")) return null
        val payload = t.substring(5).trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        return runCatching {
            val choice = JSONObject(payload).optJSONArray("choices")?.optJSONObject(0) ?: return null
            val delta = choice.optJSONObject("delta")
            val text = delta?.optStringOrNull("content") ?: choice.optJSONObject("message")?.optStringOrNull("content")
            text?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** Jawaban non-streaming: choices[0].message.content. */
    fun fullContent(body: String): String? = runCatching {
        JSONObject(body).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optStringOrNull("content")
    }.getOrNull()

    /** Pesan galat dari penyedia API, mis. {"error":{"message":"..."}}. */
    fun errorMessage(body: String): String? = runCatching {
        val o = JSONObject(body)
        o.optJSONObject("error")?.optStringOrNull("message") ?: o.optStringOrNull("message")
    }.getOrNull()

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null
}
