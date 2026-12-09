package id.ruangakun.multi

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Dialog "Pengaturan Proxy" dan "VPN & cek IP". */
class NetworkPanel(private val act: MainActivity) {

    private fun label(s: String) = TextView(act).apply {
        text = s
        textSize = 12f
        setTextColor(act.color(R.color.text_muted))
        setPadding(act.dp(4), act.dp(12), 0, 0)
    }

    private fun field(value: String, hint: String, type: Int) = EditText(act).apply {
        setText(value)
        this.hint = hint
        setSingleLine()
        inputType = type
        textSize = 16f
    }

    private fun box() = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(act.dp(22), act.dp(4), act.dp(22), act.dp(4))
    }

    private fun scroll(v: View) = ScrollView(act).apply { addView(v) }

    // ------------------------------------------------------------ proxy

    private fun chip(label: String, onClick: () -> Unit) = TextView(act).apply {
        text = label
        setTextColor(act.color(R.color.accent))
        typeface = Typeface.DEFAULT_BOLD
        textSize = 14f
        setPadding(act.dp(14), act.dp(10), act.dp(14), act.dp(10))
        background = GradientDrawable().apply {
            cornerRadius = act.dp(18).toFloat()
            setColor(act.color(R.color.accent_soft))
        }
        setOnClickListener { onClick() }
    }

    private fun clipboardText(): String {
        val clip = act.getSystemService(ClipboardManager::class.java).primaryClip
        return clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(act)?.toString().orEmpty()
    }

    /** Daftar proxy tersimpan: pilih yang aktif, tambah, ubah, diagnosa, tes kecepatan. */
    fun showProxyDialog() {
        val ps = act.proxy
        val before = ps.enabled to ps.config
        val b = box()
        val enable = Switch(act).apply {
            text = act.getString(R.string.proxy_enable)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(act.color(R.color.text))
            setPadding(act.dp(4), act.dp(10), 0, act.dp(6))
        }
        b.addView(enable, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        b.addView(list)
        lateinit var render: () -> Unit

        val tools = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        b.addView(tools)
        b.addView(TextView(act).apply {
            text = act.getString(R.string.proxy_note)
            textSize = 12f
            setTextColor(act.color(R.color.text_muted))
            setLineSpacing(0f, 1.2f)
            setPadding(act.dp(4), act.dp(12), 0, act.dp(8))
        })

        render = {
            list.removeAllViews()
            enable.setOnCheckedChangeListener(null)
            enable.isChecked = ps.enabled
            enable.isEnabled = ps.profiles.isNotEmpty()
            enable.setOnCheckedChangeListener { _, on -> ps.enabled = on }
            if (ps.profiles.isEmpty()) {
                list.addView(TextView(act).apply {
                    text = act.getString(R.string.proxy_empty)
                    textSize = 14f
                    setTextColor(act.color(R.color.text_muted))
                    setPadding(act.dp(4), act.dp(10), 0, act.dp(6))
                })
            }
            val activeId = ps.active?.id
            for (p in ps.profiles) list.addView(profileRow(p, p.id == activeId, onSelect = { ps.select(p); render() }) {
                profileActions(p, render)
            })
            tools.removeAllViews()
            val row1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            row1.addView(chip(act.getString(R.string.proxy_add)) { showProxyEditor(null, null, render) })
            row1.addView(chip(act.getString(R.string.proxy_paste)) { pasteProfiles(render) },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = act.dp(8) })
            tools.addView(row1, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = act.dp(10) })
            ps.active?.let { a ->
                val row2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                row2.addView(chip(act.getString(R.string.proxy_diagnose)) { showCheck(a, a.config, speed = false, onResolved = { render() }) })
                row2.addView(chip(act.getString(R.string.proxy_speed)) { showCheck(a, a.config, speed = true, onResolved = { render() }) },
                    LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = act.dp(8) })
                tools.addView(row2, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = act.dp(8) })
            }
        }
        render()

        val dialog = AlertDialog.Builder(act)
            .setTitle(R.string.proxy_title)
            .setView(scroll(b))
            .setPositiveButton(R.string.close, null)
            .create()
        dialog.setOnDismissListener {
            if ((ps.enabled to ps.config) != before) act.onProxyChanged()
        }
        dialog.show()
    }

    private fun profileRow(p: ProxySettings.Profile, active: Boolean, onSelect: () -> Unit, onMore: () -> Unit) =
        LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(12), act.dp(8), act.dp(2), act.dp(8))
            background = GradientDrawable().apply {
                cornerRadius = act.dp(14).toFloat()
                setColor(act.color(if (active) R.color.accent_soft else R.color.bg))
                if (active) setStroke(act.dp(1), act.color(R.color.accent))
            }
            addView(TextView(act).apply {
                text = if (active) "●" else "○"
                textSize = 18f
                setTextColor(act.color(if (active) R.color.accent else R.color.text_muted))
                setPadding(0, 0, act.dp(10), 0)
            })
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(act).apply {
                text = p.name; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(act.color(R.color.text))
            })
            col.addView(TextView(act).apply {
                text = p.config.summary + if (p.config.hasAuth) " · " + act.getString(R.string.proxy_with_login) else ""
                textSize = 12f; setTextColor(act.color(R.color.text_muted))
            })
            addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(act.icon(R.drawable.ic_more, act.color(R.color.text_muted), 40, R.string.more_desc, 9) { onMore() })
            setOnClickListener { onSelect() }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(8) }
        }

    private fun profileActions(p: ProxySettings.Profile, render: () -> Unit) {
        val items = listOf<Pair<Int, () -> Unit>>(
            R.string.proxy_use to { act.proxy.select(p); render() },
            R.string.proxy_edit to { showProxyEditor(p, null, render) },
            R.string.proxy_diagnose to { showCheck(p, p.config, speed = false, onResolved = { render() }) },
            R.string.proxy_speed to { showCheck(p, p.config, speed = true, onResolved = { render() }) },
            R.string.delete to {
                AlertDialog.Builder(act)
                    .setTitle(p.name)
                    .setMessage(R.string.proxy_delete_msg)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete) { _, _ -> act.proxy.remove(p); render() }
                    .show()
                Unit
            },
        )
        AlertDialog.Builder(act).setTitle(p.name)
            .setItems(items.map { act.getString(it.first) }.toTypedArray()) { _, w -> items[w].second() }
            .show()
    }

    /** Tempel satu proxy (buka formulir) atau banyak sekaligus (langsung disimpan). */
    private fun pasteProfiles(render: () -> Unit) {
        val found = ProxySettings.parseAll(clipboardText())
        when {
            found.isEmpty() -> Toast.makeText(act, R.string.proxy_paste_failed, Toast.LENGTH_LONG).show()
            found.size == 1 -> showProxyEditor(null, found[0], render)
            else -> {
                found.forEach { act.proxy.add(act.proxy.nextName(), it) }
                Toast.makeText(act, act.getString(R.string.proxy_pasted_many, found.size), Toast.LENGTH_LONG).show()
                render()
            }
        }
    }

    /** Formulir tambah/ubah satu proxy. */
    private fun showProxyEditor(existing: ProxySettings.Profile?, initial: ProxySettings.Config?, onSaved: () -> Unit) {
        val current = existing?.config ?: initial
        val b = box()
        val nameF = field(existing?.name ?: act.proxy.nextName(), act.getString(R.string.proxy_name_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        val types = ProxySettings.Type.values()
        val typeSpin = android.widget.Spinner(act).apply {
            adapter = android.widget.ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item,
                types.map { if (it == ProxySettings.Type.AUTO) act.getString(R.string.proxy_type_auto) else it.label })
            setSelection(types.indexOf(current?.type ?: ProxySettings.Type.AUTO))
        }
        val hostF = field(current?.host.orEmpty(), "contoh: proxy.penyedia.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val portF = field(current?.port?.toString().orEmpty(), "contoh: 8080 atau 1080", InputType.TYPE_CLASS_NUMBER)
        val userF = field(current?.user.orEmpty(), "kosongkan jika tanpa login", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val passType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val passF = field(current?.pass.orEmpty(), "", passType)

        fun fill(c: ProxySettings.Config) {
            hostF.setText(c.host); portF.setText(c.port.toString())
            userF.setText(c.user); passF.setText(c.pass)
            typeSpin.setSelection(types.indexOf(c.type))
        }
        b.addView(chip(act.getString(R.string.proxy_paste)) {
            val c = ProxySettings.parse(clipboardText())
            if (c == null) Toast.makeText(act, R.string.proxy_paste_failed, Toast.LENGTH_LONG).show() else fill(c)
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = act.dp(8) })
        b.addView(label(act.getString(R.string.proxy_name))); b.addView(nameF)
        b.addView(label(act.getString(R.string.proxy_type))); b.addView(typeSpin)
        b.addView(label(act.getString(R.string.proxy_host))); b.addView(hostF)
        b.addView(label(act.getString(R.string.proxy_port))); b.addView(portF)
        b.addView(label(act.getString(R.string.proxy_user))); b.addView(userF)
        b.addView(label(act.getString(R.string.proxy_pass))); b.addView(passF)
        b.addView(CheckBox(act).apply {
            text = act.getString(R.string.proxy_show_pass)
            setTextColor(act.color(R.color.text_muted))
            setOnCheckedChangeListener { _, on ->
                passF.inputType = if (on) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else passType
                passF.setSelection(passF.text.length)
            }
        })

        /** Isi formulir → Config, atau null (dengan pesan galat di kolomnya). */
        fun read(): ProxySettings.Config? {
            val raw = hostF.text.toString().trim()
            // Host yang ditempel lengkap ("socks5://user:pass@host:port") langsung diurai.
            if (raw.contains("://") || raw.contains('@')) ProxySettings.parse(raw)?.let { fill(it); return it }
            val host = raw.trimEnd('/')
            val port = portF.text.toString().trim().toIntOrNull()
            when {
                host.isEmpty() || host.any { it.isWhitespace() } -> { hostF.error = act.getString(R.string.proxy_err_host); return null }
                port == null || port !in 1..65535 -> { portF.error = act.getString(R.string.proxy_err_port); return null }
            }
            return ProxySettings.Config(host, port!!, userF.text.toString().trim(), passF.text.toString(),
                types[typeSpin.selectedItemPosition])
        }

        val dialog = AlertDialog.Builder(act)
            .setTitle(if (existing == null) R.string.proxy_add_title else R.string.proxy_edit)
            .setView(scroll(b))
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.proxy_test, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val c = read() ?: return@setOnClickListener
                val name = nameF.text.toString().trim().ifEmpty { act.proxy.nextName() }
                val p = if (existing != null) {
                    existing.name = name; existing.config = c; act.proxy.save(); existing
                } else act.proxy.add(name, c).also { act.proxy.select(it) }
                dialog.dismiss()
                onSaved()
                if (c.type == ProxySettings.Type.AUTO) detectInBackground(p, onSaved)
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val c = read() ?: return@setOnClickListener
                showCheck(null, c, speed = false) { resolved ->
                    if (types[typeSpin.selectedItemPosition] == ProxySettings.Type.AUTO) typeSpin.setSelection(types.indexOf(resolved.type))
                }
            }
        }
        dialog.show()
    }

    /** Jenis "Otomatis" dicari di latar agar daftar langsung menampilkan jenis aslinya. */
    private fun detectInBackground(p: ProxySettings.Profile, onDone: () -> Unit) {
        val c = p.config
        Thread {
            val t = runCatching { ProxyClient.detect(c) }.getOrNull() ?: return@Thread
            act.runOnUiThread {
                if (p.config == c && act.proxy.profiles.contains(p)) {
                    p.config = c.copy(type = t)
                    act.proxy.save()
                    if (act.proxy.enabled && act.proxy.active === p) act.onProxyChanged()
                    onDone()
                }
            }
        }.start()
    }

    /**
     * Dialog diagnosa atau tes kecepatan. [onResolved] dipanggil bila jenis proxy berhasil dipastikan;
     * untuk profil tersimpan berjenis Otomatis, jenisnya sekaligus disimpan.
     */
    private fun showCheck(
        profile: ProxySettings.Profile?, cfg: ProxySettings.Config, speed: Boolean,
        onResolved: ((ProxySettings.Config) -> Unit)? = null,
    ) {
        val b = box()
        b.addView(TextView(act).apply {
            text = (profile?.name?.let { "$it · " } ?: "") + cfg.summary
            textSize = 13f
            setTextColor(act.color(R.color.text_muted))
            setPadding(act.dp(4), act.dp(8), 0, act.dp(4))
        })
        val rows = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        b.addView(rows)
        val footer = TextView(act).apply {
            text = act.getString(if (speed) R.string.proxy_speed_note else R.string.proxy_diag_note)
            textSize = 12f
            setTextColor(act.color(R.color.text_muted))
            setLineSpacing(0f, 1.2f)
            setPadding(act.dp(4), act.dp(12), 0, act.dp(8))
        }
        b.addView(footer)

        val check = ProxyCheck { steps -> act.runOnUiThread { renderSteps(rows, steps) } }
        val dialog = AlertDialog.Builder(act)
            .setTitle(if (speed) R.string.proxy_speed else R.string.proxy_diagnose)
            .setView(scroll(b))
            .setPositiveButton(R.string.close, null)
            .create()
        dialog.setOnDismissListener { check.cancelled = true }
        dialog.show()
        Thread {
            if (speed) {
                check.speed(cfg)
            } else {
                val resolved = check.diagnose(cfg)
                if (resolved != null) act.runOnUiThread {
                    if (profile != null && profile.config == cfg && cfg.type != resolved.type) {
                        profile.config = resolved
                        act.proxy.save()
                        if (act.proxy.enabled && act.proxy.active === profile) act.onProxyChanged()
                    }
                    onResolved?.invoke(resolved)
                }
            }
            act.runOnUiThread { footer.text = act.getString(R.string.proxy_check_done) }
        }.start()
    }

    private fun renderSteps(rows: LinearLayout, steps: List<ProxyCheck.Step>) {
        rows.removeAllViews()
        for (s in steps) {
            val (mark, color) = when (s.state) {
                ProxyCheck.State.RUNNING -> "…" to R.color.text_muted
                ProxyCheck.State.OK -> "✓" to R.color.success
                ProxyCheck.State.FAIL -> "✗" to R.color.danger
                ProxyCheck.State.SKIP -> "–" to R.color.text_muted
            }
            rows.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(act.dp(12), act.dp(10), act.dp(12), act.dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = act.dp(12).toFloat()
                    setColor(act.color(if (s.state == ProxyCheck.State.FAIL) R.color.warning_soft else R.color.bg))
                }
                addView(TextView(act).apply {
                    text = mark; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(act.color(color)); minWidth = act.dp(24)
                })
                val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(act).apply {
                    text = s.title; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(act.color(R.color.text))
                })
                val detail = if (s.state == ProxyCheck.State.RUNNING) act.getString(R.string.net_checking) else s.detail
                if (detail.isNotEmpty()) col.addView(TextView(act).apply {
                    text = detail; textSize = 13f; setTextColor(act.color(R.color.text_muted))
                    setLineSpacing(0f, 1.2f); setTextIsSelectable(true)
                })
                addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(6) }
            })
        }
    }

    // ------------------------------------------------------------ VPN & IP

    private fun vpnActive(): Boolean {
        val cm = act.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    /** Aplikasi VPN yang terpasang (yang menyediakan layanan VpnService). */
    private fun vpnApps(): List<Pair<String, Intent>> {
        val pm = act.packageManager
        @Suppress("DEPRECATION")
        val services = pm.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), 0)
        return services.map { it.serviceInfo.packageName }.distinct()
            .filter { it != act.packageName }
            .mapNotNull { pkg ->
                val launch = pm.getLaunchIntentForPackage(pkg) ?: return@mapNotNull null
                val name = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                name to launch
            }.sortedBy { it.first.lowercase() }
    }

    private fun statusRow(title: String, value: String, good: Boolean) = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(act.dp(14), act.dp(12), act.dp(14), act.dp(12))
        background = GradientDrawable().apply {
            cornerRadius = act.dp(14).toFloat()
            setColor(act.color(R.color.bg))
        }
        addView(TextView(act).apply {
            text = title; textSize = 14f; setTextColor(act.color(R.color.text))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(TextView(act).apply {
            text = value; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(act.color(if (good) R.color.success else R.color.text_muted))
        })
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(8) }
    }

    fun showVpnDialog() {
        val b = box()
        val vpn = vpnActive()
        b.addView(statusRow(act.getString(R.string.net_vpn),
            act.getString(if (vpn) R.string.net_on else R.string.net_off), vpn))
        val pa = act.proxy.active
        val proxyOn = act.proxy.enabled
        b.addView(statusRow(act.getString(R.string.net_proxy),
            if (proxyOn && pa != null) pa.config.summary else act.getString(R.string.net_off), proxyOn))

        b.addView(label(act.getString(R.string.net_ip_title)))
        val ipText = TextView(act).apply {
            text = act.getString(R.string.net_ip_hint)
            textSize = 14f
            setTextColor(act.color(R.color.text))
            setLineSpacing(0f, 1.25f)
            setPadding(act.dp(4), act.dp(6), act.dp(4), act.dp(8))
            setTextIsSelectable(true)
        }
        b.addView(ipText)
        b.addView(act.primaryButton(act.getString(R.string.net_check_ip)).apply {
            setOnClickListener {
                ipText.text = act.getString(R.string.net_checking)
                isEnabled = false
                act.checkIp { result ->
                    ipText.text = result
                    isEnabled = true
                }
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(4) })

        val apps = vpnApps()
        b.addView(label(act.getString(R.string.net_vpn_apps)))
        if (apps.isEmpty()) {
            b.addView(TextView(act).apply {
                text = act.getString(R.string.net_no_vpn_apps)
                textSize = 13f
                setTextColor(act.color(R.color.text_muted))
                setPadding(act.dp(4), act.dp(6), 0, 0)
            })
        }
        for ((name, intent) in apps) {
            b.addView(TextView(act).apply {
                text = act.getString(R.string.net_open_app, name)
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(act.color(R.color.accent))
                setPadding(act.dp(14), act.dp(12), act.dp(14), act.dp(12))
                background = GradientDrawable().apply {
                    cornerRadius = act.dp(14).toFloat()
                    setStroke(act.dp(1), act.color(R.color.stroke))
                }
                setOnClickListener { act.startActivity(intent) }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(8) })
        }
        b.addView(TextView(act).apply {
            text = act.getString(R.string.net_vpn_settings)
            textSize = 14f
            setTextColor(act.color(R.color.text_muted))
            gravity = Gravity.CENTER
            setPadding(0, act.dp(14), 0, act.dp(4))
            setOnClickListener {
                runCatching { act.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        b.addView(TextView(act).apply {
            text = act.getString(R.string.net_note)
            textSize = 12f
            setTextColor(act.color(R.color.text_muted))
            setLineSpacing(0f, 1.2f)
            setPadding(act.dp(4), act.dp(10), 0, act.dp(8))
        })

        AlertDialog.Builder(act)
            .setTitle(R.string.net_title)
            .setView(scroll(b))
            .setPositiveButton(R.string.close, null)
            .show()
    }
}
