package id.ruangakun.multi

import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Layar Premium: pilih paket, cara bayar, kode perangkat, dan kolom kode lisensi. */
class PremiumDialog(private val act: MainActivity, private val message: String?) :
    Dialog(act, R.style.PremiumDialog) {

    private val body = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(act.dp(20), act.dp(20), act.dp(20), act.dp(16))
        background = GradientDrawable().apply {
            cornerRadius = act.dp(20).toFloat()
            setColor(act.color(R.color.surface))
            setStroke(act.dp(1), act.color(R.color.stroke))
        }
    }
    private var lifetimeSelected = false
    private var licenseDraft = ""
    private var input: EditText? = null

    init {
        setContentView(ScrollView(act).apply { addView(body) })
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        refresh()
    }

    fun refresh() {
        input?.let { licenseDraft = it.text.toString() }
        input = null
        body.removeAllViews()
        val s = act.status
        val lic = act.license
        val lifetimeActive = s.plan == LicenseManager.Plan.LIFETIME

        val (title, sub) = when {
            lifetimeActive -> R.string.p_title_lifetime to act.getString(R.string.p_sub_lifetime)
            s.tampered -> R.string.p_title_renew to act.getString(R.string.p_sub_tampered)
            s.expired -> R.string.p_title_renew to
                act.getString(R.string.p_sub_expired, lic.formatDate(s.expiry!!), lic.freeLimit)
            s.plan == LicenseManager.Plan.MONTHLY -> R.string.p_title_monthly to
                act.getString(R.string.p_sub_monthly, lic.formatDate(s.expiry!!))
            else -> R.string.p_title_free to (message ?: act.getString(R.string.p_sub_free, lic.freeLimit))
        }
        body.addView(text(act.getString(title), 20f, R.color.text, bold = true))
        body.addView(text(sub, 14f, R.color.text_muted).apply { setPadding(0, act.dp(4), 0, act.dp(12)) })

        if (lifetimeActive) {
            addDeviceCode()
            addCloseButton()
            return
        }

        // Pilihan paket
        val plans = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        plans.addView(planCard(R.string.plan_monthly_name, R.string.price_monthly, R.string.plan_monthly_period,
            null, !lifetimeSelected) { lifetimeSelected = false; refresh() },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = act.dp(8) })
        plans.addView(planCard(R.string.plan_lifetime_name, R.string.price_lifetime, R.string.plan_lifetime_period,
            act.getString(R.string.tag_best), lifetimeSelected) { lifetimeSelected = true; refresh() },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        body.addView(plans)

        val price = act.getString(if (lifetimeSelected) R.string.price_lifetime else R.string.price_monthly)
        val planName = act.getString(if (lifetimeSelected) R.string.plan_lifetime_name else R.string.plan_monthly_name)

        // Langkah 1: transfer
        val account = act.getString(R.string.pay_account)
        if (account.isNotBlank()) {
            body.addView(step(act.getString(R.string.step1, price)))
            val bank = act.getString(R.string.pay_bank)
            val holder = act.getString(R.string.pay_holder)
            body.addView(copyBox(
                (if (bank.isNotBlank()) "$bank  " else "") + account,
                if (holder.isNotBlank()) act.getString(R.string.holder, holder) else null,
                account,
            ))
        } else {
            body.addView(step(act.getString(R.string.step1_contact, planName)))
        }

        // Langkah 2: kirim bukti + kode perangkat
        body.addView(step(act.getString(R.string.step2)))
        addDeviceCode()
        val wa = act.getString(R.string.admin_whatsapp).filter { it.isDigit() }
        if (wa.isNotEmpty()) {
            val msg = act.getString(R.string.wa_message, price, planName, lic.deviceCode)
            body.addView(act.primaryButton(act.getString(R.string.wa_btn)).apply {
                setOnClickListener { act.openExternal("https://wa.me/$wa?text=" + Uri.encode(msg)) }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(10) })
        }

        // Langkah 3: kode lisensi
        body.addView(step(act.getString(R.string.step3)))
        val codeField = EditText(act).also { input = it }.apply {
            hint = act.getString(R.string.license_hint)
            setText(licenseDraft)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(act.color(R.color.text))
            setHintTextColor(act.color(R.color.text_muted))
            setPadding(act.dp(12), act.dp(10), act.dp(12), act.dp(10))
            background = rounded(R.color.bg, R.color.stroke)
        }
        body.addView(codeField)
        val error = text("", 13f, R.color.danger).apply { visibility = View.GONE; setPadding(0, act.dp(6), 0, 0) }
        body.addView(error)
        body.addView(act.primaryButton(act.getString(R.string.activate)).apply {
            setOnClickListener {
                licenseDraft = codeField.text.toString()
                val err = act.license.activate(licenseDraft)
                if (err == null) {
                    licenseDraft = ""
                    dismiss()
                    act.onPremiumActivated()
                } else {
                    error.text = act.getString(err)
                    error.visibility = View.VISIBLE
                }
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = act.dp(10) })

        addCloseButton()
        body.addView(text(act.getString(R.string.disclaimer), 11f, R.color.text_muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, act.dp(8), 0, 0)
        })
    }

    private fun addDeviceCode() {
        body.addView(copyBox(act.license.deviceCode, act.getString(R.string.device_code), act.license.deviceCode))
    }

    private fun addCloseButton() {
        body.addView(text(act.getString(R.string.close), 15f, R.color.text_muted, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, act.dp(14), 0, act.dp(6))
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(act).apply {
        text = s
        textSize = size
        setTextColor(act.color(color))
        setLineSpacing(0f, 1.15f)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun step(s: String) = text(s, 14f, R.color.text, bold = true).apply {
        setPadding(0, act.dp(16), 0, act.dp(6))
    }

    private fun rounded(fill: Int, stroke: Int) = GradientDrawable().apply {
        cornerRadius = act.dp(12).toFloat()
        setColor(act.color(fill))
        setStroke(act.dp(1), act.color(stroke))
    }

    private fun planCard(name: Int, price: Int, period: Int, tag: String?, selected: Boolean, onClick: () -> Unit) =
        LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(act.dp(14), act.dp(12), act.dp(14), act.dp(12))
            background = rounded(if (selected) R.color.surface_2 else R.color.bg,
                if (selected) R.color.accent else R.color.stroke)
            val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(text(act.getString(name), 14f, R.color.text_muted, bold = true))
            if (tag != null) {
                head.addView(text(tag, 10f, R.color.on_accent, bold = true).apply {
                    setPadding(act.dp(6), act.dp(1), act.dp(6), act.dp(1))
                    background = GradientDrawable().apply {
                        cornerRadius = act.dp(8).toFloat(); setColor(act.color(R.color.accent))
                    }
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = act.dp(6) })
            }
            addView(head)
            addView(text(act.getString(price), 18f, R.color.text, bold = true))
            addView(text(act.getString(period), 12f, R.color.text_muted))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun copyBox(main: String, caption: String?, toCopy: String) = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(act.dp(14), act.dp(10), act.dp(8), act.dp(10))
        background = rounded(R.color.bg, R.color.stroke)
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        if (caption != null) col.addView(text(caption, 12f, R.color.text_muted))
        col.addView(text(main, 16f, R.color.text, bold = true).apply { setTextIsSelectable(true) })
        addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(text(act.getString(R.string.copy), 14f, R.color.accent, bold = true).apply {
            setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
            setOnClickListener { act.copy(toCopy) }
        })
    }
}
