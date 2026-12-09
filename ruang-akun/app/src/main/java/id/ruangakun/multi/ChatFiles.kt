package id.ruangakun.multi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.File
import java.io.IOException
import java.util.UUID

/** Mengubah file pilihan pengguna menjadi lampiran Ruang Chat (gambar JPEG kecil atau teks). */
object ChatFiles {
    private const val MAX_SIDE = 1280
    private const val PDF_PAGES = 5
    private const val TEXT_BYTES = 200_000

    private val TEXT_EXT = setOf("txt", "md", "csv", "json", "log", "xml", "html", "htm", "yaml", "yml", "kt", "java", "py", "js", "ts")

    fun displayName(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"

    /** Satu file → satu atau beberapa lampiran (PDF: satu gambar per halaman). Dipanggil di thread latar. */
    fun import(ctx: Context, uri: Uri, dir: File): List<Attachment> {
        val name = displayName(ctx, uri)
        val ext = name.substringAfterLast('.', "").lowercase()
        val mime = ctx.contentResolver.getType(uri).orEmpty()
        return when {
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp") ->
                listOf(Attachment(Attachment.Kind.IMAGE, name, saveImage(ctx, uri, dir)))
            mime == "application/pdf" || ext == "pdf" -> pdfPages(ctx, uri, name, dir)
            mime.startsWith("text/") || mime == "application/json" || ext in TEXT_EXT -> {
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(TEXT_BYTES) }
                    ?: throw IOException("tidak bisa dibaca")
                val f = File(dir, "txt_" + UUID.randomUUID() + ".txt")
                f.writeText(String(bytes, Charsets.UTF_8))
                listOf(Attachment(Attachment.Kind.TEXT, name, f.name))
            }
            else -> throw IOException("jenis file belum didukung (pakai foto, PDF, atau teks)")
        }
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    // android.media.ExifInterface aman sejak Android 7; minSdk aplikasi ini 8.
    @SuppressLint("ExifInterface")
    private fun saveImage(ctx: Context, uri: Uri, dir: File): String {
        val r = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val raw = r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: throw IOException("gambar tidak bisa dibuka")
        val rotation = runCatching {
            r.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull()
        val degrees = when (rotation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(raw.width, raw.height))
        val m = Matrix().apply { postScale(scale, scale); postRotate(degrees) }
        val bmp = if (scale < 1f || degrees != 0f) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true) else raw
        return writeJpeg(bmp, dir, 85)
    }

    private fun writeJpeg(bmp: Bitmap, dir: File, quality: Int): String {
        val f = File(dir, "img_" + UUID.randomUUID() + ".jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return f.name
    }

    /** PDF dibaca sebagai gambar per halaman: bisa dipahami model yang mendukung gambar, termasuk hasil scan. */
    private fun pdfPages(ctx: Context, uri: Uri, name: String, dir: File): List<Attachment> {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("PDF tidak bisa dibuka")
        pfd.use {
            val pdf = try { PdfRenderer(pfd) } catch (e: Exception) { throw IOException("PDF terkunci atau rusak") }
            pdf.use {
                val count = pdf.pageCount
                return (0 until minOf(count, PDF_PAGES)).map { i ->
                    pdf.openPage(i).use { page ->
                        val scale = MAX_SIDE.toFloat() / maxOf(page.width, page.height)
                        val bmp = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        Attachment(Attachment.Kind.IMAGE, "$name (hal ${i + 1}/$count)", writeJpeg(bmp, dir, 80))
                    }
                }
            }
        }
    }

    fun dataUrl(file: File): String? = runCatching {
        "data:image/jpeg;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
    }.getOrNull()

    /** Gambar kecil untuk ditampilkan di gelembung chat. */
    fun thumbnail(file: File, sizePx: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= sizePx) s *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()
}
