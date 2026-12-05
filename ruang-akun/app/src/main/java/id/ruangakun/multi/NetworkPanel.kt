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

    fun showProxyDialog() {
        val current = act.proxy.config
        val b = box()
        val hostF = field(current?.host.orEmpty(), "contoh: proxy.penyedia.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val portF = field(current?.port?.toString().orEmpty(), "contoh: 8080", InputType.TYPE_CLASS_NUMBER)
        val userF = field(current?.user.orEmpty(), "kosongkan jika tanpa login", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val passType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val passF = field(current?.pass.orEmpty(), "", passType)

        b.addView(TextView(act).apply {
            text = act.getString(R.string.proxy_paste)
            setTextColor(act.color(R.color.accent))
            typeface = Typeface.DEFAULT_BOLD
            textSize = 14f
            setPadding(act.dp(14), act.dp(10), act.dp(14), act.dp(10))
            background = GradientDrawable().apply {
                cornerRadius = act.dp(18).toFloat()
                setColor(act.color(R.color.accent_soft))
            }
            setOnClickListener {
                val clip = act.getSystemService(ClipboardManager::class.java).primaryClip
                val txt = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(act)?.toString().orEmpty()
                val c = ProxySettings.parse(txt)
                if (c == null) {
                    Toast.makeText(act, R.string.proxy_paste_failed, Toast.LENGTH_LONG).show()
                } else {
                    hostF.setText(c.host); portF.setText(c.port.toString())
                    userF.setText(c.user); passF.setText(c.pass)
                }
            }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = act.dp(8) })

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
        val enable = Switch(act).apply {
            text = act.getString(R.string.proxy_enable)
            textSize = 15f
            setTextColor(act.color(R.color.text))
            isChecked = act.proxy.enabled || current == null
            setPadding(act.dp(4), act.dp(8), 0, act.dp(4))
        }
        b.addView(enable, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        b.addView(TextView(act).apply {
            text = act.getString(R.string.proxy_note)
            textSize = 12f
            setTextColor(act.color(R.color.text_muted))
            setLineSpacing(0f, 1.2f)
            setPadding(act.dp(4), act.dp(8), 0, act.dp(8))
        })

        val dialog = AlertDialog.Builder(act)
            .setTitle(R.string.proxy_title)
            .setView(scroll(b))
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .apply { if (current != null) setNeutralButton(R.string.proxy_clear, null) }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val host = hostF.text.toString().trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
                val port = portF.text.toString().trim().toIntOrNull()
                when {
                    host.isEmpty() || host.contains(' ') -> { hostF.error = act.getString(R.string.proxy_err_host); return@setOnClickListener }
                    port == null || port !in 1..65535 -> { portF.error = act.getString(R.string.proxy_err_port); return@setOnClickListener }
                }
                act.proxy.config = ProxySettings.Config(host, port!!, userF.text.toString().trim(), passF.text.toString())
                act.proxy.enabled = enable.isChecked
                dialog.dismiss()
                act.onProxyChanged()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                act.proxy.config = null
                act.proxy.enabled = false
                dialog.dismiss()
                act.onProxyChanged()
            }
        }
        dialog.show()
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
        val pc = act.proxy.config
        val proxyOn = act.proxy.enabled
        b.addView(statusRow(act.getString(R.string.net_proxy),
            if (proxyOn && pc != null) "${pc.host}:${pc.port}" else act.getString(R.string.net_off), proxyOn))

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
