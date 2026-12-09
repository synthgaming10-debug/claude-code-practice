package id.ruangakun.multi

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.webkit.ProfileStore
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class MainActivity : Activity() {

    private enum class Tab(val label: Int) {
        ALL(R.string.tab_all), FAVORITE(R.string.tab_fav), AI(R.string.tab_ai),
        SOCIAL(R.string.tab_social), OTHER(R.string.tab_other)
    }

    internal lateinit var store: AccountStore
    lateinit var license: LicenseManager
        private set
    var status: LicenseManager.Status = LicenseManager.Status(LicenseManager.Plan.FREE, null, false, false)
        private set

    private val webViews = HashMap<String, WebView>()
    lateinit var proxy: ProxySettings
        private set
    internal val network by lazy { NetworkPanel(this) }
    private val downloads by lazy { Downloads(this) }
    private val backup by lazy { BackupPanel(this) }
    internal lateinit var lock: AppLock
        private set
    /** false selama pengaturan proxy belum diterapkan; halaman ditahan dulu supaya IP asli tidak bocor. */
    private var proxyReady = true
    private val pendingLoads = mutableListOf<() -> Unit>()
    /** Proxy lokal yang meneruskan lalu lintas WebView ke proxy pilihan (HTTP/SOCKS + login). */
    private var tunnel: ProxyTunnel? = null
    private var multiProfile = false
    /** Akun yang sedang tampil di layar browser; null = layar daftar akun. */
    private var currentId: String? = null
    /** Kembali ke Ruang Chat (bukan beranda) saat menutup akun yang dibuka dari sana. */
    private var returnToChat = false
    /** Akun yang sedang dipakai Ruang Chat: jangan ditutup otomatis. */
    internal var pinnedIds: Set<String> = emptySet()
    internal lateinit var chatRoom: ChatRoom

    private lateinit var root: FrameLayout

    // Layar daftar akun
    private lateinit var homeScreen: FrameLayout
    private lateinit var homeList: LinearLayout
    private lateinit var statusLine: TextView
    private lateinit var searchField: EditText
    private lateinit var clearButton: ImageView
    private lateinit var tabRow: LinearLayout
    private var tab = Tab.ALL
    private var query = ""

    // Layar browser
    private lateinit var browserScreen: LinearLayout
    private lateinit var barAvatar: TextView
    private lateinit var barTitle: TextView
    private lateinit var barSubtitle: TextView
    private lateinit var progress: ProgressBar
    private lateinit var webContainer: FrameLayout

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var premiumDialog: PremiumDialog? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hourlyCheck = object : Runnable {
        override fun run() {
            refreshLicense()
            handler.postDelayed(this, HOUR)
        }
    }

    private val versionName by lazy {
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AccountStore(this)
        license = LicenseManager(this)
        status = license.status()
        proxy = ProxySettings(this)
        multiProfile = previewMultiProfile ?: WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

        root = FrameLayout(this)
        homeScreen = buildHome()
        browserScreen = buildBrowser()
        root.addView(homeScreen, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(browserScreen, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        chatRoom = ChatRoom(this)
        root.addView(chatRoom.view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
        setupWindow()
        lock = AppLock(this, root)
        lock.onCreate()

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { handleBack() }
        }
        if (multiProfile && previewMultiProfile == null) cleanupPendingProfiles()
        applyProxy()
        showHome()
    }

    // ---------------------------------------------------------------- proxy & jaringan

    private fun applyProxy(onDone: (() -> Unit)? = null) {
        if (previewMultiProfile != null || !WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            if (proxy.enabled && previewMultiProfile == null) {
                Toast.makeText(this, R.string.proxy_unsupported, Toast.LENGTH_LONG).show()
            }
            proxyReady = true
            flushPendingLoads()
            onDone?.invoke()
            return
        }
        proxyReady = false
        val done = Runnable {
            proxyReady = true
            flushPendingLoads()
            onDone?.invoke()
        }
        val c = proxy.config
        val onMain = java.util.concurrent.Executor { handler.post(it) } // getMainExecutor baru ada di Android 9
        val t = if (proxy.enabled && c != null) {
            tunnel?.takeIf { it.requested == c } ?: runCatching { ProxyTunnel(c).start() }.getOrNull()
        } else null
        if (t !== tunnel) { tunnel?.stop(); tunnel = t }
        if (proxy.enabled && c != null) {
            // Tanpa jalur "direct": kalau proxy mati, halaman gagal dimuat, bukan diam-diam memakai IP asli.
            // Jika proxy lokal gagal dibuka, arahkan ke port yang pasti menolak agar tidak ada yang bocor.
            if (t == null) Toast.makeText(this, R.string.proxy_start_failed, Toast.LENGTH_LONG).show()
            val cfg = ProxyConfig.Builder().addProxyRule(t?.url ?: "http://127.0.0.1:9").build()
            ProxyController.getInstance().setProxyOverride(cfg, onMain, done)
        } else {
            ProxyController.getInstance().clearProxyOverride(onMain, done)
        }
    }

    private fun whenProxyReady(block: () -> Unit) {
        if (proxyReady) block() else pendingLoads += block
    }

    private fun flushPendingLoads() {
        val list = pendingLoads.toList()
        pendingLoads.clear()
        list.forEach { it() }
    }

    /** Dipanggil setelah pengaturan proxy disimpan/diubah: terapkan lalu muat ulang semua akun yang terbuka. */
    fun onProxyChanged() {
        renderStatusLine()
        applyProxy {
            webViews.values.forEach { it.reload() }
            val msg = if (proxy.enabled) R.string.proxy_applied_on else R.string.proxy_applied_off
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            if (currentId == null) renderHome()
        }
    }

    /** Buka ipinfo.io lewat jalur yang sama dengan akun (proxy/VPN) lalu tampilkan IP & lokasinya. */
    fun checkIp(onResult: (String) -> Unit) {
        whenProxyReady {
            val wv = WebView(this)
            var finished = false
            fun finish(text: String) {
                if (finished) return
                finished = true
                onResult(text)
                root.removeView(wv)
                wv.destroy()
            }
            wv.settings.javaScriptEnabled = true
            wv.webViewClient = object : WebViewClient() {
                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                    if (request.isForMainFrame) finish(getString(R.string.net_ip_failed, error.description))
                }
                override fun onPageFinished(view: WebView, url: String?) {
                    view.evaluateJavascript("document.body ? document.body.innerText : ''") { raw ->
                        val txt = runCatching { org.json.JSONArray("[$raw]").getString(0) }.getOrDefault("")
                        val o = runCatching { org.json.JSONObject(txt) }.getOrNull()
                        if (o == null || !o.has("ip")) {
                            finish(getString(R.string.net_ip_failed, txt.take(80)))
                        } else {
                            val place = listOf(o.optString("city"), o.optString("region"), o.optString("country"))
                                .filter { it.isNotBlank() }.joinToString(", ")
                            finish(getString(R.string.net_ip_result, o.optString("ip"), place, o.optString("org")))
                        }
                    }
                }
            }
            root.addView(wv, 0, FrameLayout.LayoutParams(1, 1))
            wv.visibility = View.INVISIBLE
            wv.loadUrl("https://ipinfo.io/json")
            handler.postDelayed({ finish(getString(R.string.net_ip_failed, "timeout")) }, 20_000)
        }
    }

    override fun onStart() {
        super.onStart()
        lock.onStart()
    }

    override fun onStop() {
        lock.onStop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        lock.onResume()
        handler.removeCallbacks(hourlyCheck)
        handler.postDelayed(hourlyCheck, HOUR)
        refreshLicense()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(hourlyCheck)
        store.save()
        if (!multiProfile) return
        for (acc in store.accounts) {
            if (!webViews.containsKey(acc.id)) continue
            runCatching { ProfileStore.getInstance().getProfile(acc.profileName)?.cookieManager?.flush() }
        }
    }

    override fun onDestroy() {
        chatRoom.stop()
        lock.onDestroy()
        webViews.values.forEach { it.destroy() }
        webViews.clear()
        tunnel?.stop()
        tunnel = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = handleBack()

    private fun handleBack() {
        val wv = currentId?.let { webViews[it] }
        when {
            lock.locked -> moveTaskToBack(true)
            chatRoom.view.visibility == View.VISIBLE -> leaveChat()
            wv != null && wv.canGoBack() -> wv.goBack()
            currentId != null -> leaveBrowser()
            query.isNotEmpty() -> searchField.setText("")
            else -> moveTaskToBack(true)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (backup.onActivityResult(requestCode, resultCode, data)) return
        if (chatRoom.onActivityResult(requestCode, resultCode, data)) return
        if (requestCode == AppLock.REQ_UNLOCK) {
            lock.onCredentialResult(resultCode == RESULT_OK)
            return
        }
        if (requestCode == REQ_FILE) {
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCallback = null
        }
    }

    private fun setupWindow() {
        // Android 15 menggambar sampai tepi layar: beri jarak untuk status bar, navigasi & keyboard.
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.setSystemBarsAppearance(
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
            root.setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        } else {
            root.fitsSystemWindows = true
        }
    }

    // ---------------------------------------------------------------- UI helpers

    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun color(id: Int) = getColor(id)

    internal fun rounded(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    internal fun ripple(content: Drawable, radius: Int): Drawable =
        RippleDrawable(ColorStateList.valueOf(0x1F0F766E), content, rounded(Color.BLACK, radius))

    internal fun text(s: CharSequence, size: Float, colorRes: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color(colorRes))
        if (bold) typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = false
    }

    internal fun icon(res: Int, tint: Int, sizeDp: Int, desc: Int?, pad: Int = 10, onClick: (() -> Unit)? = null) =
        ImageView(this).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(tint)
            setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            if (desc != null) contentDescription = getString(desc)
            if (onClick != null) {
                background = ripple(rounded(Color.TRANSPARENT, sizeDp / 2), sizeDp / 2)
                setOnClickListener { onClick() }
            }
        }

    /** Kotak huruf awal berwarna sebagai pengganti logo. */
    internal fun avatar(label: String, tint: Int, sizeDp: Int, soft: Boolean) = TextView(this).apply {
        text = label.trim().firstOrNull()?.uppercase() ?: "?"
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = sizeDp * 0.42f
        includeFontPadding = false
        if (soft) {
            setTextColor(tint)
            background = rounded((tint and 0x00FFFFFF) or 0x1F000000, sizeDp / 3)
        } else {
            setTextColor(Color.WHITE)
            background = rounded(tint, sizeDp / 3)
        }
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    internal fun gradient(radius: Int) = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(color(R.color.accent), color(R.color.accent_2))
    ).apply { cornerRadius = dp(radius).toFloat() }

    fun primaryButton(label: String) = TextView(this).apply {
        text = label
        setTextColor(color(R.color.on_accent))
        typeface = Typeface.DEFAULT_BOLD
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(dp(22), dp(13), dp(22), dp(13))
        background = ripple(gradient(24), 24)
        isClickable = true
        isFocusable = true
    }

    private fun groupColor(key: String): Int =
        AccountStore.PALETTE[(key.hashCode() and 0x7FFFFFFF) % AccountStore.PALETTE.size]

    // ---------------------------------------------------------------- layar daftar akun

    private fun buildHome(): FrameLayout {
        // Fokus awal di layar, bukan di kotak pencarian (agar keyboard tidak langsung muncul).
        val screen = FrameLayout(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFocusableInTouchMode = true
            descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(96))
        }

        // Header: logo, nama, slogan, status lisensi
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(16))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_fg)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(color(R.color.accent_soft), 18)
            clipToOutline = true
        }, LinearLayout.LayoutParams(dp(60), dp(60)))
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        titles.addView(text(getString(R.string.brand), 24f, R.color.text, bold = true))
        titles.addView(text(getString(R.string.tagline), 14f, R.color.accent).apply { setPadding(0, dp(5), 0, 0) })
        statusLine = text("", 12f, R.color.text_muted).apply {
            setPadding(0, dp(5), 0, 0)
            setOnClickListener { showPremium(null) }
        }
        titles.addView(statusLine)
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        col.addView(header)

        // Kotak pencarian
        val search = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = rounded(color(R.color.surface), 16, color(R.color.stroke))
            elevation = dp(1).toFloat()
        }
        search.addView(icon(R.drawable.ic_menu, color(R.color.accent), 48, R.string.menu_desc, 12) { showAppMenu() })
        searchField = EditText(this).apply {
            hint = getString(R.string.search_hint)
            background = null
            textSize = 16f
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_muted))
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(4), dp(8), dp(4), dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString() ?: ""
                    clearButton.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                    renderHome()
                }
            })
            setOnEditorActionListener { v, _, _ -> hideKeyboard(v); true }
        }
        search.addView(searchField, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        clearButton = icon(R.drawable.ic_close, color(R.color.text_muted), 44, R.string.clear_desc, 12) {
            searchField.setText("")
        }.apply { visibility = View.GONE }
        search.addView(clearButton)
        search.addView(icon(R.drawable.ic_search, color(R.color.accent), 44, null, 11))
        col.addView(search)

        // Tab kategori
        tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, dp(6))
        }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow)
        })

        homeList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(homeList)

        scroll.addView(col)
        screen.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // Tombol tambah melayang
        val fab = TextView(this).apply {
            text = getString(R.string.fab_add)
            setTextColor(color(R.color.on_accent))
            typeface = Typeface.DEFAULT_BOLD
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            val plus = getDrawable(R.drawable.ic_add)!!.mutate().apply { setTint(Color.WHITE) }
            plus.setBounds(0, 0, dp(22), dp(22))
            setCompoundDrawablesRelative(plus, null, null, null)
            compoundDrawablePadding = dp(8)
            setPadding(dp(18), dp(14), dp(22), dp(14))
            background = ripple(gradient(28), 28)
            elevation = dp(6).toFloat()
            setOnClickListener { requestAddAccount(null) }
        }
        screen.addView(fab, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(18), dp(18))
        })
        return screen
    }

    private fun renderTabs() {
        tabRow.removeAllViews()
        for (t in Tab.values()) {
            val selected = t == tab
            tabRow.addView(text(getString(t.label), 15f, if (selected) R.color.on_accent else R.color.text_muted, bold = selected).apply {
                gravity = Gravity.CENTER
                setPadding(dp(18), dp(10), dp(18), dp(10))
                background = if (selected) gradient(22) else ripple(rounded(Color.TRANSPARENT, 22), 22)
                setOnClickListener { tab = t; renderHome() }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(6) })
        }
    }

    private fun renderStatusLine() {
        val s = status
        val (txt, col) = when {
            s.tampered -> getString(R.string.status_tampered) to R.color.warning
            s.expired -> getString(R.string.status_expired) to R.color.warning
            s.plan == LicenseManager.Plan.LIFETIME -> getString(R.string.status_lifetime) to R.color.accent
            s.plan == LicenseManager.Plan.MONTHLY ->
                getString(R.string.status_monthly, license.formatDate(s.expiry!!)) to R.color.accent
            else -> getString(R.string.status_free, minOf(store.accounts.size, license.freeLimit), license.freeLimit) to
                R.color.text_muted
        }
        val proxyTag = if (proxy.enabled) " · " + getString(R.string.status_proxy) else ""
        statusLine.text = (if (versionName.isEmpty()) txt else "$txt · v$versionName") + proxyTag
        statusLine.setTextColor(color(col))
    }

    private fun matchesTab(acc: Account) = when (tab) {
        Tab.ALL -> true
        Tab.FAVORITE -> acc.favorite
        Tab.AI -> Sites.category(acc.homeUrl) == Sites.Category.AI
        Tab.SOCIAL -> Sites.category(acc.homeUrl) == Sites.Category.SOCIAL
        Tab.OTHER -> Sites.category(acc.homeUrl) == Sites.Category.OTHER
    }

    private fun renderHome() {
        renderStatusLine()
        renderTabs()
        homeList.removeAllViews()

        if (!multiProfile) {
            homeList.addView(notice("⚠️", getString(R.string.webview_title), getString(R.string.webview_text), false) {
                openExternal("market://details?id=com.google.android.webview")
            })
        } else if (status.tampered) {
            homeList.addView(notice("⏰", getString(R.string.notice_tampered_title), getString(R.string.p_sub_tampered), true) {
                showPremium(null)
            })
        } else if (status.expired) {
            homeList.addView(notice("⏳", getString(R.string.notice_expired_title),
                getString(R.string.notice_expired_text, license.freeLimit), true) { showPremium(null) })
        }

        if (query.isBlank()) {
            homeList.addView(notice("💬", getString(R.string.chat_card_title), getString(R.string.chat_card_text), false) {
                showChat()
            })
        }
        if (store.accounts.isEmpty()) {
            homeList.addView(emptyCard())
            return
        }
        val q = query.trim().lowercase()
        val filtered = store.accounts.filter { acc ->
            matchesTab(acc) && (q.isEmpty() || acc.name.lowercase().contains(q) ||
                Sites.title(acc.homeUrl).lowercase().contains(q))
        }
        if (filtered.isEmpty()) {
            homeList.addView(text(getString(if (tab == Tab.FAVORITE && q.isEmpty()) R.string.no_results_fav else R.string.no_results),
                14f, R.color.text_muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(40), dp(24), dp(40))
                setLineSpacing(0f, 1.3f)
            })
            return
        }
        for ((key, list) in filtered.groupBy { Sites.key(it.homeUrl) }) {
            homeList.addView(groupCard(key, list.sortedByDescending { it.favorite }, forceOpen = q.isNotEmpty()))
        }
        homeList.addView(text(getString(R.string.disclaimer), 11f, R.color.text_muted).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), 0)
        })
    }

    private fun notice(emoji: String, title: String, body: String, warning: Boolean, onClick: () -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = ripple(rounded(color(if (warning) R.color.warning_soft else R.color.surface), 16,
                color(if (warning) R.color.star else R.color.stroke)), 16)
            addView(text(emoji, 22f, R.color.text).apply { setPadding(0, 0, dp(12), 0) })
            val c = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            c.addView(text(title, 15f, if (warning) R.color.warning else R.color.text, bold = true))
            c.addView(text(body, 13f, R.color.text_muted).apply { setPadding(0, dp(4), 0, 0); setLineSpacing(0f, 1.2f) })
            addView(c, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        }

    private fun emptyCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24), dp(32), dp(24), dp(28))
        background = rounded(color(R.color.surface), 20, color(R.color.stroke))
        addView(text("👋", 40f, R.color.text))
        addView(text(getString(R.string.empty_title), 19f, R.color.text, bold = true).apply { setPadding(0, dp(14), 0, dp(8)) })
        addView(text(getString(R.string.empty_text), 14f, R.color.text_muted).apply {
            gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f)
        })
        addView(primaryButton(getString(R.string.add_account_btn)).apply { setOnClickListener { requestAddAccount(null) } },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(20) })
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
    }

    private fun groupCard(key: String, list: List<Account>, forceOpen: Boolean): View {
        val first = list.first()
        val site = Sites.find(first.homeUrl)
        val title = site?.label ?: key
        val collapsed = !forceOpen && key in store.collapsedGroups

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(if (collapsed) 12 else 8))
            background = rounded(color(R.color.surface), 22, color(R.color.stroke))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), 0, dp(2))
            background = ripple(rounded(Color.TRANSPARENT, 14), 14)
            contentDescription = getString(R.string.collapse_desc)
            setOnClickListener {
                store.collapsedGroups = store.collapsedGroups.let { if (key in it) it - key else it + key }
                renderHome()
            }
        }
        header.addView(avatar(title, groupColor(key), 44, soft = true))
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
        names.addView(text(title, 17f, R.color.text, bold = true).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END })
        names.addView(text(getString(R.string.group_count, list.size), 13f, R.color.text_muted).apply { setPadding(0, dp(4), 0, 0) })
        header.addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            imageTintList = ColorStateList.valueOf(color(R.color.accent))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = ripple(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color(R.color.accent_soft))
            }, 20)
            contentDescription = getString(R.string.add_to_group_desc, title)
            setOnClickListener { requestAddAccount(first.homeUrl, site?.desktop ?: first.desktop) }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        header.addView(icon(if (collapsed) R.drawable.ic_expand_more else R.drawable.ic_expand_less,
            color(R.color.text_muted), 40, null, 8))
        card.addView(header)

        if (!collapsed) {
            for (pair in list.chunked(2)) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(8), 0, 0)
                }
                pair.forEachIndexed { i, acc ->
                    row.addView(accountCard(acc), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                        if (i == 0) marginEnd = dp(4) else marginStart = dp(4)
                    })
                }
                if (pair.size == 1) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f).apply { marginStart = dp(4) })
                }
                card.addView(row)
            }
        }
        return card
    }

    private fun accountCard(acc: Account): View {
        val locked = isLocked(acc)
        val alive = webViews.containsKey(acc.id)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(10), dp(12))
            background = ripple(rounded(color(R.color.bg), 18), 18)
            setOnClickListener { openAccount(acc) }
            setOnLongClickListener { showAccountMenu(acc); true }
        }
        // Baris atas: avatar + bintang favorit; nama & status di bawahnya memakai lebar penuh kartu.
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(avatar(acc.name, if (locked) color(R.color.text_muted) else acc.color, 36, soft = false))
        top.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        top.addView(icon(if (acc.favorite) R.drawable.ic_star else R.drawable.ic_star_border,
            color(if (acc.favorite) R.color.star else R.color.text_muted), 36, R.string.fav_desc, 7) {
            acc.favorite = !acc.favorite
            store.save()
            renderHome()
        })
        card.addView(top)
        card.addView(text(acc.name, 15f, R.color.text, bold = true).apply {
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(2), dp(10), 0, 0)
            setLineSpacing(0f, 1.1f)
        })
        val (sub, subColor) = when {
            locked -> getString(R.string.state_locked) to R.color.text_muted
            alive -> getString(R.string.state_open) to R.color.success
            acc.lastOpened == 0L -> getString(R.string.state_never) to R.color.text_muted
            else -> getString(R.string.state_opened, sinceText(acc.lastOpened)) to R.color.text_muted
        }
        card.addView(text(sub, 12f, subColor).apply {
            setSingleLine(); ellipsize = TextUtils.TruncateAt.END; setPadding(dp(2), dp(5), 0, 0)
        })

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        val open = TextView(this).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = if (locked) 13f else 14f
            letterSpacing = if (locked) 0f else 0.06f
            setSingleLine()
            if (locked) {
                text = getString(R.string.locked_btn)
                setTextColor(color(R.color.text_muted))
                val lock = getDrawable(R.drawable.ic_lock)!!.mutate().apply { setTint(color(R.color.text_muted)) }
                lock.setBounds(0, 0, dp(16), dp(16))
                setCompoundDrawablesRelative(lock, null, null, null)
                compoundDrawablePadding = dp(6)
                background = ripple(rounded(color(R.color.locked), 22), 22)
            } else {
                text = getString(R.string.open)
                setTextColor(color(R.color.on_accent))
                background = ripple(gradient(22), 22)
            }
            setOnClickListener { openAccount(acc) }
        }
        bottom.addView(open, LinearLayout.LayoutParams(0, dp(42), 1f))
        bottom.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_more)
            imageTintList = ColorStateList.valueOf(color(R.color.text))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = ripple(rounded(color(R.color.surface), 14, color(R.color.stroke)), 14)
            contentDescription = getString(R.string.more_desc)
            setOnClickListener { showAccountMenu(acc) }
        }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(8) })
        card.addView(bottom)
        return card
    }

    /** "baru saja", "5 menit lalu", "kemarin", … selalu dalam bahasa Indonesia. */
    private fun sinceText(t: Long): String {
        val min = (System.currentTimeMillis() - t).coerceAtLeast(0) / 60_000
        return when {
            min < 1 -> "baru saja"
            min < 60 -> "$min menit lalu"
            min < 24 * 60 -> "${min / 60} jam lalu"
            min < 48 * 60 -> "kemarin"
            min < 30L * 24 * 60 -> "${min / (24 * 60)} hari lalu"
            else -> "${min / (30L * 24 * 60)} bulan lalu"
        }
    }

    private fun showHome() {
        currentId = null
        returnToChat = false
        chatRoom.view.visibility = View.GONE
        browserScreen.visibility = View.GONE
        homeScreen.visibility = View.VISIBLE
        root.setBackgroundColor(color(R.color.bg))
        renderHome()
        homeScreen.requestFocus()
    }

    private fun showAppMenu() {
        val items = mutableListOf<Pair<String, () -> Unit>>(
            getString(R.string.menu_chat) to { showChat() },
            getString(R.string.menu_premium) to { showPremium(null) },
            getString(R.string.menu_proxy) to { network.showProxyDialog() },
        )
        if (proxy.config != null) {
            items += getString(if (proxy.enabled) R.string.menu_proxy_on else R.string.menu_proxy_off) to {
                proxy.enabled = !proxy.enabled
                onProxyChanged()
            }
        }
        items += listOf(
            getString(R.string.menu_vpn) to { network.showVpnDialog() },
            getString(R.string.menu_backup) to { backup.showMenu() },
            getString(R.string.menu_copy_device) to { copy(license.deviceCode) },
            getString(R.string.menu_about) to {
                AlertDialog.Builder(this)
                    .setTitle(R.string.app_name)
                    .setMessage(getString(R.string.about_text, versionName, getString(R.string.disclaimer)))
                    .setPositiveButton(R.string.close, null)
                    .show()
                Unit
            },
        )
        AlertDialog.Builder(this)
            .setItems(items.map { it.first }.toTypedArray()) { _, w -> items[w].second() }
            .show()
    }

    private fun hideKeyboard(v: View) {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)
        v.clearFocus()
    }

    // ---------------------------------------------------------------- layar browser

    private fun buildBrowser(): LinearLayout {
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.surface))
            visibility = View.GONE
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        bar.addView(icon(R.drawable.ic_back, color(R.color.text), 44, R.string.back_desc, 10) { leaveBrowser() })
        val who = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(8), dp(4))
            background = ripple(rounded(Color.TRANSPARENT, 12), 12)
            setOnClickListener { showSwitcher() }
        }
        barAvatar = avatar("?", color(R.color.accent), 34, soft = false)
        who.addView(barAvatar)
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        barTitle = text("", 15f, R.color.text, bold = true).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
        barSubtitle = text("", 12f, R.color.text_muted).apply {
            setSingleLine(); ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(3), 0, 0)
        }
        names.addView(barTitle)
        names.addView(barSubtitle)
        who.addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(who, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(icon(R.drawable.ic_swap, color(R.color.text), 44, R.string.switch_desc, 10) { showSwitcher() })
        bar.addView(icon(R.drawable.ic_home, color(R.color.text), 44, R.string.home_desc, 10) { goHome() })
        bar.addView(icon(R.drawable.ic_reload, color(R.color.text), 44, R.string.reload_desc, 10) {
            currentId?.let { webViews[it] }?.reload()
        })
        screen.addView(bar)
        screen.addView(View(this).apply { setBackgroundColor(color(R.color.stroke)) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(color(R.color.accent))
            progressBackgroundTintList = ColorStateList.valueOf(color(R.color.surface))
            visibility = View.INVISIBLE
        }
        screen.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, dp(3)))
        webContainer = FrameLayout(this)
        screen.addView(webContainer, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        return screen
    }

    private fun updateBar(acc: Account) {
        barAvatar.text = acc.name.trim().firstOrNull()?.uppercase() ?: "?"
        barAvatar.background = rounded(acc.color, 11)
        barTitle.text = acc.name
        barSubtitle.text = Sites.title(acc.homeUrl)
    }

    private fun showSwitcher() {
        val list = store.accounts.filter { !isLocked(it) }
            .sortedWith(compareByDescending<Account> { it.favorite }.thenByDescending { it.lastOpened })
        val labels = list.map {
            (if (it.id == currentId) "✓ " else if (it.favorite) "★ " else "") + it.name + "  ·  " + Sites.title(it.homeUrl)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.switch_title)
            .setItems(labels.toTypedArray()) { _, w -> openAccount(list[w]) }
            .show()
    }

    // ---------------------------------------------------------------- akun

    internal val isMultiProfile get() = multiProfile

    internal fun reloadAccount(id: String) { webViews[id]?.reload() }

    /** Akun baru dari file cadangan; null jika batas akun gratis sudah tercapai. */
    internal fun addAccountFromBackup(name: String, url: String, desktop: Boolean, color: Int): Account? {
        if (!status.unlimited && store.accounts.size >= license.freeLimit) return null
        return store.add(name.ifBlank { Sites.title(url) }, url, desktop).also { if (color != 0) it.color = color; store.save() }
    }

    internal fun onAccountsRestored() { if (currentId == null) renderHome() }

    internal fun isLocked(acc: Account): Boolean =
        !status.unlimited && store.accounts.indexOf(acc) >= license.freeLimit

    /** Hitung ulang status lisensi; tutup WebView akun yang kini terkunci. */
    fun refreshLicense() {
        status = license.status()
        for (acc in store.accounts) if (isLocked(acc)) destroyWebView(acc)
        val current = store.find(currentId)
        if (currentId != null && (current == null || isLocked(current))) showHome()
        else if (currentId == null) renderHome()
        premiumDialog?.takeIf { it.isShowing }?.refresh()
    }

    private fun openAccount(acc: Account) {
        if (!multiProfile) {
            AlertDialog.Builder(this)
                .setTitle(R.string.webview_title)
                .setMessage(R.string.webview_text)
                .setPositiveButton(R.string.webview_btn) { _, _ -> openExternal("market://details?id=com.google.android.webview") }
                .setNegativeButton(R.string.close, null)
                .show()
            return
        }
        if (isLocked(acc)) {
            showPremium(getString(R.string.free_locked, license.freeLimit, acc.name))
            return
        }
        hideKeyboard(searchField)
        acc.lastOpened = System.currentTimeMillis()
        store.activeId = acc.id
        val wv = webViews[acc.id] ?: createWebView(acc)
        webViews.values.forEach { it.visibility = if (it === wv) View.VISIBLE else View.GONE }
        wv.isFocusable = true
        wv.isFocusableInTouchMode = true
        currentId = acc.id
        updateBar(acc)
        progress.visibility = if (wv.progress in 1..99) View.VISIBLE else View.INVISIBLE
        homeScreen.visibility = View.GONE
        chatRoom.view.visibility = View.GONE
        browserScreen.visibility = View.VISIBLE
        root.setBackgroundColor(color(R.color.surface))
    }

    // ---------------------------------------------------------------- Ruang Chat

    fun showChat() {
        currentId = null
        returnToChat = false
        hideKeyboard(searchField)
        homeScreen.visibility = View.GONE
        // Halaman akun peserta tetap "tampil" di balik Ruang Chat (tertutup, tidak bisa disentuh)
        // agar situs tidak menunda pengiriman dan animasi seperti saat halaman disembunyikan.
        browserScreen.visibility = View.VISIBLE
        for (id in pinnedIds) webViews[id]?.let { keepAlive(it) }
        chatRoom.view.visibility = View.VISIBLE
        root.setBackgroundColor(color(R.color.surface))
        chatRoom.render()
    }

    fun leaveChat() {
        hideKeyboard(chatRoom.view)
        showHome()
    }

    fun openAccountFromChat(acc: Account) {
        openAccount(acc)
        if (currentId == acc.id) returnToChat = true
    }

    private fun leaveBrowser() = if (returnToChat) showChat() else showHome()

    /** WebView akun untuk Ruang Chat; dibuat di latar jika belum terbuka. */
    internal fun chatWebView(acc: Account): WebView? {
        if (!multiProfile || isLocked(acc) || store.find(acc.id) == null) return null
        val wv = webViews[acc.id] ?: createWebView(acc)
        if (currentId == null) keepAlive(wv)
        return wv
    }

    private fun keepAlive(wv: WebView) {
        wv.visibility = View.VISIBLE
        // Jangan sampai halaman di latar merebut keyboard dari kolom Ruang Chat.
        wv.isFocusable = false
        wv.isFocusableInTouchMode = false
        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
    }

    internal fun liveWebView(id: String): WebView? = webViews[id]

    private fun goHome() {
        val acc = store.find(currentId) ?: return
        webViews[acc.id]?.loadUrl(acc.homeUrl)
    }

    private fun createWebView(acc: Account): WebView {
        // Batasi jumlah akun yang tetap hidup di latar agar HP tidak kehabisan memori.
        while (webViews.size >= MAX_ALIVE) {
            val oldest = store.accounts.filter { it.id in webViews && it.id != acc.id && it.id !in pinnedIds }
                .minByOrNull { it.lastOpened } ?: break
            destroyWebView(oldest)
        }
        ProfileStore.getInstance().getOrCreateProfile(acc.profileName)
        val wv = WebView(this)
        WebViewCompat.setProfile(wv, acc.profileName) // harus dipanggil sebelum WebView dipakai

        applySettings(wv, acc.desktop)
        ProfileStore.getInstance().getProfile(acc.profileName)?.cookieManager?.apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(wv, true)
        }
        wv.setBackgroundColor(Color.WHITE)
        wv.webViewClient = Client(acc)
        wv.webChromeClient = Chrome(acc)
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            download(acc, wv, url, userAgent, contentDisposition, mimeType)
        }
        wv.addJavascriptInterface(downloads.bridge, Downloads.BRIDGE)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching { WebViewCompat.addDocumentStartJavaScript(wv, Downloads.NAME_HOOK, setOf("*")) }
        }
        // Tahan gambar → simpan. Banyak situs AI menampilkan hasil gambar tanpa tombol unduh.
        wv.setOnLongClickListener {
            val r = wv.hitTestResult
            if (r.type != WebView.HitTestResult.IMAGE_TYPE && r.type != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                return@setOnLongClickListener false
            }
            val ask = { src: String ->
                AlertDialog.Builder(this)
                    .setItems(arrayOf(getString(R.string.image_save), getString(R.string.image_copy_link))) { _, w ->
                        if (w == 0) download(acc, wv, src, wv.settings.userAgentString, null, null)
                        else copy(src)
                    }
                    .show()
                Unit
            }
            if (r.type == WebView.HitTestResult.IMAGE_TYPE) r.extra?.let(ask)
            else wv.requestImageRef(Handler(Looper.getMainLooper()) { m ->
                (m.data.getString("src") ?: r.extra)?.let(ask); true
            }.obtainMessage())
            true
        }
        webContainer.addView(wv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        webViews[acc.id] = wv
        whenProxyReady { if (webViews[acc.id] === wv) wv.loadUrl(acc.lastUrl ?: acc.homeUrl) }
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
        webContainer.removeView(wv)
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

    /** Selesai mengubah akun: segarkan layar yang sedang tampil. */
    private fun afterAccountChange(acc: Account?) {
        if (currentId == null) renderHome() else store.find(currentId)?.let { updateBar(it) }
        if (acc != null && acc.id == currentId) updateBar(acc)
    }

    // ---------------------------------------------------------------- dialog akun

    private fun requestAddAccount(presetUrl: String?, presetDesktop: Boolean = false) {
        if (!status.unlimited && store.accounts.size >= license.freeLimit) {
            showPremium(getString(R.string.free_limit, license.freeLimit))
            return
        }
        showSiteDialog(
            title = getString(R.string.add_title),
            askName = true,
            initialUrl = presetUrl,
            initialDesktop = presetDesktop,
            okLabel = getString(R.string.add_ok),
        ) { name, url, desktop ->
            val acc = store.add(name, url, desktop)
            openAccount(acc)
        }
    }

    private fun autoName(url: String): String {
        val key = Sites.key(url)
        val n = store.accounts.count { Sites.key(it.homeUrl) == key } + 1
        return "${Sites.title(url)} $n"
    }

    /** Dialog nama + pilihan situs (preset atau URL sendiri). */
    private fun showSiteDialog(
        title: String,
        askName: Boolean,
        initialUrl: String?,
        initialDesktop: Boolean,
        okLabel: String,
        onOk: (name: String, url: String, desktop: Boolean) -> Unit,
    ) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val labels = Sites.presets.map { it.label } + getString(R.string.site_custom)
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        val urlField = EditText(this).apply {
            hint = "contoh: instagram.com"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            visibility = View.GONE
        }
        var lastAuto = autoName(initialUrl ?: Sites.presets[0].url)
        val nameField = EditText(this).apply {
            setText(lastAuto)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSelectAllOnFocus(true)
        }
        box.addView(label(R.string.field_site))
        box.addView(spinner)
        box.addView(urlField)
        if (askName) {
            box.addView(label(R.string.field_name))
            box.addView(nameField)
        }
        val presetIndex = Sites.presets.indexOfFirst { initialUrl != null && it.key == Sites.key(initialUrl) }
        when {
            initialUrl == null -> spinner.setSelection(0)
            presetIndex >= 0 -> spinner.setSelection(presetIndex)
            else -> { spinner.setSelection(labels.size - 1); urlField.setText(initialUrl) }
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val preset = Sites.presets.getOrNull(pos)
                urlField.visibility = if (preset == null) View.VISIBLE else View.GONE
                // Nama otomatis ikut berganti selama belum diubah pengguna.
                if (preset != null && nameField.text.toString() == lastAuto) {
                    lastAuto = autoName(preset.url)
                    nameField.setText(lastAuto)
                }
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
                val preset = Sites.presets.getOrNull(spinner.selectedItemPosition)
                val url = preset?.url ?: Sites.normalize(urlField.text.toString())
                if (url == null) {
                    urlField.error = getString(R.string.err_url)
                    return@setOnClickListener
                }
                val name = nameField.text.toString().trim().ifEmpty { autoName(url) }
                val desktop = preset?.desktop ?: if (initialUrl != null && Sites.key(initialUrl) == Sites.key(url)) initialDesktop else false
                onOk(name, url, desktop)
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
        val items = mutableListOf(
            getString(if (acc.favorite) R.string.menu_fav_off else R.string.menu_fav_on) to {
                acc.favorite = !acc.favorite; store.save(); afterAccountChange(acc)
            },
            getString(R.string.menu_rename) to { rename(acc) },
            getString(R.string.menu_site) to { changeSite(acc) },
            getString(R.string.menu_color) to { changeColor(acc) },
            getString(if (acc.desktop) R.string.menu_desktop_off else R.string.menu_desktop_on) to {
                acc.desktop = !acc.desktop
                store.save()
                webViews[acc.id]?.let { applySettings(it, acc.desktop); it.reload() }
            },
        )
        if (multiProfile) {
            items += getString(R.string.menu_backup_one) to { backup.export(listOf(acc)) }
            items += getString(R.string.menu_restore_one) to { backup.pickImport(acc) }
            items += getString(R.string.menu_logout) to { confirmLogout(acc) }
            items += getString(R.string.menu_delete) to { confirmDelete(acc) }
        }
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
                field.text.toString().trim().takeIf { it.isNotEmpty() }?.let {
                    acc.name = it; store.save(); afterAccountChange(acc)
                }
            }
            .show()
        field.requestFocus()
    }

    private fun changeSite(acc: Account) {
        showSiteDialog(getString(R.string.site_title), false, acc.homeUrl, acc.desktop, getString(R.string.save)) { _, url, desktop ->
            acc.homeUrl = url
            acc.lastUrl = null
            acc.desktop = desktop
            store.save()
            webViews[acc.id]?.let { applySettings(it, desktop); it.loadUrl(url) }
            afterAccountChange(acc)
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
                    if (c == acc.color) setStroke(dp(3), color(R.color.text))
                }
                setOnClickListener { acc.color = c; store.save(); afterAccountChange(acc); dialog.dismiss() }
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
                val wasCurrent = acc.id == currentId
                destroyWebView(acc)
                acc.generation++
                acc.lastUrl = null
                store.save()
                deleteProfile(old)
                if (wasCurrent) openAccount(acc) else renderHome()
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
                if (currentId == acc.id) showHome()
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

    private fun download(acc: Account, wv: WebView, url: String, ua: String, disposition: String?, mime: String?) {
        val t = tunnel
        when {
            url.startsWith("blob:") -> return downloads.saveBlob(wv, url, mime)
            url.startsWith("data:") -> return downloads.saveDataUrl(url, mime)
            !url.startsWith("http") -> {
                Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
                return
            }
            // DownloadManager tidak memakai proxy aplikasi; saat proxy aktif unduh sendiri lewat proxy.
            proxy.enabled && t != null -> return downloads.saveHttpViaProxy(url, ua, disposition, mime,
                ProfileStore.getInstance().getProfile(acc.profileName)?.cookieManager?.getCookie(url), t.port)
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
            if (acc.id == currentId) progress.visibility = View.VISIBLE
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (acc.id == currentId) progress.visibility = View.INVISIBLE
            if (url != null && url.startsWith("http")) acc.lastUrl = url
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Mesin halaman berhenti: buang WebView ini dan buat ulang, jangan biarkan aplikasi tertutup.
            if (webViews[acc.id] === view) {
                destroyWebView(acc)
                if (acc.id == currentId) openAccount(acc)
            }
            return true
        }
    }

    private inner class Chrome(private val acc: Account) : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (acc.id != currentId) return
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
        /** Jumlah akun yang tetap terbuka di latar; yang paling lama tidak dipakai ditutup. */
        private const val MAX_ALIVE = 5

        /** Hanya untuk pratinjau/uji tampilan: lewati pemeriksaan fitur WebView. */
        @JvmStatic
        var previewMultiProfile: Boolean? = null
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
