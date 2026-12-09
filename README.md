# CCTV Soloraya — Aplikasi Android (Solo Raya)

APK native zero-build (Java, tanpa Gradle/AndroidX) untuk memantau CCTV publik
Sukoharjo, Solo (Surakarta), dan Wonogiri: pilih kota/kamera, tab Aktif/Nonaktif/Favorit,
ping latensi, lalu putar live (MJPEG Sukoharjo, FLV Solo, pemutar resmi Wonogiri).

Repo: <https://github.com/marzuki46/cctv-soloraya>
Rilis & APK terbaru: <https://github.com/marzuki46/cctv-soloraya/releases>

## Fitur v1.1

- **Pengaturan** (ikon gerigi di header): kota mana yang ditampilkan, kamera mana saja
  yang diaktifkan/disembunyikan. Tersimpan di **SQLite** HP pengguna.
- **SQLite** (`CctvDatabase`, file internal `cctv_jateng.db` — nama file internal tidak diganti agar data update tidak hilang): tabel `cameras` (status/ping/favorit/enabled),
  `settings`, `view_history` (memori tontonan), `reasoning_log` (audit penalaran).
  SQLMap tidak dipakai — SQLMap adalah alat pentest injeksi SQL, bukan penyimpanan aplikasi.
- **🧠 Smart Cognitive Reasoning & Anti-Halusinasi Engine** (`CognitiveEngine`, lokal/offline):
  1. **Sinkronisasi Waktu Aktual** — tahun/tanggal dikunci dari jam perangkat saat runtime.
  2. **Memori Topik Jangka Panjang** — riwayat tontonan di SQLite dipakai untuk menghindari
     rekomendasi duplikatif (<24 jam / topik sama 7 hari).
  3. **Perencanaan Outline 2 Tahap** — Tahap 1: konteks + pain point (inferensi dari nama,
     dilabeli sebagai inferensi) + cek duplikasi. Tahap 2: eksekusi hanya dari fakta
     SQLite/ping terverifikasi; bila fakta tidak ada ditulis "belum terverifikasi",
     tidak mengarang nama/lokasi/waktu/angka.
- **Tentang & Promo** (ikon i / kartu promo di Beranda): jasa Website, Sistem, APK Android,
  SEO, Maintenance — **Tri Marzuki**, WhatsApp **082213028718**
  (<https://trimarzuki.my.id/>, <https://juki.eu.org/>).
- **Tombol Perbarui** (ikon unduh di header, Pengaturan, Tentang): memeriksa GitHub Release
  `marzuki46/cctv-soloraya` terbaru; bila lebih baru, mengunduh APK aset release lalu
  membuka installer Android (`ApkFileProvider` content://, tanpa AndroidX).
- **Header scroll**: scroll ke bawah → header menghilang & judul "CCTV Soloraya" mengecil;
  scroll kembali ke atas → pulih.

> Tetap Java (bukan rewrite Kotlin) agar pipeline manual `build.ps1` (aapt2 → javac → d8)
> tetap jalan tanpa Gradle. Modul baru terpisah rapi dan siap diporting ke Kotlin bila perlu.

## Build

Prasyarat: JDK 17, Android SDK platform 35 + build-tools 35.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File "C:\Users\acer\cctv-android\build.ps1"
# output: C:\Users\acer\cctv-android\CCTV-Soloraya-v1.1.apk (debug-signed)
```

## Rilis GitHub (untuk tombol Perbarui)

Tag harus menaikkan `versionName`/`versionCode` di `AndroidManifest.xml`, lalu lampirkan
APK pada GitHub Release dengan tag yang sama (mis. `v1.2`):

```powershell
git add -A; git commit -m "feat: ..."
git push origin main
git tag v1.2; git push origin v1.2
# Buat Release v1.2 di GitHub UI dan lampirkan CCTV-Soloraya-v1.2.apk sebagai aset,
# atau scripting via GitHub API.
```

Tombol Perbarui membaca `GET /repos/marzuki46/cctv-soloraya/releases/latest`
dan hanya mengunduh aset `.apk` dari release tersebut.
