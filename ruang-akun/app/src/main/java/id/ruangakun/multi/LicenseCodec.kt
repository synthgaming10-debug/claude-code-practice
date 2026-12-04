package id.ruangakun.multi

import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Format kode lisensi:  RA1-<payload base64url>.<tanda tangan base64url>
 * payload = "1|<kode perangkat>|<M atau L>|<terbit yyyyMMdd>|<berakhir yyyyMMdd, 0 untuk lifetime>"
 * Tanda tangan ECDSA P-256 + SHA-256, 64 byte (r||s), dibuat oleh tools/generator-lisensi.html.
 * Aplikasi hanya menyimpan kunci publik, jadi kode tidak bisa dipalsukan dari isi APK.
 */
object LicenseCodec {
    const val PREFIX = "RA1-"

    data class License(val device: String, val lifetime: Boolean, val issued: Int, val expiry: Int)

    sealed class Result {
        data class Ok(val license: License) : Result()
        object BadFormat : Result()
        object BadSignature : Result()
    }

    fun decode(raw: String, publicKeyB64: String): Result {
        val code = raw.filterNot { it.isWhitespace() }
        if (!code.startsWith(PREFIX, ignoreCase = true)) return Result.BadFormat
        val parts = code.substring(PREFIX.length).split('.')
        if (parts.size != 2) return Result.BadFormat
        val payloadBytes: ByteArray
        val sig: ByteArray
        try {
            val dec = Base64.getUrlDecoder()
            payloadBytes = dec.decode(parts[0])
            sig = dec.decode(parts[1])
        } catch (e: IllegalArgumentException) {
            return Result.BadFormat
        }
        if (sig.size != 64) return Result.BadFormat
        val fields = String(payloadBytes, Charsets.UTF_8).split('|')
        if (fields.size != 5 || fields[0] != "1") return Result.BadFormat
        val plan = fields[2]
        val issued = fields[3].toIntOrNull()
        val expiry = fields[4].toIntOrNull()
        if ((plan != "M" && plan != "L") || issued == null || expiry == null) return Result.BadFormat

        val ok = try {
            val key = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64.trim())))
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(payloadBytes)
                verify(p1363ToDer(sig))
            }
        } catch (e: Exception) {
            false
        }
        if (!ok) return Result.BadSignature
        return Result.Ok(License(fields[1], plan == "L", issued, expiry))
    }

    /** Ubah tanda tangan r||s (format WebCrypto) ke DER yang dipakai java.security. */
    fun p1363ToDer(sig: ByteArray): ByteArray {
        val r = BigInteger(1, sig.copyOfRange(0, 32)).toByteArray()
        val s = BigInteger(1, sig.copyOfRange(32, 64)).toByteArray()
        val body = byteArrayOf(0x02, r.size.toByte()) + r + byteArrayOf(0x02, s.size.toByte()) + s
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // Crockford base32

    /** Kode perangkat 12 karakter, contoh "7K2Q-9MXD-4TRA". */
    fun deviceCode(salt: String, androidId: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest((salt + androidId).toByteArray())
        var bits = BigInteger(1, hash.copyOfRange(0, 8))
        val sb = StringBuilder()
        repeat(12) {
            sb.append(ALPHABET[bits.and(BigInteger.valueOf(31)).toInt()])
            bits = bits.shiftRight(5)
        }
        return sb.chunked(4).joinToString("-")
    }

    fun normalizeDevice(s: String): String =
        s.uppercase().filter { it.isLetterOrDigit() }.chunked(4).joinToString("-")
}
