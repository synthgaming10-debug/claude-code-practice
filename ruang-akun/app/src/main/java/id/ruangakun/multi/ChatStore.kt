package id.ruangakun.multi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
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

class ChatMessage(
    val id: Long,
    val authorId: String,
    val name: String,
    val color: Int,
    var text: String,
    val time: Long,
    var state: State,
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

    /** "acc:<id>" untuk akun web, "bot:<id>" untuk bot API. Urutan = urutan giliran. */
    val members = ArrayList<String>()
    val bots = ArrayList<Bot>()
    val messages = ArrayList<ChatMessage>()
    /** Pesan terakhir yang sudah dikirim ke tiap peserta. */
    val seen = HashMap<String, Long>()
    var mode = ChatMode.RELAY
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
        messages.clear()
        seen.clear()
    }

    fun lines(): List<ChatPrompt.Line> = messages.filter { it.state == ChatMessage.State.DONE && it.text.isNotBlank() }
        .map { ChatPrompt.Line(it.id, it.authorId, it.name, it.text) }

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
                    messages += ChatMessage(o.getLong("id"), author, o.getString("name"), o.getInt("color"),
                        text, o.getLong("time"), st)
                }
            }
            JSONObject(prefs.getString("seen", "{}")).let { o -> o.keys().forEach { seen[it] = o.getLong(it) } }
            mode = runCatching { ChatMode.valueOf(prefs.getString("mode", "RELAY")!!) }.getOrDefault(ChatMode.RELAY)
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
                    .put("text", it.text).put("time", it.time).put("state", it.state.name))
            }
        }
        val s = JSONObject().apply { seen.forEach { (k, v) -> put(k, v) } }
        prefs.edit().putString("members", m.toString()).putString("bots", b.toString())
            .putString("messages", msgs.toString()).putString("seen", s.toString())
            .putString("mode", mode.name).putLong("next", nextId).apply()
        while (messages.size > MAX_MESSAGES) messages.removeAt(0)
    }

    companion object {
        const val MAX_MESSAGES = 200
        const val STATUS_ONLY = "Jawaban tidak terbaca (hanya label status situs). Ketuk Ulangi."
        fun accKey(id: String) = "acc:$id"
        fun botKey(id: String) = "bot:$id"
    }
}
