# Ruang Akun: aplikasi Android multi akun

Satu aplikasi untuk banyak akun. Tiap akun memakai **profil WebView terpisah**, jadi cookie dan login-nya tidak saling tercampur.

APK siap pasang: [`rilis/RuangAkun-1.1.0.apk`](rilis/RuangAkun-1.1.0.apk). Butuh Android 8.0+ dan Android System WebView versi baru.

## Tampilan

<img src="docs/tampilan-beranda.png" width="280" alt="Layar daftar akun"> <img src="docs/tampilan-premium.png" width="280" alt="Layar Premium">

## Fitur

- **Layar daftar akun**: pencarian, tab kategori (Semua, Favorit, AI, Media Sosial, Lainnya), dan akun dikelompokkan per situs.
  Tiap grup bisa dibuka/tutup dan punya tombol **+** untuk menambah akun di situs yang sama.
- **Kartu akun**: tombol **BUKA**, bintang favorit, menu **⋯**, dan keterangan kapan terakhir dibuka.
- **Layar browser**: tombol kembali ke daftar, nama akun (ketuk untuk pindah akun cepat), halaman awal, dan muat ulang.
- Tiap akun bisa membuka situs apa saja: preset AI (Muse AI, Meta AI, ChatGPT, Gemini, Claude, Perplexity, Copilot),
  media sosial (Instagram, Facebook, Threads, TikTok, X, YouTube, WhatsApp Web, Telegram Web), toko online, atau URL sendiri.
- Menu akun: favorit, ganti nama, ganti situs, ganti warna, mode desktop, keluar (hapus login saja), hapus akun.
- Maksimal 5 akun tetap terbuka di latar; yang paling lama tidak dipakai ditutup otomatis agar HP tidak berat.
- Halaman terakhir tiap akun diingat. Unggah file, unduh file (dengan cookie akun), dan tautan `intent:`/`whatsapp:` didukung.
- Versi gratis: 2 akun pertama terbuka. Premium Bulanan atau Lifetime membuka semua akun.
  Jika Premium Bulanan habis, aplikasi kembali ke versi gratis dan akun lain tetap tersimpan.

## Mengubah nama, warna, harga, rekening, dan WhatsApp

| Yang diubah | File |
|---|---|
| Nama aplikasi & teks | `app/src/main/res/values/strings.xml` |
| Warna tema | `app/src/main/res/values/colors.xml` |
| Batas akun gratis, harga, rekening, nomor WhatsApp admin, kunci publik lisensi | `app/src/main/res/values/config.xml` |
| Ikon | `app/src/main/res/drawable/ic_launcher_fg.xml` dan `ic_launcher_bg.xml` |
| ID paket (applicationId) | `app/build.gradle.kts` |

Kolom rekening dan WhatsApp yang dikosongkan otomatis disembunyikan dari layar Premium.

## Lisensi Premium

1. Pembeli membuka layar Premium (ketuk tulisan status di bawah judul), lalu mengirim bukti transfer dan **kode perangkat**.
2. Penjual membuka `tools/generator-lisensi.html` di Chrome, menempelkan kunci rahasia, mengisi kode perangkat dan paket, lalu mengirim kode lisensi yang dihasilkan.
3. Pembeli menempelkan kode itu dan mengetuk **Aktifkan Premium**.

Kode lisensi ditandatangani dengan ECDSA P-256. Aplikasi hanya menyimpan **kunci publik**, jadi kode lisensi tidak bisa dipalsukan dengan membongkar APK.
Kode terikat ke satu perangkat. Paket Bulanan berlaku 30 hari, dan aplikasi mendeteksi jika tanggal HP dimundurkan.

### File rahasia (tidak ada di Git)

Folder `rahasia/` sengaja tidak di-commit:

- `kunci-lisensi-RAHASIA.json`: kunci untuk membuat lisensi. Siapa pun yang memegangnya bisa membuat lisensi.
- `ruang-akun-release.jks` + `keystore.properties`: kunci tanda tangan APK.
  Pembaruan aplikasi **harus** ditandatangani dengan kunci yang sama. Jika kuncinya hilang, pengguna harus mencopot aplikasi (dan login-nya ikut hilang),
  dan kode perangkat berubah sehingga lisensi lama tidak berlaku.

Simpan ketiganya di tempat aman (misalnya Google Drive pribadi).

## Build sendiri

Butuh JDK 17+ dan Android SDK (platform 35). Salin `rahasia/keystore.properties` ke folder proyek, lalu:

```bash
./gradlew testDebugUnitTest assembleRelease
# hasil: app/build/outputs/apk/release/app-release.apk
```

Tanpa `keystore.properties`, APK rilis ditandatangani dengan kunci debug.

Pratinjau tampilan tanpa HP (Robolectric): `./gradlew testDebugUnitTest -Pscreenshots=1`, hasilnya di `app/build/screenshots/`.

---
Aplikasi tidak resmi dan tidak berafiliasi dengan situs yang dibuka.
