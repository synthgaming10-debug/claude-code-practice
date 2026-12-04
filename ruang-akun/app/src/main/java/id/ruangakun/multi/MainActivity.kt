package id.ruangakun.multi

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class MainActivity : Activity() {

    private lateinit var store: AccountStore
    lateinit var license: LicenseManager
        private set
    var status: LicenseManager.Status = LicenseManager.Status(LicenseManager.Plan.FREE, null, false, false)
        private set

    private val webViews = HashMap<String, WebView>()
    private var multiProfile = false

    private lateinit var chipRow: LinearLayout
    private lateinit var badge: TextView
    private lateinit var progress: ProgressBar
    private lateinit var container: FrameLayout
    private lateinit var overlay: LinearLayout
    private lateinit var overlayIcon: TextView
    private lateinit var overlayTitle: TextView
    private lateinit var overlayText: TextView
    private lateinit var overlayButton: TextView

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var premiumDialog: PremiumDialog? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hourlyCheck = object : Runnable {
        override fun run() {
            if (multiProfile) refreshLicense()
            handler.postDelayed(this, HOUR)
        }
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AccountStore(this)
        license = LicenseManager(this)
        status = license.status()
        setContentView(buildLayout())

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { handleBack() }
        }

        multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        if (!multiProfile) {
            renderChips()
            showOverlay("⚠️", getString(R.string.webview_title), getString(R.string.webview_text),
                getString(R.string.webview_btn)) {
                openExternal("market://details?id=com.google.android.webview")
            }
            return
        }
        cleanupPendingProfiles()
        openFirstAvailable()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(hourlyCheck)
        handler.postDelayed(hourlyCheck, HOUR)
        if (multiProfile) refreshLicense()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(hourlyCheck)
        if (!multiProfile) return
        store.save()
        for (acc in store.accounts) {
            if (!webViews.containsKey(acc.id)) continue
            runCatching { ProfileStore.getInstance().getProfile(acc.profileName)?.cookieManager?.flush() }
        }
    }

    override fun onDestroy() {
        webViews.values.forEach { it.destroy() }
        webViews.clear()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = handleBack()

    private fun handleBack() {
        val wv = activeWebView()
        if (wv != null && wv.visibility == View.VISIBLE && wv.canGoBack()) wv.goBack() else moveTaskToBack(true)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE) {
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCallback = null
        }
    }

    // ---------------------------------------------------------------- layout

    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun color(id: Int) = getColor(id)

    private fun buildLayout(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.bg))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(8), dp(4))
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = getString(R.string.brand)
            setTextColor(color(R.color.text))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        badge = TextView(this).apply {
            textSize = 12f
            setPadding(0, dp(2), 0, dp(2))
            setOnClickListener { showPremium(null) }
        }
        titles.addView(badge)
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(iconButton(R.drawable.ic_home, R.string.home_desc) { goHome() })
        header.addView(iconButton(R.drawable.ic_reload, R.string.reload_desc) { activeWebView()?.reload() })
        root.addView(header)

        chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        })

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(color(R.color.accent))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(color(R.color.bg))
            visibility = View.INVISIBLE
        }
        root.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, dp(3)))

        container = FrameLayout(this)
        overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(32), dp(32), dp(32))
            setBackgroundColor(color(R.color.bg))
            isClickable = true
        }
        overlayIcon = TextView(this).apply { textSize = 44f; gravity = Gravity.CENTER }
        overlayTitle = TextView(this).apply {
            textSize = 20f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setTextColor(color(R.color.text)); setPadding(0, dp(12), 0, dp(6))
        }
        overlayText = TextView(this).apply {
            textSize = 14f; gravity = Gravity.CENTER; setTextColor(color(R.color.text_muted))
            setLineSpacing(0f, 1.2f)
        }
        overlayButton = primaryButton("")
        overlay.addView(overlayIcon)
        overlay.addView(overlayTitle)
        overlay.addView(overlayText)
        overlay.addView(overlayButton, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            topMargin = dp(20)
        })
        container.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(container, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // Android 15 menggambar sampai tepi layar: beri jarak untuk status bar, navigasi & keyboard.
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        } else {
            root.fitsSystemWindows = true
        }
        return root
    }

    private fun iconButton(icon: Int, desc: Int, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        contentDescription = getString(desc)
        val ta = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
        background = ta.getDrawable(0); ta.recycle()
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        setOnClickListener { onClick() }
    }

    fun primaryButton(label: String) = TextView(this).apply {
        text = label
        setTextColor(color(R.color.on_accent))
        typeface = Typeface.DEFAULT_BOLD
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(dp(22), dp(12), dp(22), dp(12))
        background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(color(R.color.accent)) }
        isClickable = true
        isFocusable = true
    }

    // ---------------------------------------------------------------- chips & state

    private fun isLocked(acc: Account): Boolean =
        !status.unlimited && store.accounts.indexOf(acc) >= license.freeLimit

    private fun renderChips() {
        chipRow.removeAllViews()
        for (acc in store.accounts) {
            val locked = isLocked(acc)
            val active = acc.id == store.activeId && !locked
            val chip = chip((if (locked) "🔒 " else "") + acc.name, acc.color, active)
            if (locked) chip.alpha = 0.5f
            chip.setOnClickListener { openAccount(acc) }
            chip.setOnLongClickListener { showAccountMenu(acc); true }
            chipRow.addView(chip)
        }
        chipRow.addView(chip(getString(R.string.chip_add), 0, false).apply {
            setTextColor(color(R.color.text_muted))
            setOnClickListener { requestAddAccount() }
        })
        renderBadge()
    }

    private fun chip(label: String, dotColor: Int, active: Boolean) = TextView(this).apply {
        text = label
        textSize = 14f
        setSingleLine()
        setTextColor(color(R.color.text))
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(7), dp(14), dp(7))
        if (active) typeface = Typeface.DEFAULT_BOLD
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(color(if (active) R.color.surface_2 else R.color.surface))
            setStroke(dp(1), if (active && dotColor != 0) dotColor else color(R.color.stroke))
        }
        if (dotColor != 0) {
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(dotColor); setSize(dp(10), dp(10))
            }
            setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
            compoundDrawablePadding = dp(8)
        }
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) }
    }

    private fun renderBadge() {
        val s = status
        when {
            s.tampered -> { badge.setTextColor(color(R.color.warning)); badge.text = getString(R.string.badge_tampered) }
            s.expired -> { badge.setTextColor(color(R.color.warning)); badge.text = getString(R.string.badge_expired) }
            s.plan == LicenseManager.Plan.LIFETIME -> {
                badge.setTextColor(color(R.color.accent)); badge.text = getString(R.string.badge_lifetime)
            }
            s.plan == LicenseManager.Plan.MONTHLY -> {
                badge.setTextColor(color(R.color.accent))
                badge.text = getString(R.string.badge_monthly, license.formatDate(s.expiry!!))
            }
            else -> {
                badge.setTextColor(color(R.color.text_muted))
                badge.text = getString(R.string.badge_free,
                    minOf(store.accounts.size, license.freeLimit), license.freeLimit)
            }
        }
    }

    /** Hitung ulang status lisensi; tutup WebView akun yang kini terkunci. */
    fun refreshLicense() {
        status = license.status()
        for (acc in store.accounts) if (isLocked(acc)) destroyWebView(acc)
        val current = store.find(store.activeId)
        if (current == null || isLocked(current)) openFirstAvailable() else { renderChips(); updateOverlay() }
        premiumDialog?.takeIf { it.isShowing }?.refresh()
    }

    private fun openFirstAvailable() {
        val current = store.find(store.activeId)?.takeIf { !isLocked(it) }
        val target = current ?: store.accounts.firstOrNull { !isLocked(it) }
        if (target != null) openAccount(target) else { renderChips(); updateOverlay() }
    }

    private fun updateOverlay() {
        val acc = store.find(store.activeId)
        when {
            store.accounts.isEmpty() -> showOverlay("👋", getString(R.string.empty_title),
                getString(R.string.empty_text), getString(R.string.add_account_btn)) { requestAddAccount() }
            acc == null || isLocked(acc) -> {
                webViews.values.forEach { it.visibility = View.GONE }
                showOverlay("👆", getString(R.string.choose_title), getString(R.string.choose_text), null, null)
            }
            else -> overlay.visibility = View.GONE
        }
    }

    private fun showOverlay(icon: String, title: String, text: String, button: String?, action: (() -> Unit)?) {
        overlayIcon.text = icon
        overlayTitle.text = title
        overlayText.text = text
        overlayButton.visibility = if (button == null) View.GONE else View.VISIBLE
        overlayButton.text = button
        overlayButton.setOnClickListener { action?.invoke() }
        overlay.visibility = View.VISIBLE
        overlay.bringToFront()
    }

    // ---------------------------------------------------------------- accounts

    private fun activeWebView(): WebView? = store.activeId?.let { webViews[it] }

    private fun openAccount(acc: Account) {
        if (!multiProfile) return
        if (isLocked(acc)) {
            showPremium(getString(R.string.free_locked, license.freeLimit, acc.name))
            return
        }
        store.activeId = acc.id
        val wv = webViews[acc.id] ?: createWebView(acc)
        webViews.values.forEach { it.visibility = if (it === wv) View.VISIBLE else View.GONE }
        progress.visibility = if (wv.progress in 1..99) View.VISIBLE else View.INVISIBLE
        renderChips()
        updateOverlay()
    }

    private fun goHome() {
        val acc = store.find(store.activeId) ?: return
        webViews[acc.id]?.loadUrl(acc.homeUrl)
    }

    private fun createWebView(acc: Account): WebView {
        ProfileStore.getInstance().getOrCreateProfile(acc.profileName)
        val wv = WebView(this)
        WebViewCompat.setProfile(wv, acc.profileName) // harus dipanggil sebelum WebView dipakai

        applySettings(wv, acc.desktop)
        ProfileStore.getInstance().getProfile(acc.profileName)?.cookieManager?.apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(wv, true)
        }
        wv.setBackgroundColor(color(R.color.bg))
        wv.webViewClient = Client(acc)
        wv.webChromeClient = Chrome(acc)
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            download(acc, url, userAgent, contentDisposition, mimeType)
        }
        container.addView(wv, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        webViews[acc.id] = wv
        wv.loadUrl(acc.lastUrl ?: acc.homeUrl)
        return wv
    }

    private fun applySettings(wv: WebView, desktop: Boolean) {
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.setSupportMultipleWindows(false)
        s.javaScriptCanOpenWindowsAutomatically = true
        s.builtInZoomControls = true
        s.displayZoomControls = false
        val base = WebViewDefaults.userAgent(this)
        // Hilangkan penanda WebView agar login Google/Meta tidak menolak.
        val mobileUa = base.replace("; wv", "").replace(" Version/4.0", "")
        s.userAgentString = if (desktop) WebViewDefaults.desktopUserAgent(base) else mobileUa
        s.useWideViewPort = true
        s.loadWithOverviewMode = desktop
    }

    private fun destroyWebView(acc: Account) {
        val wv = webViews.remove(acc.id) ?: return
        container.removeView(wv)
        wv.stopLoading()
        wv.destroy()
    }

    private fun deleteProfile(name: String) {
        val ok = runCatching { ProfileStore.getInstance().deleteProfile(name) }.getOrDefault(false)
        if (!ok) store.setPendingProfileDeletes(store.pendingProfileDeletes() + name)
    }

    private fun cleanupPendingProfiles() {
        val pending = store.pendingProfileDeletes()
        val left = pending.filterNot { name ->
            runCatching { ProfileStore.getInstance().deleteProfile(name) }.getOrDefault(false) ||
                name !in ProfileStore.getInstance().allProfileNames
        }.toSet()
        store.setPendingProfileDeletes(left)
    }

    // ---------------------------------------------------------------- dialogs

    private fun requestAddAccount() {
        if (!multiProfile) return
        if (!status.unlimited && store.accounts.size >= license.freeLimit) {
            showPremium(getString(R.string.free_limit, license.freeLimit))
            return
        }
        showSiteDialog(
            title = getString(R.string.add_title),
            initialName = getString(R.string.default_name, store.accounts.size + 1),
            initialUrl = null,
            okLabel = getString(R.string.add_ok),
        ) { name, url, desktop ->
            val acc = store.add(name, url, desktop)
            openAccount(acc)
        }
    }

    /** Dialog nama + pilihan situs (preset atau URL sendiri). name == null berarti kolom nama disembunyikan. */
    private fun showSiteDialog(
        title: String,
        initialName: String?,
        initialUrl: String?,
        okLabel: String,
        onOk: (name: String, url: String, desktop: Boolean) -> Unit,
    ) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val nameField = EditText(this).apply {
            hint = getString(R.string.field_name)
            setText(initialName)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSelectAllOnFocus(true)
        }
        if (initialName != null) {
            box.addView(label(R.string.field_name))
            box.addView(nameField)
        }
        box.addView(label(R.string.field_site))
        val labels = Sites.presets.map { it.label } + getString(R.string.site_custom)
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        box.addView(spinner)
        val urlField = EditText(this).apply {
            hint = "contoh: instagram.com"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            visibility = View.GONE
        }
        box.addView(urlField)
        val presetIndex = Sites.presets.indexOfFirst { it.url == initialUrl }
        when {
            initialUrl == null -> spinner.setSelection(0)
            presetIndex >= 0 -> spinner.setSelection(presetIndex)
            else -> { spinner.setSelection(labels.size - 1); urlField.setText(initialUrl) }
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                urlField.visibility = if (pos == labels.size - 1) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(okLabel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pos = spinner.selectedItemPosition
                val preset = Sites.presets.getOrNull(pos)
                val url = preset?.url ?: Sites.normalize(urlField.text.toString())
                if (url == null) {
                    urlField.error = getString(R.string.err_url)
                    return@setOnClickListener
                }
                val name = nameField.text.toString().trim().ifEmpty { initialName ?: "" }
                onOk(name, url, preset?.desktop ?: false)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun label(res: Int) = TextView(this).apply {
        text = getString(res)
        textSize = 12f
        setTextColor(color(R.color.text_muted))
        setPadding(dp(4), dp(12), 0, 0)
    }

    private fun showAccountMenu(acc: Account) {
        if (!multiProfile) return
        val items = mutableListOf(
            getString(R.string.menu_rename) to { rename(acc) },
            getString(R.string.menu_site) to { changeSite(acc) },
            getString(R.string.menu_color) to { changeColor(acc) },
            getString(if (acc.desktop) R.string.menu_desktop_off else R.string.menu_desktop_on) to {
                acc.desktop = !acc.desktop
                store.save()
                webViews[acc.id]?.let { applySettings(it, acc.desktop); it.reload() }
            },
        )
        if (store.accounts.indexOf(acc) > 0) {
            items += getString(R.string.menu_move_left) to { store.moveLeft(acc); refreshLicense() }
        }
        items += getString(R.string.menu_logout) to { confirmLogout(acc) }
        items += getString(R.string.menu_delete) to { confirmDelete(acc) }
        AlertDialog.Builder(this)
            .setTitle(acc.name)
            .setItems(items.map { it.first }.toTypedArray()) { _, which -> items[which].second() }
            .show()
    }

    private fun rename(acc: Account) {
        val field = EditText(this).apply {
            setText(acc.name); setSingleLine(); setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val box = FrameLayout(this).apply { setPadding(dp(22), dp(8), dp(22), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle(R.string.rename_title)
            .setView(box)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                field.text.toString().trim().takeIf { it.isNotEmpty() }?.let { acc.name = it; store.save(); renderChips() }
            }
            .show()
        field.requestFocus()
    }

    private fun changeSite(acc: Account) {
        showSiteDialog(getString(R.string.site_title), null, acc.homeUrl, getString(R.string.save)) { _, url, desktop ->
            acc.homeUrl = url
            acc.lastUrl = null
            acc.desktop = desktop
            store.save()
            webViews[acc.id]?.let { applySettings(it, desktop); it.loadUrl(url) }
        }
    }

    private fun changeColor(acc: Account) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(8))
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.color_title).setView(row)
            .setNegativeButton(R.string.cancel, null).create()
        for (c in AccountStore.PALETTE) {
            row.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(c)
                    if (c == acc.color) setStroke(dp(3), Color.WHITE)
                }
                setOnClickListener { acc.color = c; store.save(); renderChips(); dialog.dismiss() }
            }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(6); marginStart = dp(2) })
        }
        dialog.show()
    }

    private fun confirmLogout(acc: Account) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.logout_title, acc.name))
            .setMessage(R.string.logout_msg)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.logout) { _, _ ->
                val old = acc.profileName
                val wasActive = acc.id == store.activeId
                destroyWebView(acc)
                acc.generation++
                acc.lastUrl = null
                store.save()
                deleteProfile(old)
                if (wasActive) openAccount(acc) else renderChips()
            }
            .show()
    }

    private fun confirmDelete(acc: Account) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, acc.name))
            .setMessage(R.string.delete_msg)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                destroyWebView(acc)
                store.remove(acc)
                deleteProfile(acc.profileName)
                refreshLicense()
            }
            .show()
    }

    fun showPremium(message: String?) {
        premiumDialog?.dismiss()
        premiumDialog = PremiumDialog(this, message).also { it.show() }
    }

    fun onPremiumActivated() {
        Toast.makeText(this, R.string.premium_toast, Toast.LENGTH_SHORT).show()
        refreshLicense()
    }

    // ---------------------------------------------------------------- helpers

    fun copy(text: String) {
        val cm = getSystemService(android.content.ClipboardManager::class.java)
        cm.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.app_name), text))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    fun openExternal(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun download(acc: Account, url: String, ua: String, disposition: String?, mime: String?) {
        if (!url.startsWith("http")) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val name = URLUtil.guessFileName(url, disposition, mime)
            val cookies = ProfileStore.getInstance().getProfile(acc.profileName)?.cookieManager?.getCookie(url)
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mime)
                if (cookies != null) addRequestHeader("Cookie", cookies)
                addRequestHeader("User-Agent", ua)
                setTitle(name)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            }
            getSystemService(DownloadManager::class.java).enqueue(req)
            Toast.makeText(this, getString(R.string.download_started, name), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private inner class Client(private val acc: Account) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            val scheme = uri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https" || scheme == "about" || scheme == "blob" || scheme == "data") return false
            // Skema lain (intent:, whatsapp:, mailto:, tel:) dibuka di aplikasi terkait.
            try {
                if (scheme == "intent") {
                    val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    intent.addCategory(Intent.CATEGORY_BROWSABLE)
                    intent.component = null
                    intent.selector = null
                    try {
                        startActivity(intent)
                    } catch (e: ActivityNotFoundException) {
                        intent.getStringExtra("browser_fallback_url")?.let { view.loadUrl(it) }
                    }
                } else {
                    startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                }
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            if (acc.id == store.activeId) progress.visibility = View.VISIBLE
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (acc.id == store.activeId) progress.visibility = View.INVISIBLE
            if (url != null && url.startsWith("http")) acc.lastUrl = url
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Mesin halaman berhenti: buang WebView ini dan buat ulang, jangan biarkan aplikasi tertutup.
            if (webViews[acc.id] === view) {
                destroyWebView(acc)
                if (acc.id == store.activeId) openAccount(acc)
            }
            return true
        }
    }

    private inner class Chrome(private val acc: Account) : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (acc.id != store.activeId) return
            progress.progress = newProgress
            progress.visibility = if (newProgress < 100) View.VISIBLE else View.INVISIBLE
        }

        override fun onShowFileChooser(
            webView: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams,
        ): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = callback
            return try {
                @Suppress("DEPRECATION")
                startActivityForResult(params.createIntent(), REQ_FILE)
                true
            } catch (e: ActivityNotFoundException) {
                fileCallback = null
                false
            }
        }
    }

    companion object {
        private const val REQ_FILE = 42
        private const val HOUR = 60L * 60 * 1000
    }
}

object WebViewDefaults {
    private var cached: String? = null

    fun userAgent(ctx: android.content.Context): String =
        cached ?: android.webkit.WebSettings.getDefaultUserAgent(ctx).also { cached = it }

    /** UA Chrome desktop dengan versi Chrome yang sama dengan WebView di HP ini. */
    fun desktopUserAgent(base: String): String {
        val chrome = Regex("Chrome/([\\d.]+)").find(base)?.groupValues?.get(1) ?: "131.0.0.0"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome Safari/537.36"
    }
}
