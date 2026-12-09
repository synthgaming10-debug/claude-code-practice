# Paket kerja: Ruang Akun

Dokumen serah terima untuk melanjutkan proyek ini di tempat lain (mis. Muse).
Baca ini dulu, lalu `README.md` (fitur & cara pakai) dan `windows/README.md` (versi Windows).

Keadaan per 9 Desember 2026: **Android 1.4.0** (versionCode 7) dan **Windows 1.3.1**.

---

## 1. Ringkasan

Ruang Akun adalah aplikasi multi akun: satu aplikasi untuk banyak akun di situs yang sama
(AI chat, media sosial, toko online). Tiap akun punya penyimpanan terpisah, jadi login tidak tercampur.

| Platform | Teknologi | Folder | Status |
|---|---|---|---|
| Android 8.0+ | Kotlin, WebView (`androidx.webkit` multi-profile), tanpa library UI | `app/` | 1.4.0, APK di `rilis/` |
| Windows 10/11 64-bit | Electron 45, installer NSIS | `windows/` | 1.3.1, installer dibuat dengan `npm run dist` |

Model bisnis: gratis 2 akun; Premium Bulanan Rp25.000 (30 hari) atau Lifetime Rp99.000.
Pembayaran manual (DANA), lisensi dikirim lewat WhatsApp admin. Nilai-nilai ini ada di
`app/src/main/res/values/config.xml` dan `windows/config.json`.

## 2. Isi paket

```
ruang-akun/
├── PAKET-KERJA.md        ← dokumen ini
├── AGENTS.md             ← aturan singkat untuk asisten AI yang mengerjakan proyek
├── README.md             ← fitur, konfigurasi penjual, lisensi, build
├── app/                  ← aplikasi Android
├── windows/              ← aplikasi Windows (Electron)
├── tools/generator-lisensi.html   ← pembuat kode lisensi (dibuka di Chrome)
├── rilis/RuangAkun-1.4.0.apk      ← APK rilis terbaru (ditandatangani kunci rilis)
├── docs/                 ← tangkapan layar untuk README
└── promo/                ← video promo Reels 9:16 + sumber HTML-nya
```

**Tidak ikut (sengaja):** folder `rahasia/` dan `keystore.properties`. Lihat bagian 7.

## 3. Peta kode Android (`app/src/main/java/id/ruangakun/multi/`)

| File | Isi |
|---|---|
| `MainActivity.kt` | Layar beranda, layar browser, menu, siklus hidup, pembuatan WebView per akun, penerapan proxy, unduhan. File terbesar. |
| `AccountStore.kt` | Daftar akun (SharedPreferences `accounts`). `profileName = akun-<id>-<generation>`; "Keluar" menaikkan generation agar dapat profil bersih. |
| `Sites.kt` | Preset situs (AI, sosial, lainnya) dan pengelompokan per host. |
| `LicenseCodec.kt`, `LicenseManager.kt`, `PremiumDialog.kt` | Lisensi ECDSA P-256 `RA1-<payload>.<sig>`, terikat kode perangkat, deteksi tanggal mundur. Layar Premium. |
| `ProxySettings.kt` | Profil proxy (HTTP/SOCKS5/SOCKS4/Otomatis), parser format penjual, migrasi dari 1.3.x. |
| `ProxyClient.kt` | Handshake ke proxy hulu: HTTP CONNECT + Basic auth, SOCKS5 + login RFC 1929, SOCKS4a. Deteksi jenis. |
| `ProxyTunnel.kt` | Proxy HTTP lokal di `127.0.0.1:<port acak>`. WebView diarahkan ke sini; tunnel meneruskan ke proxy hulu dengan loginnya. Gagal = 502, tidak pernah lewat jalur langsung. |
| `ProxyCheck.kt` | Diagnosa bertahap (DNS, TCP, jenis, login, tujuan, TLS, IP) dan tes kecepatan (Cloudflare). |
| `NetworkPanel.kt` | Dialog proxy (daftar profil, formulir, diagnosa) dan dialog VPN & cek IP. |
| `Downloads.kt` | Unduhan `blob:` (dibaca per potongan lewat JS bridge bertoken), `data:`, dan http lewat proxy. Simpan ke `Download/Ruang Akun`. |
| `SessionBackup.kt` | Model cookie, format Cookie-Editor/EditThisCookie/Netscape, file cadangan (AES-GCM + PBKDF2), domain cookie per situs. |
| `BackupPanel.kt` | UI ekspor/impor sesi (SAF), menu "Cadangan & kunci aplikasi". |
| `AppLock.kt` | Kunci aplikasi: BiometricPrompt (Android 9+) atau layar PIN sistem (Android 8). |
| `ChatRoom.kt` | Layar Ruang Chat: peserta, gelembung, lampiran, ubah & kirim ulang, instruksi ruang, dialog bot API. |
| `ChatStore.kt` | Data Ruang Chat (SharedPreferences `chat`, lampiran di `files/chat_files/`). |
| `ChatPrompt.kt` | Logika tanpa UI: @sebutan, ringkasan konteks, pesan API, prompt untuk akun web, parser SSE & daftar model. |
| `ChatAgents.kt` | `ApiAgent` (OpenAI-compatible, streaming, coba ulang 3×), `WebAgent` (mengetik ke halaman situs), `SiteAdapter` (selektor per situs). |
| `ChatFiles.kt` | Lampiran: foto diperkecil ke JPEG 1280 px, PDF dirender per halaman (maks 5), file teks. |
| `ReplyText.kt` | Membersihkan jawaban situs dari label status ("Muse is idle", dsb.). |

Tes ada di `app/src/test/java/id/ruangakun/multi/` (Robolectric + JUnit, 55 tes), termasuk proxy hulu tiruan
(HTTP/SOCKS5/SOCKS4) untuk menguji tunnel ujung ke ujung, dan `ScreenshotTest` yang menghasilkan pratinjau layar.

## 4. Peta kode Windows (`windows/`)

| File | Isi |
|---|---|
| `src/main.js` | Proses utama Electron: jendela, `WebContentsView` per akun dengan `partition` sendiri (`persist:`), proxy global/per akun, kode perangkat (MachineGuid), IPC. |
| `src/preload.js`, `src/ui/*` | Antarmuka (HTML/CSS/JS biasa). |
| `src/license.js` | Lisensi, sama formatnya dengan Android. |
| `src/proxy.js` | Parser proxy, aturan proxy Electron (HTTP/HTTPS/SOCKS5 + login). |
| `src/chat/*` | Ruang Chat versi Windows (port dari Android). |
| `scripts/dist.js` | Build installer tanpa Wine (menambal deteksi macOS di electron-builder). |
| `test/logic.test.js` | Tes logika (`npm test`). |

Fitur 1.4.0 Android **belum** diport ke Windows (lihat backlog).

## 5. Keputusan arsitektur yang harus dipertahankan

1. **Satu profil WebView per akun** (`WebViewCompat.setProfile`, butuh fitur `MULTI_PROFILE`). Tanpa fitur itu aplikasi
   meminta pengguna memperbarui Android System WebView, bukan diam-diam mencampur cookie.
2. **Proxy tanpa jalur langsung.** Saat proxy aktif, halaman ditahan (`whenProxyReady`) sampai proxy terpasang; jika tunnel
   gagal dibuka, WebView diarahkan ke `127.0.0.1:9` supaya tidak ada yang lewat IP asli. Jangan menambah `direct` sebagai cadangan.
3. **Semua lalu lintas WebView lewat `ProxyTunnel`** (bukan proxy hulu langsung) agar SOCKS dan login proxy bekerja.
   Unduhan http saat proxy aktif juga lewat tunnel (DownloadManager tidak memakai proxy aplikasi).
4. **Lisensi hanya memakai kunci publik di aplikasi.** Kunci privat tidak pernah masuk kode atau Git.
5. **JS bridge unduhan hanya menerima token** yang dibuat aplikasi, karena antarmukanya terlihat oleh semua halaman.
6. **Teks UI berbahasa Indonesia**, semua di `strings.xml` (Android). Tanpa library UI tambahan; tampilan dibangun di kode.
7. **Maksimal 5 WebView hidup** di latar (`MAX_ALIVE`), akun yang dipakai Ruang Chat dipin.

## 6. Build, tes, rilis

### Android
Butuh JDK 17 dan Android SDK platform 35.

```bash
cd ruang-akun
cp /tempat/aman/keystore.properties .        # + ruang-akun-release.jks sesuai storeFile di dalamnya
./gradlew testDebugUnitTest -Pscreenshots=1 lintRelease assembleRelease
```

Daftar periksa rilis:
1. Naikkan `versionCode` dan `versionName` di `app/build.gradle.kts`.
2. Semua tes lolos; `lintRelease` tanpa error (peringatan lama boleh).
3. Cek tanda tangan:
   `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk`
   SHA-256 sertifikat **harus** `a12449863cdc4dedd7c8a53ce09f2c280dbf92595e1ee25cb9ebb2451d522d96`.
   Jika berbeda, APK tidak bisa memperbarui aplikasi yang sudah terpasang.
4. Salin ke `rilis/RuangAkun-<versi>.apk` (hapus APK lama), perbarui tautan di `README.md`.
5. Perbarui tangkapan layar di `docs/` dari `app/build/screenshots/` bila tampilan berubah.

### Windows
```bash
cd ruang-akun/windows
npm install && npm test && npm run dist     # dist/RuangAkun-Setup-<versi>.exe
```
Versi ada di `windows/package.json`. Installer belum bertanda tangan kode (SmartScreen akan memperingatkan).

## 7. File rahasia: pindahkan terpisah, jangan lewat chat

| File | Fungsi | Jika hilang/bocor |
|---|---|---|
| `rahasia/ruang-akun-release.jks` + `keystore.properties` | Menandatangani APK | Hilang: pembaruan tidak bisa dipasang di atas versi lama. Bocor: orang lain bisa membuat APK "resmi". |
| `rahasia/kunci-lisensi-RAHASIA.json` | Membuat kode lisensi Premium | Bocor: siapa pun bisa membuat lisensi gratis. |

- Simpan di penyimpanan pribadi (mis. Google Drive pribadi), salin manual ke mesin build.
- **Jangan menempelkan isinya ke percakapan dengan asisten AI mana pun**, termasuk Muse.
  Asisten cukup tahu lokasi file dan nama propertinya (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).
- Jangan pernah di-commit. `.gitignore` sudah mengecualikan `rahasia/`, `keystore.properties`, `*.jks`, `*.keystore`.

## 8. Aturan proyek

- Jangan menyalin kode, nama, logo, atau aset dari aplikasi pesaing tertutup (mis. NEOxAI). Ide fitur boleh, implementasi ditulis sendiri.
- Jangan menanam kredensial proxy pihak ketiga di aplikasi (akan bocor ke semua pengguna APK).
- Jangan membuat fitur pendaftaran akun massal / pengisian formulir daftar otomatis.
- Jangan membuat atau membantu "Premium fix" / pembobol lisensi.
- Kode bersumber terbuka yang dipakai harus berlisensi cocok dan dicantumkan (contoh: pola Ruang Chat dari
  `multi-agent-account-manager`, Apache-2.0, sudah disebut di README).
- Setiap perubahan logika baru diberi tes unit; perubahan tampilan dicek lewat `ScreenshotTest`.

## 9. Pengujian manual 1.4.0 yang belum dilakukan di HP sungguhan

Tes otomatis sudah lolos, tapi hal berikut hanya bisa dipastikan di perangkat:

- [ ] Proxy SOCKS5 dengan login: buka akun, cek IP lewat menu VPN & cek IP, jalankan Diagnosa dan Tes kecepatan.
- [ ] Proxy mati/salah: halaman harus gagal dimuat (bukan memakai IP asli).
- [ ] Simpan gambar AI (tombol unduh situs dan tahan-gambar) di Android 10+ dan Android 8/9 (izin penyimpanan).
- [ ] Cadangkan satu akun dengan kata sandi → hapus akun → pulihkan semua → akun kembali login.
- [ ] Impor ekspor Cookie-Editor dari Chrome desktop ke satu akun.
- [ ] Kunci aplikasi: sidik jari, batal lalu "Buka kunci", PIN, dan perilaku setelah 1 menit di latar.
- [ ] Ruang Chat: lampiran foto dan PDF ke bot API dengan model bergambar (mis. gpt-4o-mini), ubah & kirim ulang, ambil daftar model OpenRouter.
- [ ] Pembaruan dari 1.3.1: proxy lama termigrasi jadi "Proxy 1" (HTTP), akun & riwayat chat tetap ada.

## 10. Backlog

Prioritas atas:
1. **Info token Muse per akun** (diminta pengguna): plan, persen pemakaian, tanggal reset mingguan, sisa token,
   tampil di kartu akun Muse seperti contoh tangkapan layar pengguna. Belum dikerjakan karena sumber datanya belum diketahui.
   Yang dibutuhkan: alamat halaman pemakaian Muse dan contoh tampilannya (atau respons JSON yang dimuat halaman itu).
   Rencana: baca data dari akun yang sudah login (WebView akun itu, di latar), simpan per akun, tampilkan bar persen + tanggal reset
   di kartu beranda, dengan tombol segarkan. Data hanya dibaca dari halaman milik pengguna sendiri.
2. **Port fitur 1.4.0 ke Windows**: profil proxy + diagnosa + tes kecepatan, unduhan blob, cadangan sesi (`session.cookies`),
   kunci aplikasi (Windows Hello sulit di Electron; alternatif PIN aplikasi), Ruang Chat (lampiran, ubah, instruksi, daftar model, coba ulang).

Perbaikan teknis:
- Proxy lokal di `127.0.0.1` bisa dipakai aplikasi lain di HP yang sama selama aktif (keterbatasan WebView yang tidak bisa
  mengirim login ke proxy lokal secara andal). Pertimbangkan port acak + pemeriksaan UID bila memungkinkan.
- Unduhan `blob:` yang dibuat di dalam iframe belum bisa dibaca (skrip berjalan di halaman utama).
- Bot API di Ruang Chat belum lewat proxy aplikasi (disengaja; bisa dijadikan opsi).
- Peringatan lint lama: string angka sebaiknya `plurals`, `androidx.webkit` 1.12.1 → versi terbaru, `allowBackup` deprecated.
- `MainActivity.kt` sudah ~1.500 baris; pecah layar beranda dan browser ke kelas sendiri bila menambah fitur besar.

## 11. Riwayat versi Android

| Versi | Isi utama |
|---|---|
| 1.0.x | Multi akun WebView, Premium berlisensi, DANA & WhatsApp admin |
| 1.1.0 | Desain ulang beranda putih-toska, tab kategori, grup per situs |
| 1.2.0 | Proxy HTTP + login, panel VPN & cek IP |
| 1.3.0 | Ruang Chat (akun AI web + bot API) |
| 1.3.1 | Perbaikan jawaban Ruang Chat tertukar label status |
| 1.4.0 | Proxy SOCKS5/SOCKS4 lewat tunnel lokal, profil, diagnosa & tes kecepatan; unduhan gambar AI; cadangan sesi; kunci aplikasi; Ruang Chat: lampiran, ubah & kirim ulang, instruksi ruang, daftar model, coba ulang otomatis |

## 12. Pesan pembuka untuk asisten baru

Salin teks ini sebagai pesan pertama setelah mengunggah paket:

> Ini proyek Ruang Akun (aplikasi multi akun Android Kotlin + Windows Electron). Baca `PAKET-KERJA.md` dan `AGENTS.md`
> sebelum mengubah apa pun. Versi terakhir Android 1.4.0 (versionCode 7). File rahasia (keystore dan kunci lisensi)
> tidak ada di paket dan tidak akan saya tempel ke chat; build rilis saya jalankan sendiri. Tugas pertama: [tulis tugasnya].
