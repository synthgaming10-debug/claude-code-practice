// Membuat installer Windows (NSIS, x64).
// Di Linux/macOS, electron-builder biasanya menjalankan installer lewat Wine untuk mengambil
// uninstaller-nya. Wine sering tidak tersedia atau rusak, jadi di luar Windows kita pakai
// pembaca uninstaller bawaan electron-builder (murni JavaScript) yang dipakai untuk macOS Catalina.
if (process.platform !== 'win32') {
  require('app-builder-lib/out/util/macosVersion').isMacOsCatalina = () => true;
}
const builder = require('electron-builder');

builder.build({ win: ['nsis:x64'] })
  .then((files) => files.forEach((f) => console.log('Jadi:', f)))
  .catch((e) => { console.error(e); process.exit(1); });
