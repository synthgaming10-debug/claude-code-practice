package id.ruangakun.multi

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class LicenseManager(private val ctx: Context) {

    enum class Plan { FREE, MONTHLY, LIFETIME }

    data class Status(
        val plan: Plan,
        val expiry: LocalDate?,
        val expired: Boolean,
        val tampered: Boolean,
    ) {
        /** Semua akun terbuka. Habis masa aktif / tanggal dimundurkan = kembali ke versi gratis. */
        val unlimited get() = plan != Plan.FREE && !expired && !tampered
    }

    private val prefs = ctx.getSharedPreferences("license", Context.MODE_PRIVATE)
    private val publicKey = ctx.getString(R.string.license_public_key)
    val freeLimit: Int = ctx.resources.getInteger(R.integer.free_limit)

    @SuppressLint("HardwareIds")
    val deviceCode: String = LicenseCodec.deviceCode(
        ctx.getString(R.string.device_salt),
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown",
    )

    private fun today(): LocalDate = LocalDate.now()

    /** Deteksi jam HP dimundurkan: waktu sekarang jauh di belakang waktu terakhir yang pernah tercatat. */
    private fun clockTampered(): Boolean {
        val now = System.currentTimeMillis()
        val last = prefs.getLong("last_seen", 0L)
        if (last != 0L && now + TOLERANCE_MS < last) return true
        if (now > last) prefs.edit().putLong("last_seen", now).apply()
        return false
    }

    private fun stored(): LicenseCodec.License? {
        val code = prefs.getString("code", null) ?: return null
        val r = LicenseCodec.decode(code, publicKey)
        return if (r is LicenseCodec.Result.Ok && r.license.device == deviceCode) r.license else null
    }

    fun status(): Status {
        val lic = stored() ?: return Status(Plan.FREE, null, expired = false, tampered = false)
        if (lic.lifetime) return Status(Plan.LIFETIME, null, expired = false, tampered = false)
        val today = today()
        val expiry = parse(lic.expiry)
        val tampered = clockTampered() || today.isBefore(parse(lic.issued).minusDays(1))
        return Status(Plan.MONTHLY, expiry, expired = today.isAfter(expiry), tampered = tampered)
    }

    /** @return null jika berhasil, atau id string pesan galat. */
    fun activate(code: String): Int? {
        val r = LicenseCodec.decode(code, publicKey)
        val lic = when (r) {
            LicenseCodec.Result.BadFormat -> return R.string.err_format
            LicenseCodec.Result.BadSignature -> return R.string.err_invalid
            is LicenseCodec.Result.Ok -> r.license
        }
        if (lic.device != deviceCode) return R.string.err_other_device
        val current = stored()
        if (current?.lifetime == true) return R.string.err_lifetime_active
        if (!lic.lifetime) {
            if (clockTampered()) return R.string.err_tampered
            if (today().isAfter(parse(lic.expiry))) return R.string.err_expired_code
            if (current != null && lic.expiry <= current.expiry) return R.string.err_older
        }
        prefs.edit().putString("code", code.filterNot { it.isWhitespace() }).apply()
        return null
    }

    fun formatDate(d: LocalDate): String =
        d.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("id-ID")))

    private fun parse(yyyymmdd: Int): LocalDate =
        LocalDate.of(yyyymmdd / 10000, (yyyymmdd / 100) % 100, yyyymmdd % 100)

    companion object {
        private const val TOLERANCE_MS = 12L * 60 * 60 * 1000
    }
}
