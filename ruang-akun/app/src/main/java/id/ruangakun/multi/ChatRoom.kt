package id.ruangakun.multi

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import id.ruangakun.multi.ChatPrompt.Role

/**
 * Ruang Chat: akun AI (web) dan bot API dalam satu obrolan.
 * Tiap peserta menerima ringkasan pesan yang belum dilihatnya, lalu balasannya ditampilkan di sini.
 */
class ChatRoom(private val act: MainActivity) {

    /** Peserta yang sudah diterjemahkan dari kunci "acc:"/"bot:". */
    class Member(val key: String, val name: String, val color: Int, val account: Account?, val bot: Bot?) {
        val isWeb get() = account != null
    }

    val chat = ChatStore(act)
    val view: LinearLayout
    private val subtitle: TextView
    private val chipRow: LinearLayout
    private val list: LinearLayout
    private val scroll: ScrollView
    private val continueBtn: TextView
    private val input: EditText
    private val sendBtn: ImageView
    /** Lampiran yang akan ikut pesan berikutnya. */
    private val pending = ArrayList<Attachment>()
    private val attachRow: LinearLayout
    private val attachScroll: HorizontalScrollView

    private val bubbles = HashMap<Long, TextView>()
    private val active = mutableListOf<ChatAgent>()
    private var round = 0
    var running = false
        private set

    init {
        view = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(act.color(R.color.bg))
            visibility = View.GONE
            isClickable = true // tahan sentuhan agar tidak tembus ke halaman akun di belakang
        }
        // Bilah atas
        val bar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(4), act.dp(6), act.dp(4), act.dp(6))
            setBackgroundColor(act.color(R.color.surface))
        }
        bar.addView(act.icon(R.drawable.ic_back, act.color(R.color.text), 44, R.string.back_desc, 10) { act.leaveChat() })
        bar.addView(ImageView(act).apply {
            setImageResource(R.drawable.ic_chat)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setPadding(act.dp(7), act.dp(7), act.dp(7), act.dp(7))
            background = act.gradient(11)
        }, LinearLayout.LayoutParams(act.dp(34), act.dp(34)))
        val names = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(act.dp(10), 0, 0, 0) }
        names.addView(act.text(act.getString(R.string.chat_title), 15f, R.color.text, bold = true))
        subtitle = act.text("", 12f, R.color.text_muted).apply {
            setSingleLine(); ellipsize = TextUtils.TruncateAt.END; setPadding(0, act.dp(3), 0, 0)
        }
        names.addView(subtitle)
        bar.addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(act.icon(R.drawable.ic_group, act.color(R.color.text), 44, R.string.chat_members, 10) { showMembers() })
        bar.addView(act.icon(R.drawable.ic_more, act.color(R.color.text), 44, R.string.more_desc, 10) { showMenu() })
        view.addView(bar)
        view.addView(View(act).apply { setBackgroundColor(act.color(R.color.stroke)) },
            LinearLayout.LayoutParams(MATCH_PARENT, act.dp(1)))

        // Chip peserta: ketuk untuk @sebut, tahan untuk buka/ubah
        chipRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(act.dp(12), act.dp(10), act.dp(12), act.dp(10))
        }
        view.addView(HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(act.color(R.color.surface))
            addView(chipRow)
        })

        list = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(12))
        }
        scroll = ScrollView(act).apply { isFillViewport = true; addView(list) }
        view.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        continueBtn = act.text(act.getString(R.string.chat_continue), 14f, R.color.accent, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(act.dp(16), act.dp(10), act.dp(16), act.dp(10))
            background = act.ripple(act.rounded(act.color(R.color.accent_soft), 20), 20)
            setOnClickListener { continueDiscussion() }
        }
        view.addView(LinearLayout(act).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, act.dp(8))
            addView(continueBtn)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // Lampiran yang menunggu dikirim
        attachRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(act.dp(10), act.dp(8), act.dp(10), 0)
        }
        attachScroll = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(act.color(R.color.surface))
            visibility = View.GONE
            addView(attachRow)
        }

        // Kolom tulis
        val composer = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(act.dp(10), act.dp(8), act.dp(10), act.dp(10))
            setBackgroundColor(act.color(R.color.surface))
        }
        input = EditText(act).apply {
            hint = act.getString(R.string.chat_hint)
            textSize = 16f
            setTextColor(act.color(R.color.text))
            setHintTextColor(act.color(R.color.text_muted))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 5
            setPadding(act.dp(16), act.dp(11), act.dp(16), act.dp(11))
            background = act.rounded(act.color(R.color.bg), 22, act.color(R.color.stroke))
        }
        composer.addView(act.icon(R.drawable.ic_attach, act.color(R.color.text_muted), 46, R.string.chat_attach, 11) { pickAttachment() })
        composer.addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        sendBtn = ImageView(act).apply {
            setPadding(act.dp(12), act.dp(12), act.dp(12), act.dp(12))
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            background = act.ripple(GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(act.color(R.color.accent), act.color(R.color.accent_2))
            ).apply { shape = GradientDrawable.OVAL }, 24)
            setOnClickListener { if (running) stop() else send() }
        }
        composer.addView(sendBtn, LinearLayout.LayoutParams(act.dp(46), act.dp(46)).apply { marginStart = act.dp(8) })
        view.addView(View(act).apply { setBackgroundColor(act.color(R.color.stroke)) },
            LinearLayout.LayoutParams(MATCH_PARENT, act.dp(1)))
        view.addView(attachScroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        view.addView(composer)
    }

    // ---------------------------------------------------------------- data

    fun members(): List<Member> = chat.members.mapNotNull { key ->
        val id = key.substringAfter(':')
        when {
            key.startsWith("acc:") -> act.store.find(id)?.takeIf { !act.isLocked(it) }
                ?.let { Member(key, it.name, it.color, it, null) }
            key.startsWith("bot:") -> chat.bot(id)?.let { Member(key, it.name, it.color, null, it) }
            else -> null
        }
    }

    // ---------------------------------------------------------------- tampilan

    fun render() {
        val ms = members()
        subtitle.text = if (ms.isEmpty()) act.getString(R.string.chat_no_members)
        else act.getString(R.string.chat_subtitle, ms.size, act.getString(chat.mode.label))
        renderChips(ms)
        renderMessages(ms)
        updateControls()
    }

    private fun renderChips(ms: List<Member>) {
        chipRow.removeAllViews()
        for (m in ms) {
            chipRow.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(act.dp(6), act.dp(5), act.dp(12), act.dp(5))
                background = act.ripple(act.rounded(act.color(R.color.bg), 18, act.color(R.color.stroke)), 18)
                addView(act.avatar(m.name, m.color, 24, soft = false))
                addView(act.text(m.name, 13f, R.color.text, bold = true).apply {
                    setPadding(act.dp(7), 0, 0, 0); setSingleLine(); maxWidth = act.dp(150)
                    ellipsize = TextUtils.TruncateAt.END
                })
                addView(act.text(act.getString(if (m.isWeb) R.string.chat_tag_web else R.string.chat_tag_api),
                    10f, R.color.text_muted).apply { setPadding(act.dp(6), 0, 0, 0) })
                setOnClickListener { mention(m) }
                setOnLongClickListener { memberActions(m); true }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = act.dp(8) })
        }
        chipRow.addView(act.text(act.getString(R.string.chat_add_member), 13f, R.color.accent, bold = true).apply {
            setPadding(act.dp(12), act.dp(9), act.dp(12), act.dp(9))
            background = act.ripple(act.rounded(act.color(R.color.accent_soft), 18), 18)
            setOnClickListener { showMembers() }
        })
    }

    private fun renderMessages(ms: List<Member>) {
        list.removeAllViews()
        bubbles.clear()
        if (chat.messages.isEmpty()) {
            list.addView(emptyState(ms.isEmpty()))
            return
        }
        for (m in chat.messages) list.addView(bubble(m))
        scrollToEnd()
    }

    private fun emptyState(noMembers: Boolean) = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(act.dp(22), act.dp(26), act.dp(22), act.dp(22))
        background = act.rounded(act.color(R.color.surface), 20, act.color(R.color.stroke))
        addView(act.text("💬", 36f, R.color.text))
        addView(act.text(act.getString(R.string.chat_empty_title), 18f, R.color.text, bold = true).apply {
            setPadding(0, act.dp(12), 0, act.dp(8)); gravity = Gravity.CENTER
        })
        addView(act.text(act.getString(R.string.chat_empty_text), 14f, R.color.text_muted).apply {
            gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f)
        })
        if (noMembers) {
            addView(act.primaryButton(act.getString(R.string.chat_pick_members)).apply { setOnClickListener { showMembers() } },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = act.dp(18) })
        }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(16) }
    }

    private fun bubble(m: ChatMessage): View {
        val mine = m.authorId == ChatPrompt.USER
        val maxW = (act.resources.displayMetrics.widthPixels * 0.78f).toInt()
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (mine) Gravity.END else Gravity.START
            setPadding(0, act.dp(6), 0, act.dp(6))
        }
        val body = act.text(displayText(m), 15f, textColor(m)).apply {
            setLineSpacing(0f, 1.25f)
            includeFontPadding = true
            setTextIsSelectable(true)
            maxWidth = maxW
            if (m.state == ChatMessage.State.PENDING && m.text.isEmpty()) setTypeface(null, Typeface.ITALIC)
        }
        bubbles[m.id] = body
        if (mine) {
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
            val images = m.attachments.filter { it.kind == Attachment.Kind.IMAGE }
            if (images.isNotEmpty()) col.addView(thumbs(images), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                bottomMargin = act.dp(4)
            })
            body.setTextColor(act.color(R.color.on_accent))
            body.setPadding(act.dp(14), act.dp(10), act.dp(14), act.dp(10))
            body.background = act.gradient(18)
            if (body.text.isNotEmpty()) col.addView(body, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            val actions = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END; setPadding(0, act.dp(2), act.dp(2), 0) }
            if (m.text.isNotEmpty()) actions.addView(action(R.string.copy) { act.copy(m.text) })
            if (!running) actions.addView(action(R.string.chat_edit) { editMessage(m) })
            if (actions.childCount > 0) col.addView(actions)
            row.addView(col)
            return row
        }
        row.addView(act.avatar(m.name, m.color, 30, soft = false).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = act.dp(2)
        })
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(act.dp(8), 0, 0, 0) }
        col.addView(act.text(m.name, 12f, R.color.text_muted, bold = true).apply {
            setTextColor(m.color); setPadding(act.dp(4), 0, 0, act.dp(4))
        })
        body.setPadding(act.dp(14), act.dp(10), act.dp(14), act.dp(10))
        body.background = act.rounded(act.color(
            if (m.state == ChatMessage.State.ERROR) R.color.warning_soft else R.color.surface), 18, act.color(R.color.stroke))
        col.addView(body)
        val member = members().firstOrNull { it.key == m.authorId }
        val actions = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setPadding(act.dp(2), act.dp(2), 0, 0) }
        if (m.state == ChatMessage.State.DONE) actions.addView(action(R.string.copy) { act.copy(m.text) })
        if (member?.account != null) actions.addView(action(R.string.chat_view) { act.openAccountFromChat(member.account) })
        if (member != null && m.state != ChatMessage.State.DONE && m.state != ChatMessage.State.PENDING && !running) {
            actions.addView(action(R.string.chat_retry) { retry(member) })
        }
        if (actions.childCount > 0) col.addView(actions)
        row.addView(col, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        return row
    }

    private fun action(label: Int, onClick: () -> Unit) = act.text(act.getString(label), 12f, R.color.accent, bold = true).apply {
        setPadding(act.dp(8), act.dp(8), act.dp(8), act.dp(6))
        setOnClickListener { onClick() }
    }

    private fun displayText(m: ChatMessage) = when (m.state) {
        ChatMessage.State.PENDING -> m.text.ifEmpty { act.getString(R.string.chat_typing) }
        ChatMessage.State.CANCELLED -> m.text.ifEmpty { act.getString(R.string.chat_cancelled) }
        else -> {
            val files = m.attachments.filter { it.kind == Attachment.Kind.TEXT }.map { it.name } +
                m.attachments.filter { it.kind == Attachment.Kind.IMAGE }.map { it.name }.filter { it.contains("(hal ") }
            if (files.isEmpty()) m.text
            else (if (m.text.isEmpty()) "" else m.text + "\n\n") + "📎 " + files.joinToString("\n📎 ")
        }
    }

    /** Baris gambar kecil untuk lampiran foto. */
    private fun thumbs(images: List<Attachment>) = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
        val size = act.dp(if (images.size == 1) 160 else 72)
        for (a in images.take(4)) {
            val bmp = ChatFiles.thumbnail(chat.file(a), size) ?: continue
            addView(ImageView(act).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = act.rounded(act.color(R.color.stroke), 12)
                contentDescription = a.name
            }, LinearLayout.LayoutParams(size, size).apply { marginStart = act.dp(4) })
        }
        if (images.size > 4) addView(act.text("+${images.size - 4}", 14f, R.color.text_muted, bold = true).apply {
            setPadding(act.dp(8), 0, 0, 0)
        })
    }

    private fun textColor(m: ChatMessage) = when (m.state) {
        ChatMessage.State.ERROR -> R.color.warning
        ChatMessage.State.CANCELLED -> R.color.text_muted
        ChatMessage.State.PENDING -> if (m.text.isEmpty()) R.color.text_muted else R.color.text
        else -> R.color.text
    }

    private fun refreshBubble(m: ChatMessage) {
        val tv = bubbles[m.id] ?: return
        tv.text = displayText(m)
        tv.setTextColor(act.color(textColor(m)))
        tv.setTypeface(null, Typeface.NORMAL)
        scrollToEnd()
    }

    private fun scrollToEnd() = scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }

    private fun updateControls() {
        sendBtn.setImageResource(if (running) R.drawable.ic_stop else R.drawable.ic_send)
        sendBtn.contentDescription = act.getString(if (running) R.string.chat_stop else R.string.chat_send)
        val replies = chat.messages.count { it.authorId != ChatPrompt.USER && it.state == ChatMessage.State.DONE }
        continueBtn.visibility = if (!running && replies > 0 && members().size >= 2) View.VISIBLE else View.GONE
    }

    private fun mention(m: Member) {
        val tag = "@" + m.name + " "
        val t = input.text
        if (!t.toString().contains(tag.trim())) t.insert(0, tag)
        input.requestFocus()
        input.setSelection(input.text.length)
    }

    private fun memberActions(m: Member) {
        val items = mutableListOf<Pair<String, () -> Unit>>()
        if (m.account != null) items += act.getString(R.string.chat_open_account) to { act.openAccountFromChat(m.account) }
        if (m.bot != null) items += act.getString(R.string.chat_edit_bot) to { showBotDialog(m.bot) }
        items += act.getString(R.string.chat_remove_member) to {
            chat.members.remove(m.key); chat.save(); render()
        }
        AlertDialog.Builder(act).setTitle(m.name)
            .setItems(items.map { it.first }.toTypedArray()) { _, w -> items[w].second() }
            .show()
    }

    // ---------------------------------------------------------------- menu & dialog

    private fun showMenu() {
        val items = listOf<Pair<String, () -> Unit>>(
            act.getString(R.string.chat_mode_menu, act.getString(chat.mode.label)) to { showModes() },
            act.getString(R.string.chat_members) to { showMembers() },
            act.getString(R.string.chat_add_bot) to { showBotDialog(null) },
            act.getString(if (chat.instruction.isBlank()) R.string.chat_instruction else R.string.chat_instruction_set) to { showInstruction() },
            act.getString(R.string.chat_reset_context) to {
                chat.seen.clear(); chat.save()
                Toast.makeText(act, R.string.chat_reset_done, Toast.LENGTH_SHORT).show()
            },
            act.getString(R.string.chat_clear) to { confirmClear() },
            act.getString(R.string.chat_help) to { showHelp() },
        )
        AlertDialog.Builder(act)
            .setItems(items.map { it.first }.toTypedArray()) { _, w -> items[w].second() }
            .show()
    }

    /** Instruksi ruang: berlaku untuk semua peserta (bot API & akun web). */
    private fun showInstruction() {
        val f = EditText(act).apply {
            setText(chat.instruction)
            hint = act.getString(R.string.chat_instruction_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            maxLines = 8
            textSize = 15f
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(22), act.dp(4), act.dp(22), act.dp(4))
            addView(act.text(act.getString(R.string.chat_instruction_note), 13f, R.color.text_muted).apply {
                setLineSpacing(0f, 1.2f); setPadding(act.dp(4), act.dp(4), 0, act.dp(8))
            })
            addView(f)
        }
        AlertDialog.Builder(act)
            .setTitle(R.string.chat_instruction)
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(R.string.save) { _, _ -> chat.instruction = f.text.toString().trim(); chat.save() }
            .setNeutralButton(R.string.delete) { _, _ -> chat.instruction = ""; chat.save() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showModes() {
        val modes = ChatMode.values()
        val labels = modes.map { act.getString(it.label) + " — " + act.getString(it.desc) }.toTypedArray()
        AlertDialog.Builder(act)
            .setTitle(R.string.chat_mode_title)
            .setSingleChoiceItems(labels, modes.indexOf(chat.mode)) { d, w ->
                chat.mode = modes[w]; chat.save(); render(); d.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(act)
            .setTitle(R.string.chat_clear)
            .setMessage(R.string.chat_clear_msg)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                stop(); chat.clearConversation(); chat.save(); render()
            }
            .show()
    }

    private fun showHelp() {
        AlertDialog.Builder(act)
            .setTitle(R.string.chat_help)
            .setMessage(R.string.chat_help_text)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    /** Pilih peserta: akun yang tidak terkunci (AI di atas) dan bot API. */
    fun showMembers() {
        if (running) { Toast.makeText(act, R.string.chat_busy, Toast.LENGTH_SHORT).show(); return }
        val accounts = act.store.accounts.filter { !act.isLocked(it) }
            .sortedBy { if (Sites.category(it.homeUrl) == Sites.Category.AI) 0 else 1 }
        val keys = accounts.map { ChatStore.accKey(it.id) } + chat.bots.map { ChatStore.botKey(it.id) }
        val labels = accounts.map { it.name + "  ·  " + Sites.title(it.homeUrl) } +
            chat.bots.map { it.name + "  ·  API " + it.model }
        val checked = BooleanArray(keys.size) { keys[it] in chat.members }
        val builder = AlertDialog.Builder(act).setTitle(R.string.chat_members)
        if (keys.isEmpty()) builder.setMessage(R.string.chat_members_empty)
        else builder.setMultiChoiceItems(labels.toTypedArray(), checked) { _, w, on -> checked[w] = on }
        builder
            .setPositiveButton(R.string.save) { _, _ ->
                val chosen = keys.filterIndexed { i, _ -> checked[i] }.toSet()
                // Pertahankan urutan lama, peserta baru di belakang.
                val order = chat.members.filter { it in chosen } + keys.filter { it in chosen && it !in chat.members }
                val web = order.filter { it.startsWith("acc:") }
                val trimmed = if (web.size > MAX_WEB) {
                    Toast.makeText(act, act.getString(R.string.chat_web_limit, MAX_WEB), Toast.LENGTH_LONG).show()
                    order.filter { !it.startsWith("acc:") || it in web.take(MAX_WEB) }
                } else order
                chat.members.clear(); chat.members.addAll(trimmed); chat.save(); render()
            }
            .setNeutralButton(R.string.chat_add_bot) { _, _ -> showBotDialog(null) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private class Provider(val label: String, val url: String, val modelHint: String)

    private val providers = listOf(
        Provider("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        Provider("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
        Provider("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
        Provider("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.0-flash"),
        Provider("DeepSeek", "https://api.deepseek.com", "deepseek-chat"),
        Provider("Lainnya (isi sendiri)", "", "nama model"),
    )

    /** Tambah atau ubah bot API kompatibel OpenAI. */
    fun showBotDialog(existing: Bot?) {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(22), act.dp(4), act.dp(22), act.dp(4))
        }
        fun label(res: Int) = act.text(act.getString(res), 12f, R.color.text_muted).apply {
            setPadding(act.dp(4), act.dp(14), 0, act.dp(2))
        }
        fun field(v: String, hint: String, type: Int) = EditText(act).apply {
            setText(v); this.hint = hint; inputType = type; textSize = 16f; setSingleLine()
        }
        val nameF = field(existing?.name ?: "", act.getString(R.string.bot_name_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        val urlF = field(existing?.baseUrl ?: providers[0].url, "https://…/v1",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val keyF = field(existing?.apiKey ?: "", "sk-…",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val modelF = field(existing?.model ?: "", providers[0].modelHint,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val personaF = EditText(act).apply {
            setText(existing?.persona ?: ""); hint = act.getString(R.string.bot_persona_hint); textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 4
        }
        val spinner = Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, providers.map { it.label })
            val match = providers.indexOfFirst { it.url.isNotEmpty() && it.url == existing?.baseUrl }
            setSelection(if (existing == null) 0 else if (match >= 0) match else providers.size - 1, false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    val pr = providers[pos]
                    if (pr.url.isNotEmpty()) urlF.setText(pr.url)
                    modelF.hint = pr.modelHint
                    if (nameF.text.isBlank() || providers.any { "${it.label} bot" == nameF.text.toString() }) {
                        nameF.setText(if (pr.url.isEmpty()) "" else "${pr.label} bot")
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        box.addView(label(R.string.bot_provider)); box.addView(spinner)
        box.addView(label(R.string.bot_name)); box.addView(nameF)
        box.addView(label(R.string.bot_url)); box.addView(urlF)
        box.addView(label(R.string.bot_key)); box.addView(keyF)
        box.addView(label(R.string.bot_model)); box.addView(modelF)
        box.addView(act.text(act.getString(R.string.bot_fetch_models), 13f, R.color.accent, bold = true).apply {
            setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
            background = act.ripple(act.rounded(act.color(R.color.accent_soft), 16), 16)
            setOnClickListener {
                val url = urlF.text.toString().trim()
                if (!url.startsWith("https://", true)) { urlF.error = act.getString(R.string.bot_err_url); return@setOnClickListener }
                isEnabled = false
                text = act.getString(R.string.bot_fetching)
                val key = keyF.text.toString()
                Thread {
                    val r = ApiAgent.fetchModels(url, key)
                    act.runOnUiThread {
                        isEnabled = true
                        text = act.getString(R.string.bot_fetch_models)
                        r.onSuccess { list -> pickModel(list) { modelF.setText(it); modelF.setSelection(it.length) } }
                        r.onFailure { Toast.makeText(act, act.getString(R.string.bot_fetch_failed, it.message), Toast.LENGTH_LONG).show() }
                    }
                }.start()
            }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = act.dp(6) })
        box.addView(label(R.string.bot_persona)); box.addView(personaF)
        box.addView(act.text(act.getString(R.string.bot_note), 12f, R.color.text_muted).apply {
            setLineSpacing(0f, 1.2f); setPadding(act.dp(4), act.dp(10), 0, act.dp(8))
        })
        if (existing == null && nameF.text.isBlank()) nameF.setText("${providers[0].label} bot")

        val dialog = AlertDialog.Builder(act)
            .setTitle(if (existing == null) R.string.chat_add_bot else R.string.chat_edit_bot)
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .apply { if (existing != null) setNeutralButton(R.string.delete, null) }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameF.text.toString().trim()
                val url = urlF.text.toString().trim()
                val model = modelF.text.toString().trim()
                when {
                    name.isEmpty() -> { nameF.error = act.getString(R.string.bot_err_name); return@setOnClickListener }
                    !url.startsWith("https://", true) -> { urlF.error = act.getString(R.string.bot_err_url); return@setOnClickListener }
                    model.isEmpty() -> { modelF.error = act.getString(R.string.bot_err_model); return@setOnClickListener }
                }
                if (existing != null) {
                    existing.name = name; existing.baseUrl = url; existing.apiKey = keyF.text.toString().trim()
                    existing.model = model; existing.persona = personaF.text.toString().trim()
                } else {
                    val color = AccountStore.PALETTE[(chat.bots.size + 3) % AccountStore.PALETTE.size]
                    val b = chat.addBot(name, url, keyF.text.toString().trim(), model, personaF.text.toString().trim(), color)
                    chat.members += ChatStore.botKey(b.id)
                }
                chat.save(); render(); dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                if (existing != null) { chat.removeBot(existing); chat.save(); render() }
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    /** Daftar model dengan kolom cari (OpenRouter punya ratusan model). */
    private fun pickModel(models: List<String>, onPick: (String) -> Unit) {
        val adapter = ArrayAdapter(act, android.R.layout.simple_list_item_1, ArrayList(models))
        val filter = EditText(act).apply {
            hint = act.getString(R.string.bot_search_model, models.size)
            setSingleLine()
            textSize = 15f
        }
        val list = ListView(act).apply { this.adapter = adapter }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(18), act.dp(4), act.dp(18), 0)
            addView(filter)
            addView(list, LinearLayout.LayoutParams(MATCH_PARENT, act.dp(360)))
        }
        val dialog = AlertDialog.Builder(act)
            .setTitle(R.string.bot_model)
            .setView(box)
            .setNegativeButton(R.string.cancel, null)
            .create()
        filter.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(e: Editable?) { adapter.filter.filter(e) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        list.setOnItemClickListener { _, _, pos, _ -> adapter.getItem(pos)?.let(onPick); dialog.dismiss() }
        dialog.show()
    }

    // ---------------------------------------------------------------- lampiran

    private fun pickAttachment() {
        if (pending.size >= MAX_ATTACH) {
            Toast.makeText(act, act.getString(R.string.chat_attach_limit, MAX_ATTACH), Toast.LENGTH_SHORT).show(); return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf", "text/*", "application/json"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        runCatching { act.startActivityForResult(intent, REQ_ATTACH) }
            .onFailure { Toast.makeText(act, R.string.backup_no_picker, Toast.LENGTH_SHORT).show() }
    }

    /** true jika hasil ini milik Ruang Chat. */
    fun onActivityResult(req: Int, result: Int, data: Intent?): Boolean {
        if (req != REQ_ATTACH) return false
        if (result != Activity.RESULT_OK || data == null) return true
        val uris = data.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(data.data)
        Toast.makeText(act, R.string.chat_attach_reading, Toast.LENGTH_SHORT).show()
        Thread {
            val added = ArrayList<Attachment>()
            val errors = ArrayList<String>()
            for (u in uris.take(MAX_ATTACH)) {
                runCatching { ChatFiles.import(act, u, chat.filesDir) }
                    .onSuccess { added += it }
                    .onFailure { errors += ChatFiles.displayName(act, u) + ": " + it.message }
            }
            act.runOnUiThread {
                pending += added
                while (pending.size > MAX_ATTACH) chat.file(pending.removeAt(pending.size - 1)).delete()
                renderPending()
                if (errors.isNotEmpty()) Toast.makeText(act, errors.joinToString("\n"), Toast.LENGTH_LONG).show()
            }
        }.start()
        return true
    }

    private fun renderPending() {
        attachRow.removeAllViews()
        attachScroll.visibility = if (pending.isEmpty()) View.GONE else View.VISIBLE
        for (a in pending.toList()) {
            attachRow.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(act.dp(10), act.dp(4), act.dp(2), act.dp(4))
                background = act.rounded(act.color(R.color.bg), 16, act.color(R.color.stroke))
                addView(act.text((if (a.kind == Attachment.Kind.IMAGE) "🖼 " else "📄 ") + a.name, 12f, R.color.text).apply {
                    setSingleLine(); maxWidth = act.dp(170); ellipsize = TextUtils.TruncateAt.MIDDLE
                })
                addView(act.icon(R.drawable.ic_close, act.color(R.color.text_muted), 30, R.string.delete, 7) {
                    pending.remove(a); chat.file(a).delete(); renderPending()
                })
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = act.dp(6) })
        }
    }

    // ---------------------------------------------------------------- menjalankan giliran

    private fun send() {
        val text = input.text.toString().trim()
        if (text.isEmpty() && pending.isEmpty()) return
        val ms = members()
        if (ms.isEmpty()) { showMembers(); return }
        input.setText("")
        val att = pending.toList()
        pending.clear()
        renderPending()
        dispatch(text, att, ms)
    }

    /** Ubah pesan sendiri: pesan itu dan semua jawaban sesudahnya dihapus, lalu dikirim ulang. */
    private fun editMessage(m: ChatMessage) {
        if (running) return
        val f = EditText(act).apply {
            setText(m.text)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 8
            textSize = 16f
            setSelection(text.length)
        }
        AlertDialog.Builder(act)
            .setTitle(R.string.chat_edit_title)
            .setMessage(R.string.chat_edit_note)
            .setView(LinearLayout(act).apply { setPadding(act.dp(22), 0, act.dp(22), 0); addView(f, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) })
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.chat_resend) { _, _ ->
                val text = f.text.toString().trim()
                val ms = members()
                if (text.isEmpty() && m.attachments.isEmpty()) return@setPositiveButton
                if (ms.isEmpty()) { showMembers(); return@setPositiveButton }
                chat.truncateFrom(m, keep = m.attachments)
                renderMessages(ms)
                dispatch(text, m.attachments, ms)
            }
            .show()
    }

    private fun dispatch(text: String, att: List<Attachment>, ms: List<Member>) {
        chat.messages += ChatMessage(chat.newId(), ChatPrompt.USER, act.getString(R.string.chat_you),
            act.color(R.color.accent), text, System.currentTimeMillis(), ChatMessage.State.DONE, att)
        chat.save()
        if (att.any { it.kind == Attachment.Kind.IMAGE } && ms.any { it.isWeb }) {
            Toast.makeText(act, R.string.chat_images_api_only, Toast.LENGTH_LONG).show()
        }
        val picked = ChatPrompt.mentioned(text, ms.map { it.key to it.name })
        val targets = if (picked.isEmpty()) ms else ms.filter { it.key in picked }
        when (chat.mode) {
            ChatMode.PARALLEL -> runParallel(targets)
            ChatMode.RELAY -> runSequence(targets) { i, _ -> (if (i == 0) Role.ANSWER else Role.RELAY) to null }
            ChatMode.REVIEW -> {
                val first = targets.first().name
                runSequence(targets) { i, _ -> if (i == 0) Role.ANSWER to null else Role.REVIEW to first }
            }
        }
    }

    private fun continueDiscussion() {
        if (running) return
        runSequence(members()) { _, _ -> Role.DISCUSS to null }
    }

    private fun retry(m: Member) {
        if (running) return
        runSequence(listOf(m)) { _, _ -> Role.ANSWER to null }
    }

    private fun begin(targets: List<Member>): Int {
        running = true
        round++
        act.pinnedIds = targets.mapNotNull { it.account?.id }.toSet()
        render()
        return round
    }

    private fun finish(token: Int) {
        if (token != round) return
        running = false
        active.clear()
        act.pinnedIds = emptySet()
        chat.save()
        render()
    }

    private fun runParallel(targets: List<Member>) {
        val token = begin(targets)
        var left = targets.size
        for (m in targets) turn(m, Role.ANSWER, null) { if (--left == 0) finish(token) }
    }

    private fun runSequence(targets: List<Member>, roleOf: (Int, Member) -> Pair<Role, String?>) {
        if (targets.isEmpty()) return
        val token = begin(targets)
        fun next(i: Int) {
            if (token != round) return
            if (i >= targets.size) { finish(token); return }
            val (role, reviewOf) = roleOf(i, targets[i])
            turn(targets[i], role, reviewOf) { next(i + 1) }
        }
        next(0)
    }

    private fun turn(m: Member, role: Role, reviewOf: String?, onFinish: () -> Unit) {
        val lines = chat.lines()
        val upTo = lines.lastOrNull()?.id
        val others = members().filter { it.key != m.key }.map { it.name }
        val msg = ChatMessage(chat.newId(), m.key, m.name, m.color, "", System.currentTimeMillis(), ChatMessage.State.PENDING)
        chat.messages += msg
        if (bubbles.isEmpty()) renderMessages(members()) else { list.addView(bubble(msg)); scrollToEnd() }
        updateControls()

        val onPartial: (String) -> Unit = { s -> msg.text = s; refreshBubble(msg) }
        val onDone: (String) -> Unit = { s ->
            msg.text = s; msg.state = ChatMessage.State.DONE
            if (upTo != null) chat.seen[m.key] = upTo
            chat.save(); refreshBubble(msg); onFinish()
        }
        val onError: (String) -> Unit = { s ->
            msg.text = s; msg.state = ChatMessage.State.ERROR
            chat.save(); refreshBubble(msg); onFinish()
        }

        val agent: ChatAgent? = when {
            m.bot != null -> ApiAgent(m.bot,
                ChatPrompt.apiMessages(m.key, m.name, m.bot.persona, others, lines, role, reviewOf, chat.instruction),
                { f -> ChatFiles.dataUrl(java.io.File(chat.filesDir, f)) },
                onPartial, onDone, onError)
            m.account != null -> {
                val acc = m.account
                val wv = act.chatWebView(acc)
                if (wv == null) null else WebAgent(
                    wv, SiteAdapter.forKey(Sites.key(acc.homeUrl)),
                    ChatPrompt.webPrompt(m.name, others, ChatPrompt.delta(lines, m.key, chat.seen[m.key]), role, reviewOf, chat.instruction),
                    ChatPrompt.closingLine(m.name),
                    stillAlive = { act.liveWebView(acc.id) === wv },
                    onPartial, onDone, onError,
                )
            }
            else -> null
        }
        if (agent == null) { onError(act.getString(R.string.chat_cannot_open)); return }
        active += agent
        agent.start()
    }

    fun stop() {
        if (!running) return
        active.forEach { it.cancel() }
        for (m in chat.messages) if (m.state == ChatMessage.State.PENDING) m.state = ChatMessage.State.CANCELLED
        finish(round)
    }

    companion object {
        const val MAX_WEB = 4
        const val MAX_ATTACH = 8
        const val REQ_ATTACH = 47
    }
}
