package id.ruangakun.multi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Bot API kompatibel OpenAI yang bisa ikut Ruang Chat. */
class Bot(
    val id: String,
    var name: String,
    var baseUrl: String,
    var apiKey: String,
    var model: String,
    var persona: String,
    var color: Int,
)

/** Lampiran pesan pengguna. Isinya disimpan sebagai file di folder privat aplikasi. */
class Attachment(val kind: Kind, val name: String, val file: String) {
    enum class Kind { IMAGE, TEXT }

    fun toJson(): JSONObject = JSONObject().put("kind", kind.name).put("name", name).put("file", file)

    companion object {
        fun fromJson(o: JSONObject): Attachment? = runCatching {
            Attachment(Kind.valueOf(o.getString("kind")), o.optString("name"), o.getString("file"))
        }.getOrNull()
    }
}

class ChatMessage(
    val id: Long,
    val authorId: String,
    val name: String,
    val color: Int,
    var text: String,
    val time: Long,
    var state: State,
    val attachments: List<Attachment> = emptyList(),
) {
    enum class State { DONE, PENDING, ERROR, CANCELLED }
}

enum class ChatMode(val label: Int, val desc: Int) {
    RELAY(R.string.mode_relay, R.string.mode_relay_desc),
    PARALLEL(R.string.mode_parallel, R.string.mode_parallel_desc),
    REVIEW(R.string.mode_review, R.string.mode_review_desc),
}

/** Satu ruang chat: peserta, bot, riwayat. Disimpan di penyimpanan privat aplikasi. */
class ChatStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("chat", Context.MODE_PRIVATE)
    /** Folder lampiran (gambar JPEG, teks). */
    val filesDir = File(ctx.filesDir, "chat_files").apply { mkdirs() }

    /** "acc:<id>" untuk akun web, "bot:<id>" untuk bot API. Urutan = urutan giliran. */
    val members = ArrayList<String>()
    val bots = ArrayList<Bot>()
    val messages = ArrayList<ChatMessage>()
    /** Pesan terakhir yang sudah dikirim ke tiap peserta. */
    val seen = HashMap<String, Long>()
    var mode = ChatMode.RELAY
    /** Instruksi untuk semua peserta di ruang ini (mis. "jawab dalam bahasa Inggris"). */
    var instruction = ""
    private var nextId = 1L

    init { load() }

    fun newId() = nextId++

    fun bot(id: String) = bots.firstOrNull { it.id == id }

    fun addBot(name: String, baseUrl: String, apiKey: String, model: String, persona: String, color: Int): Bot =
        Bot(UUID.randomUUID().toString().take(8), name, baseUrl, apiKey, model, persona, color).also { bots += it }

    fun removeBot(b: Bot) {
        bots.remove(b)
        members.remove(botKey(b.id))
        seen.remove(botKey(b.id))
    }

    fun clearConversation() {
        messages.forEach { deleteFiles(it) }
        messages.clear()
        seen.clear()
    }

    /** Hapus [m] dan semua pesan sesudahnya (untuk "Ubah & kirim ulang"). Lampiran [keep] tidak dihapus. */
    fun truncateFrom(m: ChatMessage, keep: List<Attachment> = emptyList()) {
        val i = messages.indexOf(m)
        if (i < 0) return
        val gone = messages.subList(i, messages.size)
        val keepFiles = keep.map { it.file }.toSet()
        gone.forEach { msg -> msg.attachments.filter { it.file !in keepFiles }.forEach { File(filesDir, it.file).delete() } }
        gone.clear()
        // Peserta belum "melihat" pesan yang baru dikirim ulang.
        val lastId = messages.lastOrNull()?.id
        for (k in seen.keys.toList()) {
            val v = seen[k] ?: continue
            if (v >= m.id) { if (lastId == null) seen.remove(k) else seen[k] = minOf(v, lastId) }
        }
    }

    private fun deleteFiles(m: ChatMessage) = m.attachments.forEach { File(filesDir, it.file).delete() }

    fun file(a: Attachment) = File(filesDir, a.file)

    /** Teks pesan untuk peserta: isi lampiran teks ikut disertakan. */
    private fun fullText(m: ChatMessage): String {
        val texts = m.attachments.filter { it.kind == Attachment.Kind.TEXT }
        if (texts.isEmpty()) return m.text
        return buildString {
            append(m.text)
            for (a in texts) {
                val body = runCatching { file(a).readText() }.getOrDefault("")
                append("\n\n[Lampiran: ").append(a.name).append("]\n").append(ChatPrompt.clip(body, TEXT_MAX))
            }
        }
    }

    fun lines(): List<ChatPrompt.Line> = messages
        .filter { it.state == ChatMessage.State.DONE && (it.text.isNotBlank() || it.attachments.isNotEmpty()) }
        .map { m ->
            ChatPrompt.Line(m.id, m.authorId, m.name, fullText(m),
                m.attachments.filter { it.kind == Attachment.Kind.IMAGE }.map { it.file })
        }

    private fun load() {
        runCatching {
            JSONArray(prefs.getString("members", "[]")).let { a -> for (i in 0 until a.length()) members += a.getString(i) }
            JSONArray(prefs.getString("bots", "[]")).let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    bots += Bot(o.getString("id"), o.getString("name"), o.getString("base"), o.optString("key"),
                        o.optString("model"), o.optString("persona"), o.getInt("color"))
                }
            }
            JSONArray(prefs.getString("messages", "[]")).let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    // Jawaban yang sedang ditunggu saat aplikasi ditutup dianggap batal.
                    var st = runCatching { ChatMessage.State.valueOf(o.getString("state")) }.getOrDefault(ChatMessage.State.DONE)
                    var text = o.getString("text")
                    val author = o.getString("author")
                    if (st == ChatMessage.State.PENDING) st = ChatMessage.State.CANCELLED
                    // Versi 1.3.0 kadang menyimpan label status situs ("Muse is idle") sebagai jawaban.
                    if (st == ChatMessage.State.DONE && author != ChatPrompt.USER && ReplyText.clean(text).text.isEmpty()) {
                        st = ChatMessage.State.ERROR
                        text = STATUS_ONLY
                    }
                    val att = o.optJSONArray("att")?.let { arr ->
                        (0 until arr.length()).mapNotNull { j -> arr.optJSONObject(j)?.let(Attachment::fromJson) }
                    }.orEmpty()
                    messages += ChatMessage(o.getLong("id"), author, o.getString("name"), o.getInt("color"),
                        text, o.getLong("time"), st, att)
                }
            }
            JSONObject(prefs.getString("seen", "{}")).let { o -> o.keys().forEach { seen[it] = o.getLong(it) } }
            mode = runCatching { ChatMode.valueOf(prefs.getString("mode", "RELAY")!!) }.getOrDefault(ChatMode.RELAY)
            instruction = prefs.getString("instruction", "").orEmpty()
        }
        nextId = maxOf(prefs.getLong("next", 1L), (messages.maxOfOrNull { it.id } ?: 0L) + 1)
    }

    fun save() {
        val m = JSONArray().apply { members.forEach { put(it) } }
        val b = JSONArray().apply {
            bots.forEach {
                put(JSONObject().put("id", it.id).put("name", it.name).put("base", it.baseUrl).put("key", it.apiKey)
                    .put("model", it.model).put("persona", it.persona).put("color", it.color))
            }
        }
        val msgs = JSONArray().apply {
            messages.takeLast(MAX_MESSAGES).forEach {
                put(JSONObject().put("id", it.id).put("author", it.authorId).put("name", it.name).put("color", it.color)
                    .put("text", it.text).put("time", it.time).put("state", it.state.name).apply {
                        if (it.attachments.isNotEmpty()) put("att", JSONArray().apply { it.attachments.forEach { a -> put(a.toJson()) } })
                    })
            }
        }
        val s = JSONObject().apply { seen.forEach { (k, v) -> put(k, v) } }
        prefs.edit().putString("members", m.toString()).putString("bots", b.toString())
            .putString("messages", msgs.toString()).putString("seen", s.toString())
            .putString("mode", mode.name).putString("instruction", instruction).putLong("next", nextId).apply()
        while (messages.size > MAX_MESSAGES) deleteFiles(messages.removeAt(0))
    }

    companion object {
        const val MAX_MESSAGES = 200
        const val TEXT_MAX = 20_000
        const val STATUS_ONLY = "Jawaban tidak terbaca (hanya label status situs). Ketuk Ulangi."
        fun accKey(id: String) = "acc:$id"
        fun botKey(id: String) = "bot:$id"
    }
}
