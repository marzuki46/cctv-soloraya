# CCTV Soloraya — Aplikasi Android (Solo Raya)

APK native zero-build (Java, tanpa Gradle/AndroidX) untuk memantau CCTV publik
Sukoharjo, Solo (Surakarta), dan Wonogiri: pilih kota/kamera, tab Aktif/Nonaktif/Favorit,
ping latensi, lalu putar live (MJPEG Sukoharjo, FLV Solo, pemutar resmi Wonogiri).

Repo: <https://github.com/marzuki46/cctv-soloraya>
Rilis & APK terbaru: <https://github.com/marzuki46/cctv-soloraya/releases>

## Fitur v1.12

- **Wonogiri tidak lagi membuka website daftar**: baris fallback lama yang
  menunjuk halaman portal (bisa di-scroll) dibersihkan otomatis dari SQLite,
  daftar segar hanya memuat kamera resmi (pemutar Restreamer per kamera),
  dan pengambilan daftar kini mencoba 3 kali dengan timeout lebih longgar.
- **Pemutar resmi dikunci tidak bisa di-gulir** (overflow hidden) + video
  dipaksa di tengah; bila halaman resmi tidak menampilkan video dalam 15 detik
  tampil pesan jujur, bukan website.

## Fitur v1.11

- **Posisi video diseragamkan di tengah**: hasil pengukuran piksel per sumber —
  Sukoharjo (MJPEG), Solo (FLV), Boyolali &amp; Klaten (HLS) sudah tepat di tengah
  (deviasi 0px); halaman pemutar resmi iframe (Wonogiri &amp; fallback dashboard
  Karanganyar) kini dipaksa menengahkan elemen videonya via injeksi JS yang sama.

## Fitur v1.10

- **Perbaikan kedip kartu CCTV**: cache thumbnail salah satuan (selalu 8 MB)
  diperbaiki menjadi seperempat heap (16–64 MB) dengan bitmap 480px; hasil uji
  kini me-rebind **hanya kartu itu** (bukan satu grid) dan uji ditunda selama
  fling — tidak ada lagi kedip "Menyiapkan…" dan kartu bisa diklik stabil.

## Fitur v1.9

- **Presence diperbaiki**: bug parser CONNACK membuat koneksi MQTT selalu gagal
  (chip terkunci di angka lokal "1"). Kini koneksi diverifikasi dengan benar,
  diutamakan MQTT-TLS (port 8883) dengan fallback polos (1883), dan hitungan
  hanya muncul setelah benar-benar tersambung ke broker (tidak lagi angka palsu
  saat offline). Terverifikasi multi-peer dari emulator + publisher eksternal.

## Fitur v1.8

- **Endpoint publik non-resmi Sukoharjo**: kamera tol Solo–Ngawi terdekat
  (JSN KM 514+150, 520+850, 526+850) diambil runtime dari agregator publik
  PantauJalan/Jasa Marga dan digabung ke daftar Sukoharjo (ket: "Tol Solo-Ngawi ·
  PantauJalan"). Statusnya jujur dari uji playlist — saat upstream tol pulih,
  entri ini otomatis ONLINE tanpa update aplikasi. Kegagalan agregator tidak
  pernah menggagalkan daftar resmi Dishub.
- Terverifikasi via Context7 (docs ZoneMinder nph-zms &amp; YouTube/HLS) + probing
  endpoint publik (Dishub/ATCS/aggregator); tidak ada endpoint privat/berkredensial
  yang disentuh.

## Fitur v1.7

- **Sragen via embed YouTube resmi** (bukan halaman channel): player langsung ke
  siaran Dishub Sragen; 14 titik ATCS/Diskominfo terdaftar dengan status live terverifikasi.
- **Info Wilayah accordion** di Tentang: semua kota Soloraya dengan ikon, cuaca,
  hitungan titik, dan rincian per kecamatan (Boyolali &amp; Karanganyar) — klik kota untuk membuka.
- **Website Official** di Tentang (tanpa kata Portofolio, tanpa tautan GitHub di UI).
- **Dialog Perbarui**: tombol Buka Release dihapus (cukup Unduh &amp; Pasang + Tutup),
  dengan catatan Play Protect agar tidak dibatalkan saat pemindaian.
- **Panduan pasang bergambar** di bawah ini (foto langkah Play Protect &amp; instalasi).

## Fitur v1.6

- **Cache-first**: daftar CCTV tersimpan di SQLite dan langsung tampil saat aplikasi
  dibuka; jaringan hanya menyegarkan di latar. Auto-test massal dihapus (hanya kartu
  terlihat yang diuji, Ping penuh lewat tombol) — kota besar tidak lagi lemot.
- **Sragen**: titik-titik ATCS Dishub &amp; Diskominfo Sragen (via YouTube Live resmi)
  kini terdaftar; wilayah tanpa kamera aktif otomatis menampilkan semua.
- **Player**: tombol "Buka" ke web lain dihapus, judul membungkus 2 baris,
  ping hanya di subjudul atas (tidak diduplikasi di insight cuaca).
- **Dialog Perbarui**: kartu putih keabu lembut beradius, changelog bullet berjarak
  yang bisa di-scroll dengan teks lebih kecil — tanpa simbol markdown.

## Fitur v1.5

- **Player ikut tema terang**: topbar & bar bawah putih (judul terbaca), plus menu
  bawah mengambang yang sama (Beranda/Terdekat/Setelan/Tentang) di halaman player.
- **Header Beranda**: baris atas hanya "CCTV Soloraya" + hitungan aktif/off + chip online;
  nama kota terpilih (› Klaten dst.) di kotak kiri bawah tepat di samping ikon cari/ping/refresh.
- **Anti-redundan**: tombol Perbarui hanya di halaman Tentang — dihapus dari menu bawah
  Beranda dan dari Pengaturan. Menu bawah kini 4 item di semua halaman.
- **Popup Perbarui profesional**: dialog terang bergradien, catatan rilis GitHub
  dirender rapi tanpa simbol markdown (`##`, `-`, `**`), status memuat/gagal jelas.
- **Pengaturan**: tombol full-width yang fokus, menu bawah, tanpa kartu pembaruan ganda.

## Fitur v1.4

- **Header ringkas**: breadcrumb "CCTV Soloraya › Kota" + hitungan kecil yang bisa diklik
  (`43 aktif` / `3 off` mengarah ke filter Aktif/Nonaktif; tap judul memilih kota;
  tekan lama memilih tab). Blok statistik/chips lama dihapus — grid langsung terlihat.
- **Anti-jitter**: header tidak lagi berubah saat scroll (penyebab geser naik-turun).
- **Kota baru**: Karanganyar (Diskominfo, HLS+koordinat, fallback dashboard resmi),
  Boyolali (API Pantau Boyolali, HLS+koordinat), Klaten (API Pemkab, HLS),
  Sragen (YouTube resmi Dishub — jujur bila sedang tidak live).
- **Solo diperbaiki**: URL kanonik `/cctv` + `Http.get` mengikuti redirect lintas-protokol;
  portal LIVE tidak lagi dibalik oleh thumbnail yang lambat.
- **Info untuk Kamu** (bukan detail internal): cuaca kota/titik dari Open-Meteo +
  rekomendasi tontonan terbawah di Tentang/Setelan/player — tanpa istilah teknis otak.
- **Popup promo profesional** 1× sehari (kartu gradien + tombol WA + tutup ✕).
- **Presence**: chip "🟢 N online" pojok kanan atas — jumlah pengguna APK yang sedang
  membuka aplikasi (server `server.js` `/api/presence/*`, atau mode peer MQTT publik
  bila URL server belum diset di `PresenceClient.HTTP_BASE_URL`).
- **Tema terang**, grid 2 kolom, menu bawah mengambang, CCTV Terdekat (izin lokasi).

## Fitur v1.3

- **Tema terang** yang eye-catching (background biru sangat muda, kartu putih,
  aksen biru), tipografi lebih proporsional, dan **grid 2 kolom** — 3–6 kartu CCTV
  terlihat sekaligus tanpa scroll.
- **Header ringkas breadcrumb**: "CCTV Soloraya › Sukoharjo" mengikuti kota terpilih;
  scroll ke bawah header menghilang & judul mengecil, scroll ke atas pulih.
- **Menu bawah mengambang** (Beranda, Terdekat, Perbarui, Setelan, Tentang).
- **CCTV Terdekat**: izin lokasi → jarak haversine ke kamera berkoordinat publik
  (saat ini Sukoharjo yang menyediakan lat/lng), peta titik offline, urut terdekat,
  tombol "Maps ↗". Solo/Wonogiri tidak dikarang koordinatnya.
- **Pemutar lebih jernih**: stream Dishub skala 100 seperti web + gambar *contain*
  (letterbox, tidak ter-crop), tab sumber **Server Dishub / YouTube / Twitch** bila tersedia.
- **Popup promo 1× sehari** dengan tombol tutup (tanggal disimpan di SQLite);
  promo permanen tetap di Pengaturan/Tentang. Bar promo & catatan kaki di Beranda dihapus.
- **Pengaturan** (menu Setelan): kota mana yang ditampilkan, kamera mana saja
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
- **Tentang & Promo** (menu Tentang / popup harian): jasa Website, Sistem, APK Android,
  SEO, Maintenance — **Tri Marzuki**, WhatsApp **082213028718**
  (<https://trimarzuki.my.id/>, <https://juki.eu.org/>).
- **Tombol Perbarui** (menu bawah, Pengaturan, Tentang): memeriksa GitHub Release
  `marzuki46/cctv-soloraya` terbaru; bila lebih baru, mengunduh APK aset release lalu
  membuka installer Android (`ApkFileProvider` content://, tanpa AndroidX).
- **Header scroll**: lihat poin header ringkas di atas.

> Tetap Java (bukan rewrite Kotlin) agar pipeline manual `build.ps1` (aapt2 → javac → d8)
> tetap jalan tanpa Gradle. Modul baru terpisah rapi dan siap diporting ke Kotlin bila perlu.

## Cara Pasang (dengan foto)

1. Unduh `CCTV-Soloraya-v1.7.apk` dari Release, atau ketuk **Perbarui** di halaman
   Tentang aplikasi lama (unduhan memakai koneksi internet).
2. Bila Android meminta izin, aktifkan **“Izinkan dari sumber ini”** untuk browser /
   CCTV Soloraya (sekali saja, hanya saat memasang dari file unduhan).
3. Ketuk **Instal** pada layar pemasang Android:

   ![Langkah instalasi](docs/install/01-layar-instalasi.jpg)

4. Bila muncul pemindaian **Google Play Protect**: ketuk **Pindai aplikasi**, tunggu
   hingga tertulis **“Aplikasi ini tampak aman”** (jangan ketuk Batal / Jangan instal),
   lalu ketuk **Instal**. Pemindaian bisa memerlukan beberapa detik.
5. Setelah selesai (“App installed”), ketuk **Open / Buka**:

   ![Instalasi selesai](docs/install/02-selesai.jpg)

6. Aplikasi terbuka di Beranda. Data (favorit, pengaturan kota/kamera) dari versi
   sebelumnya **tidak hilang** saat update menimpa:

   ![Beranda CCTV Soloraya](docs/install/03-beranda.jpg)

## Build

Prasyarat: JDK 17, Android SDK platform 35 + build-tools 35.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File "C:\Users\acer\cctv-android\build.ps1"
# output: C:\Users\acer\cctv-android\CCTV-Soloraya-v1.12.apk (debug-signed)
```

## Rilis GitHub (untuk tombol Perbarui)

Tag harus menaikkan `versionName`/`versionCode` di `AndroidManifest.xml`, lalu lampirkan
APK pada GitHub Release dengan tag yang sama (mis. `v1.4`):

```powershell
git add -A; git commit -m "feat: ..."
git push origin main
git tag v1.4; git push origin v1.4
# Buat Release v1.4 di GitHub UI dan lampirkan CCTV-Soloraya-v1.4.apk sebagai aset,
# atau scripting via GitHub API.
```

Tombol Perbarui membaca `GET /repos/marzuki46/cctv-soloraya/releases/latest`
dan hanya mengunduh aset `.apk` dari release tersebut.
