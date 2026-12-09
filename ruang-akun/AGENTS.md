# Aturan untuk asisten AI di proyek Ruang Akun

Konteks lengkap: `PAKET-KERJA.md`. Ringkasnya:

- Android: Kotlin di `app/`, tanpa library UI; semua teks UI bahasa Indonesia di `app/src/main/res/values/strings.xml`.
- Windows: Electron di `windows/`.
- Tes Android: `./gradlew testDebugUnitTest` (tambah `-Pscreenshots=1` untuk pratinjau layar di `app/build/screenshots/`).
  Tes Windows: `npm test` di `windows/`. Logika baru wajib diberi tes.
- Jangan pernah membaca, meminta, membuat ulang, atau meng-commit `rahasia/`, `keystore.properties`, `*.jks`, atau kunci lisensi privat.
- Proxy tidak boleh punya jalur langsung (`direct`): jika proxy gagal, halaman harus gagal dimuat.
- Satu profil WebView per akun; jangan mencampur cookie antar akun.
- Jangan menyalin kode/aset aplikasi pesaing tertutup; jangan menanam kredensial proxy pihak ketiga;
  jangan membuat pendaftaran akun massal atau pembobol lisensi.
- Rilis: naikkan `versionCode`/`versionName`, tes + `lintRelease` tanpa error, sertifikat APK harus
  SHA-256 `a12449863cdc4dedd7c8a53ce09f2c280dbf92595e1ee25cb9ebb2451d522d96`.
