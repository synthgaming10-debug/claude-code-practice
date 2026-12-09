package id.ruangakun.multi

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Unduhan yang tidak bisa ditangani DownloadManager: gambar AI berupa blob: atau data:,
 * dan unduhan http saat proxy aktif (supaya tetap lewat proxy, bukan IP asli).
 * File disimpan ke Download/Ruang Akun.
 */
class Downloads(private val act: MainActivity) {

    /** Satu file yang sedang ditulis. */
    class Sink(val name: String, val out: OutputStream, private val done: (Boolean) -> Unit) {
        fun finish(ok: Boolean) { runCatching { out.close() }; done(ok) }
    }

    private class Job(val name: String) {
        var sink: Sink? = null
        var bytes = 0L
    }

    private val jobs = ConcurrentHashMap<String, Job>()

    private fun toast(msg: String) = act.runOnUiThread { Toast.makeText(act, msg, Toast.LENGTH_LONG).show() }

    /** Android 9 ke bawah butuh izin penyimpanan. false jika masih harus diminta. */
    fun ensurePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= 29) return true
        if (act.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true
        act.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_STORAGE)
        Toast.makeText(act, R.string.download_need_permission, Toast.LENGTH_LONG).show()
        return false
    }

    fun open(rawName: String, mime: String?): Sink {
        val name = fileName(rawName, mime)
        val type = mime?.takeIf { it.contains('/') } ?: "application/octet-stream"
        if (Build.VERSION.SDK_INT >= 29) {
            val r = act.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri: Uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore menolak file")
            val out = r.openOutputStream(uri) ?: throw IllegalStateException("tidak bisa menulis")
            return Sink(name, out) { ok ->
                if (ok) r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                else r.delete(uri, null, null)
            }
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER).apply { mkdirs() }
        var f = File(dir, name)
        var i = 1
        while (f.exists()) f = File(dir, name.substringBeforeLast('.') + " ($i)" + name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }).also { i++ }
        return Sink(f.name, FileOutputStream(f)) { ok ->
            if (ok) MediaScannerConnection.scanFile(act, arrayOf(f.path), arrayOf(type), null) else f.delete()
        }
    }

    private fun saved(name: String) = toast(act.getString(R.string.download_saved, "$FOLDER/$name"))
    private fun failed(why: String?) = toast(act.getString(R.string.download_failed_reason, why ?: "?"))

    // ---------------------------------------------------------------- data:

    fun saveDataUrl(url: String, mime: String?) {
        if (!ensurePermission()) return
        Thread {
            val d = DataUrl.parse(url)
            if (d == null) { failed("data URL rusak"); return@Thread }
            runCatching {
                val sink = open("", d.mime.ifEmpty { mime.orEmpty() })
                sink.out.write(d.bytes)
                sink.finish(true)
                saved(sink.name)
            }.onFailure { failed(it.message) }
        }.start()
    }

    // ---------------------------------------------------------------- blob:

    /** Baca blob di halaman (hanya halaman itu yang bisa membukanya) lalu kirim per potongan ke [bridge]. */
    fun saveBlob(wv: WebView, url: String, mime: String?) {
        if (!ensurePermission()) return
        val token = UUID.randomUUID().toString()
        jobs[token] = Job("")
        Toast.makeText(act, R.string.download_preparing, Toast.LENGTH_SHORT).show()
        val js = "(function(u,t){var B=window.$BRIDGE;if(!B)return;function f(e){B.fail(t,String(e&&e.message||e))}" +
            "fetch(u).then(function(r){return r.blob()}).then(function(b){" +
            "B.start(t,b.type||${JSONObject.quote(mime.orEmpty())},String(b.size),window.__raDl||'');window.__raDl='';" +
            "var C=$CHUNK,o=0;function n(){if(o>=b.size){B.end(t);return}var r=new FileReader();" +
            "r.onload=function(){var s=r.result;if(!B.chunk(t,s.substring(s.indexOf(',')+1)))return;o+=C;n()};" +
            "r.onerror=function(){f(r.error)};r.readAsDataURL(b.slice(o,o+C))}n()}).catch(f)})" +
            "(${JSONObject.quote(url)},${JSONObject.quote(token)})"
        wv.evaluateJavascript(js, null)
    }

    val bridge = Bridge()

    /** Dipasang ke tiap WebView. Hanya token yang dibuat [saveBlob] yang diterima. */
    inner class Bridge {
        @JavascriptInterface fun start(token: String, mime: String, size: String, name: String) {
            val job = jobs[token] ?: return
            if ((size.toLongOrNull() ?: 0) > MAX_BYTES) { jobs.remove(token); failed("file lebih dari ${MAX_BYTES / 1_000_000} MB"); return }
            job.sink = runCatching { open(name, mime) }.onFailure { jobs.remove(token); failed(it.message) }.getOrNull()
        }

        @JavascriptInterface fun chunk(token: String, b64: String): Boolean {
            val job = jobs[token] ?: return false
            val sink = job.sink ?: return false
            return try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                job.bytes += bytes.size
                if (job.bytes > MAX_BYTES) throw IllegalStateException("file terlalu besar")
                sink.out.write(bytes)
                true
            } catch (e: Exception) {
                jobs.remove(token); sink.finish(false); failed(e.message); false
            }
        }

        @JavascriptInterface fun end(token: String) {
            val job = jobs.remove(token) ?: return
            val sink = job.sink ?: return
            sink.finish(true)
            saved(sink.name)
        }

        @JavascriptInterface fun fail(token: String, msg: String) {
            val job = jobs.remove(token) ?: return
            job.sink?.finish(false)
            failed(msg)
        }
    }

    // ---------------------------------------------------------------- http lewat proxy

    fun saveHttpViaProxy(url: String, ua: String, disposition: String?, mime: String?, cookies: String?, proxyPort: Int) {
        if (!ensurePermission()) return
        Toast.makeText(act, R.string.download_preparing, Toast.LENGTH_SHORT).show()
        Thread {
            var sink: Sink? = null
            try {
                val p = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", proxyPort))
                val c = URL(url).openConnection(p) as HttpURLConnection
                c.connectTimeout = 30_000
                c.readTimeout = 60_000
                c.setRequestProperty("User-Agent", ua)
                if (!cookies.isNullOrEmpty()) c.setRequestProperty("Cookie", cookies)
                if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
                val type = c.contentType ?: mime
                val name = URLUtil.guessFileName(url, c.getHeaderField("Content-Disposition") ?: disposition, type)
                val s = open(name, type?.substringBefore(';')?.trim())
                sink = s
                c.inputStream.use { it.copyTo(s.out, 64 * 1024) }
                s.finish(true)
                sink = null
                saved(s.name)
            } catch (e: Exception) {
                sink?.finish(false)
                failed(e.message)
            }
        }.start()
    }

    companion object {
        const val BRIDGE = "RuangAkunUnduh"
        const val FOLDER = "Ruang Akun"
        const val REQ_STORAGE = 43
        private const val CHUNK = 3 * 1024 * 96 // kelipatan 3: potongan base64 bisa didekode sendiri-sendiri
        private const val MAX_BYTES = 500_000_000L

        /**
         * Dijalankan di awal setiap halaman: catat nama dari atribut download pada tautan yang diklik
         * (situs AI biasanya membuat <a download="gambar.png" href="blob:..."> lalu mengekliknya).
         */
        const val NAME_HOOK = "(function(){if(window.__raHook)return;window.__raHook=1;" +
            "function k(a){try{if(a&&a.hasAttribute&&a.hasAttribute('download'))window.__raDl=a.getAttribute('download')||''}catch(e){}}" +
            "document.addEventListener('click',function(e){k(e.target&&e.target.closest&&e.target.closest('a[download]'))},true);" +
            "var c=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){k(this);return c.apply(this,arguments)}})();"

        private val BAD = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

        /** Nama file aman; tanpa nama → RuangAkun_tanggal.ext. */
        fun fileName(raw: String, mime: String?): String {
            val ext = mime?.substringBefore(';')?.trim()?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                ?: when (mime?.substringBefore(';')?.trim()) {
                    "image/png" -> "png"; "image/jpeg" -> "jpg"; "image/webp" -> "webp"; "image/gif" -> "gif"
                    "video/mp4" -> "mp4"; "application/pdf" -> "pdf"; else -> null
                }
            var name = BAD.replace(raw.substringAfterLast('/').trim(), "_").trim('.', ' ').take(120)
            if (name.isEmpty()) name = "RuangAkun_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            if (!name.contains('.') && ext != null) name += ".$ext"
            return name
        }
    }
}

/** Isi URL data: (base64 atau teks ter-encode persen). */
class DataUrl(val mime: String, val bytes: ByteArray) {
    companion object {
        fun parse(url: String): DataUrl? {
            if (!url.startsWith("data:", ignoreCase = true)) return null
            val comma = url.indexOf(',')
            if (comma < 0) return null
            val meta = url.substring(5, comma).split(';')
            val mime = meta.firstOrNull()?.trim().orEmpty()
            val payload = url.substring(comma + 1)
            return runCatching {
                val bytes = if (meta.any { it.trim().equals("base64", true) }) {
                    java.util.Base64.getMimeDecoder().decode(URLDecoder.decode(payload.replace("+", "%2B"), "UTF-8"))
                } else {
                    URLDecoder.decode(payload.replace("+", "%2B"), "UTF-8").toByteArray(Charsets.UTF_8)
                }
                DataUrl(mime, bytes)
            }.getOrNull()
        }
    }
}
