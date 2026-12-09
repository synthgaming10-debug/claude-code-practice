package id.ruangakun.multi

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Kunci aplikasi dengan sidik jari, wajah, atau PIN/pola layar HP.
 * Terkunci saat aplikasi dibuka dan setelah lebih dari [GRACE_MS] di latar.
 */
class AppLock(private val act: MainActivity, private val root: FrameLayout) {

    private val prefs = act.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private var overlay: View? = null
    private var stoppedAt = 0L
    private var authenticating = false
    private var autoPrompted = false
    private var cancel: CancellationSignal? = null

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        private set(v) { prefs.edit().putBoolean("enabled", v).apply() }

    val locked get() = overlay != null

    private val keyguard get() = act.getSystemService(KeyguardManager::class.java)

    /** HP punya kunci layar (PIN/pola/sandi). Tanpa itu kunci aplikasi tidak bisa dipakai. */
    fun deviceSecure() = keyguard?.isDeviceSecure == true

    fun toggle(on: Boolean) {
        if (on && !deviceSecure()) {
            Toast.makeText(act, R.string.lock_need_screen_lock, Toast.LENGTH_LONG).show()
            return
        }
        enabled = on
        Toast.makeText(act, if (on) R.string.lock_on else R.string.lock_off, Toast.LENGTH_SHORT).show()
    }

    fun onCreate() { if (enabled) show() }

    fun onStop() { if (!authenticating) stoppedAt = System.currentTimeMillis() }

    fun onStart() {
        if (!enabled || locked || authenticating) return
        if (stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > GRACE_MS) show()
    }

    fun onResume() {
        if (!locked || authenticating || autoPrompted) return
        autoPrompted = true
        // Tunggu jendela siap; dialog sistem gagal muncul jika dipanggil terlalu awal.
        root.postDelayed({ if (locked && !authenticating) prompt() }, 250)
    }

    private fun show() {
        if (overlay != null) return
        autoPrompted = false
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(act.color(R.color.bg))
            isClickable = true
            isFocusable = true
            setPadding(act.dp(32), act.dp(32), act.dp(32), act.dp(32))
        }
        box.addView(act.icon(R.drawable.ic_lock, act.color(R.color.on_accent), 72, null, 18).apply {
            background = act.gradient(24)
        })
        box.addView(act.text(act.getString(R.string.lock_title), 20f, R.color.text, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(0, act.dp(20), 0, act.dp(8))
        })
        box.addView(act.text(act.getString(R.string.lock_text), 14f, R.color.text_muted).apply {
            gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f)
        })
        box.addView(act.primaryButton(act.getString(R.string.lock_unlock)).apply { setOnClickListener { prompt() } },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = act.dp(24) })
        root.addView(box, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        overlay = box
    }

    private fun unlock() {
        authenticating = false
        overlay?.let { root.removeView(it) }
        overlay = null
        stoppedAt = 0L
    }

    fun prompt() {
        if (!locked || authenticating) return
        if (!deviceSecure()) {
            // Kunci layar HP dimatikan: kunci aplikasi tidak bisa diverifikasi, jadi ikut dimatikan.
            enabled = false
            unlock()
            Toast.makeText(act, R.string.lock_disabled_no_screen_lock, Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT < 28) return confirmCredential()
        authenticating = true
        val b = BiometricPrompt.Builder(act)
            .setTitle(act.getString(R.string.lock_prompt_title))
            .setSubtitle(act.getString(R.string.app_name))
        when {
            Build.VERSION.SDK_INT >= 30 -> b.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            Build.VERSION.SDK_INT == 29 -> @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
            else -> b.setNegativeButton(act.getString(R.string.lock_use_pin), act.mainExecutor) { _, _ ->
                authenticating = false
                confirmCredential()
            }
        }
        val signal = CancellationSignal().also { cancel = it }
        runCatching {
            b.build().authenticate(signal, act.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = unlock()
                override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                    authenticating = false
                    // Android 9 tanpa sidik jari terdaftar: langsung pakai PIN.
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS || code == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                        code == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE) confirmCredential()
                }
            })
        }.onFailure { authenticating = false; confirmCredential() }
    }

    @Suppress("DEPRECATION")
    private fun confirmCredential() {
        val intent = keyguard?.createConfirmDeviceCredentialIntent(act.getString(R.string.lock_prompt_title), act.getString(R.string.app_name))
        if (intent == null) { unlock(); return }
        authenticating = true
        act.startActivityForResult(intent, REQ_UNLOCK)
    }

    /** Hasil layar PIN/pola sistem (Android 8, atau tombol "Pakai PIN" di Android 9). */
    fun onCredentialResult(ok: Boolean) {
        authenticating = false
        if (ok) unlock()
    }

    fun onDestroy() { cancel?.cancel() }

    companion object {
        const val REQ_UNLOCK = 44
        private const val GRACE_MS = 60_000L
    }
}
