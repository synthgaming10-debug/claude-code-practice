package id.ruangakun.multi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseCodecTest {
    // Pasangan kunci khusus pengujian (bukan kunci produksi), vektor dibuat oleh tools/generator-lisensi.html.
    private val pub = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE8Hd1Uqgafr7zqgcY5n1ggY1RYPtLW/RZNPg2QF1dCkDQKQkW6antGDseAOGSUSMkYo/JVaYkA65YgKHKrnmJZw=="
    private val monthly = "RA1-MXxBQkNELUVGR0gtSktNTnxNfDIwMjYxMjA0fDIwMjcwMTAz.Dbj30T0yEk4sgPRLfRutOhl8o8sK1Y6MlWxhq6geWQ4e3VKhKFmVMEzpRhwBrlSzpLKX-5nYeyiJWTT5XJmx8Q"
    private val lifetime = "RA1-MXxBQkNELUVGR0gtSktNTnxMfDIwMjYxMjA0fDA.4WZWDu5BL8QOuUiuHKHs0jOb4kNJ821ISYSlqFNj9l-QVDfHBM15exCliQiB3diR5HOd2E4eeO7akBv_bq-XrA"
    private val forged = "RA1-MXxBQkNELUVGR0gtSktNTnxMfDIwMjYxMjA0fDIwMjcwMTAz.Dbj30T0yEk4sgPRLfRutOhl8o8sK1Y6MlWxhq6geWQ4e3VKhKFmVMEzpRhwBrlSzpLKX-5nYeyiJWTT5XJmx8Q"

    @Test fun monthlyFromGenerator() {
        val r = LicenseCodec.decode(monthly, pub)
        assertTrue(r is LicenseCodec.Result.Ok)
        val lic = (r as LicenseCodec.Result.Ok).license
        assertEquals("ABCD-EFGH-JKMN", lic.device)
        assertEquals(false, lic.lifetime)
        assertEquals(20270103, lic.expiry)
    }

    @Test fun lifetimeFromGenerator() {
        val r = LicenseCodec.decode(lifetime, pub) as LicenseCodec.Result.Ok
        assertTrue(r.license.lifetime)
        assertEquals(0, r.license.expiry)
    }

    @Test fun whitespaceAndLineBreaksAreIgnored() {
        val wrapped = monthly.chunked(30).joinToString("\n ")
        assertTrue(LicenseCodec.decode(wrapped, pub) is LicenseCodec.Result.Ok)
    }

    @Test fun editedPayloadIsRejected() {
        assertEquals(LicenseCodec.Result.BadSignature, LicenseCodec.decode(forged, pub))
    }

    @Test fun garbageIsBadFormat() {
        assertEquals(LicenseCodec.Result.BadFormat, LicenseCodec.decode("halo", pub))
        assertEquals(LicenseCodec.Result.BadFormat, LicenseCodec.decode("RA1-abc", pub))
    }

    @Test fun deviceCodeShapeIsStable() {
        val a = LicenseCodec.deviceCode("salt", "android-id-1")
        assertTrue(Regex("[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}").matches(a))
        assertEquals(a, LicenseCodec.deviceCode("salt", "android-id-1"))
        assertTrue(a != LicenseCodec.deviceCode("salt", "android-id-2"))
        assertEquals("ABCD-EFGH-JKMN", LicenseCodec.normalizeDevice("abcd efgh jkmn"))
    }
}
