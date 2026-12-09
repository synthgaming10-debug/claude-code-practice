package id.ruangakun.multi

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.webkit.ProfileStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cadangkan & pulihkan sesi login (cookie) per akun atau semua akun, plus pengaturan kunci aplikasi.
 * File cadangan setara kata sandi: siapa pun yang memegangnya bisa masuk ke akun.
 */
class BackupPanel(private val act: MainActivity) {

    private var pendingExport: String? = null
    private var pendingExportInfo = ""
    /** Akun tujuan impor; null = file cadangan berisi banyak akun. */
    private var importTarget: Account? = null

    private fun toast(msg: String) = Toast.makeText(act, msg, Toast.LENGTH_LONG).show()

    private fun needMultiProfile(): Boolean {
        if (act.isMultiProfile) return false
        toast(act.getString(R.string.backup_needs_webview))
        return true
    }

    /** Menu aplikasi → "Cadangan & keamanan". */
    fun showMenu() {
        val lock = act.lock
        val items = listOf<Pair<String, () -> Unit>>(
            act.getString(R.string.backup_export_all) to { export(act.store.accounts.filter { !act.isLocked(it) }) },
            act.getString(R.string.backup_import) to { pickImport(null) },
            act.getString(if (lock.enabled) R.string.lock_menu_on else R.string.lock_menu_off) to { lock.toggle(!lock.enabled) },
        )
        AlertDialog.Builder(act)
            .setTitle(R.string.backup_title)
            .setItems(items.map { it.first }.toTypedArray()) { _, w -> items[w].second() }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    // ---------------------------------------------------------------- ekspor

    private fun passwordField(hint: Int) = EditText(act).apply {
        this.hint = act.getString(hint)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setSingleLine()
        textSize = 16f
    }

    fun export(accounts: List<Account>) {
        if (needMultiProfile()) return
        if (accounts.isEmpty()) { toast(act.getString(R.string.backup_nothing)); return }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(22), act.dp(8), act.dp(22), act.dp(4))
        }
        box.addView(act.text(act.getString(R.string.backup_export_warning), 14f, R.color.text).apply { setLineSpacing(0f, 1.25f) })
        val pass = passwordField(R.string.backup_password_hint)
        val again = passwordField(R.string.backup_password_again)
        box.addView(pass, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = act.dp(12) })
        box.addView(again)
        box.addView(act.text(act.getString(R.string.backup_export_note), 12f, R.color.text_muted).apply {
            setLineSpacing(0f, 1.2f); setPadding(0, act.dp(10), 0, act.dp(6))
        })
        val title = if (accounts.size == 1) act.getString(R.string.backup_export_one, accounts[0].name) else act.getString(R.string.backup_export_all)
        val dialog = AlertDialog.Builder(act)
            .setTitle(title)
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(R.string.backup_continue, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p = pass.text.toString()
                if (p != again.text.toString()) { again.error = act.getString(R.string.backup_password_mismatch); return@setOnClickListener }
                dialog.dismiss()
                build(accounts, p.ifEmpty { null })
            }
        }
        dialog.show()
    }

    private fun build(accounts: List<Account>, password: String?) {
        val store = ProfileStore.getInstance()
        val entries = accounts.map { acc ->
            val cm = store.getProfile(acc.profileName)?.cookieManager
            val hosts = CookieDomains.hosts(listOfNotNull(acc.homeUrl, acc.lastUrl))
            val cookies = if (cm == null) emptyList() else CookieDomains.merge(hosts.map { it to cm.getCookie("https://$it/") })
            BackupFile.Entry(acc.id, acc.name, acc.homeUrl, acc.desktop, acc.color, cookies)
        }
        val total = entries.sumOf { it.cookies.size }
        if (total == 0) { toast(act.getString(R.string.backup_no_cookies)); return }
        pendingExportInfo = act.getString(R.string.backup_saved, entries.count { it.cookies.isNotEmpty() }, total)
        Thread {
            val text = BackupFile.encode(entries, password)
            act.runOnUiThread {
                pendingExport = text
                val date = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                val who = if (accounts.size == 1) "-" + Downloads.fileName(accounts[0].name, null).replace(' ', '_') else ""
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, "RuangAkun-sesi$who-$date.json")
                }
                runCatching { act.startActivityForResult(intent, REQ_EXPORT) }
                    .onFailure { toast(act.getString(R.string.backup_no_picker)) }
            }
        }.start()
    }

    // ---------------------------------------------------------------- impor

    fun pickImport(target: Account?) {
        if (needMultiProfile()) return
        importTarget = target
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
        runCatching { act.startActivityForResult(intent, REQ_IMPORT) }.onFailure { toast(act.getString(R.string.backup_no_picker)) }
    }

    /** true jika hasil ini milik panel cadangan. */
    fun onActivityResult(req: Int, result: Int, data: Intent?): Boolean {
        if (req != REQ_EXPORT && req != REQ_IMPORT) return false
        val uri = data?.data
        if (result != Activity.RESULT_OK || uri == null) { pendingExport = null; return true }
        if (req == REQ_EXPORT) {
            val text = pendingExport ?: return true
            pendingExport = null
            runCatching {
                act.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            }.onSuccess { toast(pendingExportInfo) }.onFailure { toast(act.getString(R.string.backup_write_failed, it.message)) }
            return true
        }
        val text = runCatching {
            act.contentResolver.openInputStream(uri)!!.use { input ->
                val bytes = input.readBytes()
                if (bytes.size > 20_000_000) throw IllegalStateException("file terlalu besar")
                String(bytes, Charsets.UTF_8)
            }
        }.getOrElse { toast(act.getString(R.string.backup_read_failed, it.message)); return true }
        handleImport(text)
        return true
    }

    private fun handleImport(text: String) {
        val target = importTarget
        if (BackupFile.isBackup(text)) {
            if (BackupFile.isEncrypted(text)) askPassword { p -> decode(text, p, target) } else decode(text, null, target)
            return
        }
        val cookies = SiteCookie.parseList(text)
        if (cookies.isNullOrEmpty()) { toast(act.getString(R.string.backup_unknown_format)); return }
        if (target != null) confirmReplace(target, cookies) else chooseAccount { confirmReplace(it, cookies) }
    }

    private fun askPassword(onPassword: (String) -> Unit) {
        val f = passwordField(R.string.backup_password)
        AlertDialog.Builder(act)
            .setTitle(R.string.backup_locked_file)
            .setView(LinearLayout(act).apply { setPadding(act.dp(22), act.dp(8), act.dp(22), 0); addView(f, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton(R.string.backup_open) { _, _ -> onPassword(f.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun decode(text: String, password: String?, target: Account?) {
        Thread {
            val r = runCatching { BackupFile.decode(text, password) }
            act.runOnUiThread {
                r.onFailure { toast(it.message ?: act.getString(R.string.backup_unknown_format)) }
                r.onSuccess { entries -> restore(entries.filter { it.cookies.isNotEmpty() }, target) }
            }
        }.start()
    }

    private fun restore(entries: List<BackupFile.Entry>, target: Account?) {
        if (entries.isEmpty()) { toast(act.getString(R.string.backup_no_cookies)); return }
        if (target != null) {
            if (entries.size == 1) return confirmReplace(target, entries[0].cookies)
            AlertDialog.Builder(act)
                .setTitle(act.getString(R.string.backup_pick_entry, target.name))
                .setItems(entries.map { it.name + "  ·  " + Sites.title(it.url) }.toTypedArray()) { _, w ->
                    confirmReplace(target, entries[w].cookies)
                }
                .show()
            return
        }
        val existing = entries.filter { e -> act.store.find(e.id) != null }
        val fresh = entries - existing.toSet()
        AlertDialog.Builder(act)
            .setTitle(R.string.backup_import)
            .setMessage(act.getString(R.string.backup_restore_all_msg, entries.size, existing.size, fresh.size))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.backup_restore) { _, _ ->
                var done = 0
                var skipped = 0
                for (e in entries) {
                    val acc = act.store.find(e.id) ?: act.addAccountFromBackup(e.name, e.url, e.desktop, e.color)
                    if (acc == null || act.isLocked(acc)) { skipped++; continue }
                    apply(acc, e.cookies, replace = true)
                    done++
                }
                act.onAccountsRestored()
                toast(act.getString(R.string.backup_restored_all, done) +
                    if (skipped > 0) " " + act.getString(R.string.backup_skipped_limit, skipped) else "")
            }
            .show()
    }

    private fun chooseAccount(onPick: (Account) -> Unit) {
        val list = act.store.accounts.filter { !act.isLocked(it) }
        if (list.isEmpty()) { toast(act.getString(R.string.backup_need_account)); return }
        AlertDialog.Builder(act)
            .setTitle(R.string.backup_choose_account)
            .setItems(list.map { it.name + "  ·  " + Sites.title(it.homeUrl) }.toTypedArray()) { _, w -> onPick(list[w]) }
            .show()
    }

    private fun confirmReplace(acc: Account, cookies: List<SiteCookie>) {
        AlertDialog.Builder(act)
            .setTitle(act.getString(R.string.backup_restore_to, acc.name))
            .setMessage(act.getString(R.string.backup_restore_msg, cookies.size, acc.name))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.backup_restore) { _, _ ->
                apply(acc, cookies, replace = true)
                act.onAccountsRestored()
                toast(act.getString(R.string.backup_restored_one, cookies.size, acc.name))
            }
            .show()
    }

    /** Tulis cookie ke profil WebView akun, lalu muat ulang halamannya. */
    private fun apply(acc: Account, cookies: List<SiteCookie>, replace: Boolean) {
        val cm = ProfileStore.getInstance().getOrCreateProfile(acc.profileName).cookieManager
        val write = {
            for (c in cookies) runCatching { cm.setCookie(c.url, c.header()) }
            cm.flush()
            act.reloadAccount(acc.id)
        }
        if (replace) cm.removeAllCookies { write() } else write()
    }

    companion object {
        const val REQ_EXPORT = 45
        const val REQ_IMPORT = 46
    }
}
