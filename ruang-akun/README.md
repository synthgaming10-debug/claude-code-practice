# Ruang Akun: aplikasi Android multi akun

Satu aplikasi untuk banyak akun. Tiap akun memakai **profil WebView terpisah**, jadi cookie dan login-nya tidak saling tercampur.

APK siap pasang: [`rilis/RuangAkun-1.3.1.apk`](rilis/RuangAkun-1.3.1.apk). Butuh Android 8.0+ dan Android System WebView versi baru.

Ada juga versi Windows (installer .exe) di folder [`windows/`](windows/README.md).

## Tampilan

<img src="docs/tampilan-beranda.png" width="280" alt="Layar daftar akun"> <img src="docs/tampilan-premium.png" width="280" alt="Layar Premium">
<img src="docs/tampilan-proxy.png" width="280" alt="Pengaturan proxy"> <img src="docs/tampilan-vpn.png" width="280" alt="VPN dan cek IP">
<img src="docs/tampilan-ruang-chat.png" width="280" alt="Ruang Chat">

## Fitur

- **Layar daftar akun**: pencarian, tab kategori (Semua, Favorit, AI, Media Sosial, Lainnya), dan akun dikelompokkan per situs.
  Tiap grup bisa dibuka/tutup dan punya tombol **+** untuk menambah akun di situs yang sama.
- **Kartu akun**: tombol **BUKA**, bintang favorit, menu **⋯**, dan keterangan kapan terakhir dibuka.
- **Layar browser**: tombol kembali ke daftar, nama akun (ketuk untuk pindah akun cepat), halaman awal, dan muat ulang.
- Tiap akun bisa membuka situs apa saja: preset AI (Muse AI, Meta AI, ChatGPT, Gemini, Claude, Perplexity, Copilot),
  media sosial (Instagram, Facebook, Threads, TikTok, X, YouTube, WhatsApp Web, Telegram Web), toko online, atau URL sendiri.
- Menu akun: favorit, ganti nama, ganti situs, ganti warna, mode desktop, keluar (hapus login saja), hapus akun.
- **Proxy** (menu ☰ → Pengaturan proxy): proxy HTTP dengan username/password untuk semua akun. Bisa ditempel langsung
  dari format penjual (`host:port:user:pass`, `user:pass@host:port`). Proxy bisa dinyalakan/dimatikan dari menu.
  Saat proxy aktif, halaman ditahan sampai proxy siap dan tidak ada jalur langsung, jadi IP asli tidak bocor.
- **VPN & cek IP** (menu ☰): status VPN HP dan proxy, cek IP/lokasi yang terlihat oleh situs (lewat ipinfo.io),
  dan tombol pintas ke aplikasi VPN yang terpasang (misalnya Ninja VPN).
- **Ruang Chat** (kartu di beranda atau menu ☰): beberapa peserta dalam satu obrolan.
  - Peserta **WEB** = akun AI yang sudah login di aplikasi. Pesan diketik otomatis ke halaman chat akun itu di latar,
    lalu balasannya dibaca dan ditampilkan. Tiap peserta diberi tahu apa yang dikatakan peserta lain sejak gilirannya terakhir.
    Eksperimental: bergantung pada tampilan situs (selektor ada di `ChatAgents.kt`). Maksimal 4 akun WEB.
  - Peserta **API** = bot dengan API key sendiri (OpenAI, OpenRouter, Groq, Gemini, DeepSeek, atau API lain yang kompatibel OpenAI).
  - Mode **Bergiliran**, **Serentak**, dan **Tinjau**; `@nama` untuk bertanya ke peserta tertentu; tombol **Lanjutkan diskusi**
    agar peserta saling menanggapi lagi.
  - Pola mode, ringkasan konteks, dan sebagian selektor situs diadaptasi dari
    [multi-agent-account-manager](https://github.com/ldjx7/multi-agent-account-manager) (Apache-2.0).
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
