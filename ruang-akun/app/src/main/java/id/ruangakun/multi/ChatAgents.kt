package id.ruangakun.multi

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** Satu giliran jawab dari satu peserta. Semua callback dipanggil di thread utama. */
abstract class ChatAgent(
    protected val onPartial: (String) -> Unit,
    protected val onDone: (String) -> Unit,
    protected val onError: (String) -> Unit,
) {
    protected val main = Handler(Looper.getMainLooper())
    @Volatile protected var cancelled = false
    private var finished = false

    abstract fun start()
    open fun cancel() { cancelled = true }

    protected fun partial(s: String) = main.post { if (!cancelled && !finished) onPartial(s) }
    protected fun done(s: String) = main.post { if (!cancelled && !finished) { finished = true; onDone(s) } }
    protected fun fail(s: String) = main.post { if (!cancelled && !finished) { finished = true; onError(s) } }
}

// ---------------------------------------------------------------- bot API (kompatibel OpenAI)

class ApiAgent(
    private val bot: Bot,
    private val messages: List<ChatPrompt.Msg>,
    /** Kunci file gambar → data URL base64 (dibaca di thread latar). */
    private val imageData: (String) -> String?,
    onPartial: (String) -> Unit, onDone: (String) -> Unit, onError: (String) -> Unit,
) : ChatAgent(onPartial, onDone, onError) {

    @Volatile private var conn: HttpURLConnection? = null

    /** Galat yang layak dicoba lagi: jaringan putus, limit sesaat, server sibuk. */
    private class Transient(message: String) : Exception(message)

    override fun start() { Thread(::run, "ruang-chat-api").start() }

    override fun cancel() {
        super.cancel()
        Thread { runCatching { conn?.disconnect() } }.start()
    }

    private fun run() {
        val body = requestBody()
        var attempt = 1
        while (!cancelled) {
            try {
                once(body)
                return
            } catch (e: Transient) {
                if (attempt > RETRIES) { fail(e.message.orEmpty()); return }
                partial("⟳ " + e.message + " — mencoba lagi ($attempt/$RETRIES)…")
                try { Thread.sleep(1500L shl (attempt - 1)) } catch (_: InterruptedException) { return }
                attempt++
            } catch (e: Exception) {
                if (!cancelled) fail(friendlyError(e))
                return
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
    }

    private fun requestBody(): String = JSONObject()
        .put("model", bot.model.trim())
        .put("stream", true)
        .put("messages", JSONArray().apply {
            for (m in messages) {
                val pics = m.images.mapNotNull(imageData)
                val content: Any = if (pics.isEmpty()) m.text else JSONArray().apply {
                    put(JSONObject().put("type", "text").put("text", m.text))
                    pics.forEach { put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", it))) }
                }
                put(JSONObject().put("role", m.role).put("content", content))
            }
        }).toString()

    /** Satu percobaan. Melempar [Transient] jika boleh diulang dan belum ada teks yang tampil. */
    private fun once(body: String) {
        val c = URL(ChatPrompt.endpoint(bot.baseUrl)).openConnection() as HttpURLConnection
        conn = c
        c.connectTimeout = 20_000
        c.readTimeout = 120_000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Accept", "text/event-stream, application/json")
        if (bot.apiKey.isNotBlank()) c.setRequestProperty("Authorization", "Bearer " + bot.apiKey.trim())
        try {
            c.outputStream.use { it.write(body.toByteArray()) }
        } catch (e: IOException) {
            if (cancelled) return
            if (e is UnknownHostException || e.message.orEmpty().contains("Cleartext", true)) throw e
            throw Transient(friendlyError(e))
        }

        val code = try { c.responseCode } catch (e: IOException) {
            if (cancelled) return
            if (e is UnknownHostException) throw e
            throw Transient(friendlyError(e))
        }
        if (code !in 200..299) {
            val err = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val msg = friendlyHttp(code, ChatPrompt.errorMessage(err) ?: err.take(200))
            if (code == 408 || code == 429 || code >= 500) throw Transient(msg)
            fail(msg)
            return
        }
        val sb = StringBuilder()
        var lastPush = 0L
        var sawData = false
        try {
            c.inputStream.bufferedReader().use { r ->
                while (!cancelled) {
                    val line = r.readLine() ?: break
                    if (line.trimStart().startsWith("data:")) sawData = true
                    val piece = ChatPrompt.sseDelta(line)
                    if (piece != null) {
                        sb.append(piece)
                        val now = System.currentTimeMillis()
                        if (now - lastPush > 250) { lastPush = now; partial(sb.toString()) }
                    } else if (!sawData) {
                        sb.append(line).append('\n') // penyedia yang mengabaikan stream=true
                    }
                }
            }
        } catch (e: IOException) {
            if (cancelled) return
            // Putus di tengah jawaban: tampilkan yang sudah ada daripada mengulang dari nol.
            if (sawData && sb.isNotBlank()) { done(sb.toString().trim() + "\n\n(terputus)"); return }
            throw Transient(friendlyError(e))
        }
        if (cancelled) return
        val text = if (sawData) sb.toString() else ChatPrompt.fullContent(sb.toString()) ?: ""
        if (text.isBlank()) fail("Jawaban kosong. Periksa nama model.") else done(text.trim())
    }

    private fun friendlyHttp(code: Int, msg: String): String = when (code) {
        401, 403 -> "API key ditolak ($code). $msg"
        404 -> "Alamat atau model tidak ditemukan (404). $msg"
        429 -> "Kuota/limit API habis (429). $msg"
        else -> "Galat API $code. $msg"
    }.trim()

    companion object {
        /** Percobaan ulang otomatis untuk galat sementara. */
        const val RETRIES = 3

        fun friendlyError(e: Exception): String = when {
            e.message.orEmpty().contains("Cleartext", true) -> "Alamat API harus diawali https://"
            e is UnknownHostException -> "Alamat API tidak ditemukan. Periksa Base URL dan koneksi."
            e is SocketTimeoutException -> "API tidak menjawab (waktu habis)."
            e is IOException -> "Gagal terhubung ke API: ${e.message}"
            else -> "Galat: ${e.message ?: e.javaClass.simpleName}"
        }

        /** Daftar model dari {base}/models. Dipanggil di thread latar. */
        fun fetchModels(baseUrl: String, apiKey: String): Result<List<String>> = runCatching {
            val c = URL(ChatPrompt.modelsEndpoint(baseUrl)).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                if (apiKey.isNotBlank()) c.setRequestProperty("Authorization", "Bearer " + apiKey.trim())
                val code = c.responseCode
                if (code !in 200..299) {
                    val err = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    throw IOException("HTTP $code. " + (ChatPrompt.errorMessage(err) ?: err.take(160)))
                }
                val list = ChatPrompt.parseModels(c.inputStream.bufferedReader().use { it.readText() })
                if (list.isEmpty()) throw IOException("Penyedia tidak mengirim daftar model.")
                list
            } finally {
                c.disconnect()
            }
        }
    }
}

// ---------------------------------------------------------------- akun web (eksperimental)

/**
 * Selektor halaman chat. Bisa berubah sewaktu-waktu jika situs mengganti tampilannya.
 * Sebagian diadaptasi dari multi-agent-account-manager (Apache-2.0).
 */
class SiteAdapter(
    val composer: List<String>,
    val send: List<String>,
    val stop: List<String>,
    val reply: List<String>,
    val enterSubmit: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("composer", JSONArray(composer)).put("send", JSONArray(send))
        .put("stop", JSONArray(stop)).put("reply", JSONArray(reply))
        .put("enter", enterSubmit)

    companion object {
        private val generic = SiteAdapter(
            composer = listOf("textarea", "[contenteditable=\"true\"]", "[role=\"textbox\"]"),
            send = listOf(
                "button[data-testid*=\"send\" i]", "button[aria-label*=\"Send\" i]", "[aria-label*=\"Kirim\" i]",
                "button[aria-label*=\"Submit\" i]", "button[type=\"submit\"]",
            ),
            stop = listOf(
                "button[aria-label*=\"Stop\" i]", "button[aria-label*=\"Hentikan\" i]", "button[data-testid*=\"stop\" i]",
            ),
            reply = listOf(
                "[data-message-author-role=\"assistant\"]", "[data-role=\"assistant\"]", "[data-testid*=\"assistant\" i]",
            ),
        )

        private val sites = mapOf(
            "chatgpt.com" to SiteAdapter(
                composer = listOf("#prompt-textarea", "div.ProseMirror[contenteditable=\"true\"]"),
                send = listOf("button[data-testid=\"send-button\"]", "#composer-submit-button"),
                stop = listOf("button[data-testid=\"stop-button\"]"),
                reply = listOf("[data-message-author-role=\"assistant\"]"),
            ),
            "claude.ai" to SiteAdapter(
                composer = listOf("div.ProseMirror[contenteditable=\"true\"]"),
                send = listOf("button[aria-label=\"Send message\"]", "button[aria-label=\"Kirim pesan\"]"),
                stop = listOf("button[aria-label=\"Stop response\"]"),
                reply = listOf(".font-claude-response", ".font-claude-message"),
            ),
            "gemini.google.com" to SiteAdapter(
                composer = listOf("rich-textarea .ql-editor", ".ql-editor[contenteditable=\"true\"]"),
                send = listOf("button.send-button", "button[aria-label*=\"Send\" i]", "button[aria-label*=\"Kirim\" i]"),
                stop = listOf("button.stop", "button[aria-label*=\"Stop\" i]", "button[aria-label*=\"Hentikan\" i]"),
                reply = listOf("model-response message-content", "model-response .markdown", "model-response"),
            ),
            "meta.ai" to SiteAdapter(
                composer = listOf("div[contenteditable=\"true\"][role=\"textbox\"]", "textarea"),
                send = listOf("[aria-label=\"Send message\"]", "[aria-label=\"Kirim pesan\"]", "[aria-label*=\"Send\" i]"),
                stop = listOf("[aria-label*=\"Stop\" i]", "[aria-label*=\"Hentikan\" i]"),
                reply = emptyList(),
            ),
            "perplexity.ai" to SiteAdapter(
                composer = listOf("#ask-input", "textarea"),
                send = listOf("button[aria-label=\"Submit\"]", "button[data-testid=\"submit-button\"]"),
                stop = listOf("button[aria-label*=\"Stop\" i]"),
                reply = listOf(".prose"),
            ),
            "copilot.microsoft.com" to SiteAdapter(
                composer = listOf("textarea#userInput", "textarea"),
                send = listOf("button[aria-label=\"Submit message\"]", "button[aria-label*=\"Submit\" i]"),
                stop = listOf("button[aria-label*=\"Stop\" i]", "button[aria-label*=\"Interrupt\" i]"),
                reply = listOf("[data-content=\"ai-message\"]"),
            ),
            "muse.ai" to SiteAdapter(
                composer = listOf("textarea[placeholder*=\"消息\"]", "textarea"),
                send = listOf("button[aria-label*=\"发送\"]", "button[title*=\"发送\"]"),
                stop = listOf("button[aria-label*=\"停止\"]"),
                reply = listOf("[data-message-author-role=\"assistant\"]", "[data-testid*=\"assistant\" i]"),
            ),
        )

        /** Selektor khusus situs lebih dulu, lalu selektor umum sebagai cadangan. */
        fun forKey(siteKey: String): SiteAdapter {
            val s = sites[siteKey] ?: return generic
            return SiteAdapter(
                (s.composer + generic.composer).distinct(), (s.send + generic.send).distinct(),
                (s.stop + generic.stop).distinct(), (s.reply + generic.reply).distinct(), s.enterSubmit,
            )
        }
    }
}

/**
 * Mengetik pesan ke halaman chat akun yang sudah login, mengirimnya, lalu membaca balasan terakhir.
 * Bergantung pada tampilan situs; jika situs berubah, langkah ini bisa gagal.
 */
class WebAgent(
    private val wv: WebView,
    private val adapter: SiteAdapter,
    private val prompt: String,
    private val closingLine: String,
    private val stillAlive: () -> Boolean,
    onPartial: (String) -> Unit, onDone: (String) -> Unit, onError: (String) -> Unit,
) : ChatAgent(onPartial, onDone, onError) {

    private val cfg = adapter.toJson().toString()
    private var startedAt = 0L
    private var baseCount = 0
    private var baseLast = ""
    private var candidate = ""
    private var stableTicks = 0
    private var sendTries = 0

    override fun start() {
        startedAt = System.currentTimeMillis()
        waitReady()
    }

    override fun cancel() {
        super.cancel()
        if (stillAlive()) js("stop", "") {}
    }

    private fun js(action: String, text: String, cb: (String) -> Unit) {
        val code = "(function(cfg,action,text){$SCRIPT})($cfg,${JSONObject.quote(action)},${JSONObject.quote(text)})"
        wv.evaluateJavascript(code) { raw ->
            val v = runCatching { JSONTokener(raw ?: "null").nextValue() }.getOrNull()
            cb(if (v is String) v else "")
        }
    }

    private fun later(ms: Long, block: () -> Unit) = main.postDelayed({
        when {
            cancelled -> {}
            !stillAlive() -> fail("Akun ini ditutup saat menunggu jawaban.")
            else -> block()
        }
    }, ms)

    private fun state(cb: (JSONObject) -> Unit) = js("state", closingLine) { s ->
        cb(runCatching { JSONObject(s) }.getOrElse { JSONObject() })
    }

    /** Tahap 1: tunggu halaman siap dan kolom chat muncul. */
    private fun waitReady() {
        later(if (System.currentTimeMillis() - startedAt < 100) 0 else 1000) {
            state { st ->
                if (st.optBoolean("ready")) {
                    baseCount = st.optInt("count")
                    baseLast = st.optString("last")
                    fill()
                } else if (System.currentTimeMillis() - startedAt > LOAD_TIMEOUT) {
                    fail("Kolom chat tidak ditemukan. Buka akun ini sekali, pastikan sudah login dan halaman chat tampil.")
                } else waitReady()
            }
        }
    }

    /** Tahap 2: isi kolom chat lalu kirim. */
    private fun fill() {
        js("fill", prompt) { r ->
            if (r != "ok") { fail("Tidak bisa mengetik di halaman ini."); return@js }
            later(400) { submit(preferEnter = adapter.enterSubmit) }
        }
    }

    private fun submit(preferEnter: Boolean) {
        sendTries++
        js(if (preferEnter) "enter" else "submit", "") {
            later(1200) {
                state { st ->
                    val left = st.optInt("left")
                    when {
                        left == 0 || st.optBoolean("busy") -> { startedAt = System.currentTimeMillis(); poll() }
                        sendTries < 2 -> submit(!preferEnter)
                        else -> fail("Pesan sudah diketik tapi tidak terkirim. Buka akun ini dan ketuk kirim.")
                    }
                }
            }
        }
    }

    /**
     * Tahap 3: tunggu balasan selesai. Label status situs ("Still sending", "Muse is idle", …) dibuang
     * dulu; teks yang tersisa baru dianggap jawaban. Selesai jika teks tidak berubah dan situs tidak sibuk.
     */
    private fun poll() {
        later(POLL_MS) {
            state { st ->
                val count = st.optInt("count")
                val last = st.optString("last")
                val fromList = if (count > baseCount || (last.isNotEmpty() && last != baseLast)) last else ""
                var parsed = ReplyText.clean(fromList, prompt)
                if (parsed.text.isEmpty()) {
                    // Selektor balasan tidak cocok: pakai teks halaman setelah baris penutup prompt.
                    val after = ReplyText.clean(st.optString("after"), prompt)
                    parsed = ReplyText.Parsed(after.text, parsed.busy || after.busy, parsed.idle || after.idle)
                }
                evaluate(parsed, st.optBoolean("busy") || parsed.busy)
            }
        }
    }

    private fun evaluate(p: ReplyText.Parsed, busy: Boolean) {
        val elapsed = System.currentTimeMillis() - startedAt
        val text = p.text
        if (text.isNotEmpty() && text == candidate) stableTicks++ else stableTicks = 0
        if (text.isNotEmpty() && text != candidate) { candidate = text; partial(text) }
        val finished = candidate.isNotEmpty() && (
            (!busy && p.idle && stableTicks >= 1) ||   // situs menampilkan "idle" setelah ada jawaban
            (!busy && stableTicks >= STABLE_TICKS) ||
            stableTicks >= STABLE_TICKS_BUSY)
        when {
            finished -> done(candidate)
            elapsed > REPLY_TIMEOUT ->
                if (candidate.isNotEmpty()) done(candidate + "\n\n(dipotong: jawaban terlalu lama)")
                else fail("Tidak ada balasan dalam ${REPLY_TIMEOUT / 60_000} menit. Ketuk Lihat untuk memeriksa halamannya.")
            else -> poll()
        }
    }

    companion object {
        private const val POLL_MS = 1000L
        private const val STABLE_TICKS = 3
        private const val STABLE_TICKS_BUSY = 15
        private const val LOAD_TIMEOUT = 40_000L
        private const val REPLY_TIMEOUT = 240_000L

        private val SCRIPT = """
            function vis(e){ return e && e.getClientRects().length > 0; }
            function all(list){ for (var i=0;i<list.length;i++){ var out=[]; try { var n=document.querySelectorAll(list[i]);
              for (var j=0;j<n.length;j++) if (vis(n[j])) out.push(n[j]); } catch(e){} if (out.length) return out; } return []; }
            function last(list){ var a=all(list); return a.length ? a[a.length-1] : null; }
            function ok(b){ return b && !b.disabled && b.getAttribute('aria-disabled')!=='true'; }
            function val(c){ return c ? ((c.value!==undefined && c.tagName!=='DIV') ? c.value : (c.innerText||'')).trim() : ''; }
            var c = last(cfg.composer);
            if (action==='state') {
              var r = all(cfg.reply).map(function(e){ return (e.innerText||'').trim(); }).filter(function(t){ return t.length>0; });
              var body = (document.body && document.body.innerText) || '', k = body.lastIndexOf(text);
              var after = k < 0 ? '' : body.substring(k + text.length).trim().slice(0, 8000);
              return JSON.stringify({ ready: !!c, busy: !!last(cfg.stop), count: r.length, last: r.length ? r[r.length-1] : '', left: val(c).length, after: after });
            }
            if (action==='fill') {
              if (!c) return 'none';
              c.focus();
              if (c.tagName==='TEXTAREA' || c.tagName==='INPUT') {
                var proto = c.tagName==='TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                Object.getOwnPropertyDescriptor(proto,'value').set.call(c, text);
                c.dispatchEvent(new Event('input', {bubbles:true}));
              } else {
                var sel = window.getSelection(), rg = document.createRange();
                rg.selectNodeContents(c); sel.removeAllRanges(); sel.addRange(rg);
                if (!document.execCommand('insertText', false, text)) {
                  c.textContent = text;
                  c.dispatchEvent(new InputEvent('input', {bubbles:true, data:text, inputType:'insertText'}));
                }
              }
              return 'ok';
            }
            if (action==='submit') { var b = last(cfg.send); if (ok(b)) { b.click(); return 'click'; } action = 'enter'; }
            if (action==='enter') {
              if (!c) return 'none';
              var o = {key:'Enter', code:'Enter', keyCode:13, which:13, bubbles:true, cancelable:true};
              c.dispatchEvent(new KeyboardEvent('keydown', o)); c.dispatchEvent(new KeyboardEvent('keypress', o));
              c.dispatchEvent(new KeyboardEvent('keyup', o));
              return 'enter';
            }
            if (action==='stop') { var s = last(cfg.stop); if (s) s.click(); return 'ok'; }
            return '';
        """.trimIndent()
    }
}
