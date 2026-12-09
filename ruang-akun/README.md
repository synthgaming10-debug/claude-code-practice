# Ruang Akun: aplikasi Android multi akun

Satu aplikasi untuk banyak akun. Tiap akun memakai **profil WebView terpisah**, jadi cookie dan login-nya tidak saling tercampur.

APK siap pasang: [`rilis/RuangAkun-1.4.0.apk`](rilis/RuangAkun-1.4.0.apk). Butuh Android 8.0+ dan Android System WebView versi baru.

Ada juga versi Windows (installer .exe) di folder [`windows/`](windows/README.md).

## Tampilan

<img src="docs/tampilan-beranda.png" width="280" alt="Layar daftar akun"> <img src="docs/tampilan-premium.png" width="280" alt="Layar Premium">
<img src="docs/tampilan-proxy.png" width="280" alt="Pengaturan proxy"> <img src="docs/tampilan-vpn.png" width="280" alt="VPN dan cek IP">
<img src="docs/tampilan-ruang-chat.png" width="280" alt="Ruang Chat"> <img src="docs/tampilan-kunci.png" width="280" alt="Kunci aplikasi">

## Fitur

- **Layar daftar akun**: pencarian, tab kategori (Semua, Favorit, AI, Media Sosial, Lainnya), dan akun dikelompokkan per situs.
  Tiap grup bisa dibuka/tutup dan punya tombol **+** untuk menambah akun di situs yang sama.
- **Kartu akun**: tombol **BUKA**, bintang favorit, menu **⋯**, dan keterangan kapan terakhir dibuka.
- **Layar browser**: tombol kembali ke daftar, nama akun (ketuk untuk pindah akun cepat), halaman awal, dan muat ulang.
- Tiap akun bisa membuka situs apa saja: preset AI (Muse AI, Meta AI, ChatGPT, Gemini, Claude, Perplexity, Copilot),
  media sosial (Instagram, Facebook, Threads, TikTok, X, YouTube, WhatsApp Web, Telegram Web), toko online, atau URL sendiri.
- Menu akun: favorit, ganti nama, ganti situs, ganti warna, mode desktop, cadangkan/pulihkan sesi, keluar (hapus login saja), hapus akun.
- **Proxy** (menu ☰ → Pengaturan proxy): **HTTP, SOCKS5 dan SOCKS4**, dengan atau tanpa username/password, untuk semua akun.
  - Simpan banyak proxy dan pilih yang aktif. Jenis bisa **Otomatis** (dideteksi: HTTP → SOCKS5 → SOCKS4).
  - Tempel dari format penjual: `host:port:user:pass`, `user:pass@host:port`, `socks5://user:pass@host:port`,
    JSON, teks berlabel `Host: … Port: …`, atau banyak baris sekaligus.
  - **Diagnosa** langkah demi langkah: DNS, koneksi ke proxy, jenis, login, HTTPS, lalu IP publik (ipwho.is / ipinfo.io).
  - **Tes kecepatan**: waktu respons, unduh dan unggah lewat proxy (speed.cloudflare.com).
  - Cara kerja: WebView memakai proxy kecil di HP (`127.0.0.1`, `ProxyTunnel.kt`) yang meneruskan semua lalu lintas
    ke proxy pilihan beserta loginnya. Tidak ada jalur langsung: jika proxy mati, halaman gagal dimuat, IP asli tidak bocor.
    Unduhan file saat proxy aktif juga lewat proxy.
- **Unduhan gambar AI**: gambar `blob:` dan `data:` dari situs AI tersimpan ke `Download/Ruang Akun`.
  Tahan gambar di halaman mana pun → **Simpan gambar**.
- **Cadangan sesi** (menu ☰ → Cadangan & kunci aplikasi, atau menu akun): ekspor/impor sesi login (cookie) per akun atau semua akun,
  opsional dikunci kata sandi (AES-GCM). Impor juga menerima JSON Cookie-Editor/EditThisCookie dan `cookies.txt`.
  File cadangan setara kata sandi; sesi WhatsApp Web dan Telegram Web tidak tersimpan di cookie sehingga tidak ikut.
- **Kunci aplikasi**: sidik jari, wajah, atau PIN HP saat aplikasi dibuka dan setelah 1 menit di latar.
- **VPN & cek IP** (menu ☰): status VPN HP dan proxy, cek IP/lokasi yang terlihat oleh situs (lewat ipinfo.io),
  dan tombol pintas ke aplikasi VPN yang terpasang (misalnya Ninja VPN).
- **Ruang Chat** (kartu di beranda atau menu ☰): beberapa peserta dalam satu obrolan.
  - Peserta **WEB** = akun AI yang sudah login di aplikasi. Pesan diketik otomatis ke halaman chat akun itu di latar,
    lalu balasannya dibaca dan ditampilkan. Tiap peserta diberi tahu apa yang dikatakan peserta lain sejak gilirannya terakhir.
    Eksperimental: bergantung pada tampilan situs (selektor ada di `ChatAgents.kt`). Maksimal 4 akun WEB.
  - Peserta **API** = bot dengan API key sendiri (OpenAI, OpenRouter, Groq, Gemini, DeepSeek, atau API lain yang kompatibel OpenAI).
  - Mode **Bergiliran**, **Serentak**, dan **Tinjau**; `@nama` untuk bertanya ke peserta tertentu; tombol **Lanjutkan diskusi**
    agar peserta saling menanggapi lagi.
  - **Lampiran** 📎: foto, PDF (dibaca per halaman, maks 5) dan file teks. Gambar dikirim ke bot API yang modelnya mendukung gambar.
  - **Ubah & kirim ulang** pesan sendiri, **instruksi ruang** untuk semua peserta, **ambil daftar model** dari API,
    dan bot API otomatis mencoba ulang hingga 3 kali saat koneksi putus atau server sibuk.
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
