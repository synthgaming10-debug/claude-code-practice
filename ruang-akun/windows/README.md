# Ruang Akun untuk Windows

Versi Windows dari Ruang Akun (Electron). Fiturnya sama dengan versi Android:

- Banyak akun per situs. Tiap akun punya penyimpanan sendiri (cookie dan login tidak tercampur).
- Ruang Chat: akun AI web dan bot API dalam satu obrolan (mode Bergiliran, Serentak, Saling cek; mention `@nama`).
- Proxy global atau per akun (HTTP/HTTPS/SOCKS5, dengan username/password), cek IP, info VPN.
- Premium sama seperti Android: gratis 2 akun, Bulanan Rp25.000 (30 hari), Lifetime Rp99.000.

Butuh Windows 10/11 64-bit.

## Memasang

1. Jalankan `RuangAkun-Setup-1.3.1.exe`.
2. Installer belum ditandatangani sertifikat, jadi Windows SmartScreen bisa menampilkan "Windows protected your PC".
   Klik **More info**, lalu **Run anyway**.
3. Pilih folder pemasangan. Pintasan dibuat di Desktop dan Start Menu.

Data akun disimpan di `%APPDATA%\Ruang Akun`. Data ini tetap ada saat aplikasi dicopot, jadi login tidak hilang ketika memasang versi baru.

## Lisensi Premium

Alurnya sama dengan Android, memakai `tools/generator-lisensi.html` dan kunci rahasia yang sama.

- Kode perangkat Windows dibuat dari MachineGuid Windows. Kodenya **berbeda** dengan kode HP Android milik orang yang sama,
  jadi lisensi Android tidak berlaku di Windows (dan sebaliknya). Buat lisensi terpisah dari kode perangkat yang tampil di layar Premium versi Windows.
- Memasang ulang aplikasi tidak mengubah kode perangkat. Memasang ulang Windows bisa mengubahnya.

Harga, rekening DANA, dan nomor WhatsApp admin diatur di `config.json`.

## Catatan

- Google kadang menolak login di browser bawaan aplikasi ("This browser or app may not be secure").
  Situs lain (ChatGPT, Facebook, TikTok, dan sebagainya) umumnya bisa login dengan email/nomor biasa.
- Bot API di Ruang Chat tidak lewat proxy.
- Ruang Chat tetap berjalan saat jendela tidak sedang menampilkan akunnya (halaman akun tidak diperlambat di latar belakang).

## Build sendiri

Butuh Node.js 20+.

```bash
npm install
npm test          # tes logika lisensi, proxy, Ruang Chat
npm start         # jalankan tanpa memasang
npm run dist      # buat installer: dist/RuangAkun-Setup-<versi>.exe
```

`npm run dist` bisa dijalankan di Windows, Linux, atau macOS. Di luar Windows tidak perlu Wine (lihat `scripts/dist.js`).

---
Aplikasi tidak resmi dan tidak berafiliasi dengan situs yang dibuka.
