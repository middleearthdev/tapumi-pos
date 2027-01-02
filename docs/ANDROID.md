# ANDROID.md — Aplikasi kasir (Android tablet)

## Identitas

- Package `id.tapumi.pos`, nama aplikasi **keputusan terbuka** (nama kerja "Tapumi POS").
- Distribusi awal APK langsung (pola Tapumi Bisnis: `pos.tapumi.app/android`), Play Store menyusul.
- `minSdk 28`, `targetSdk` terbaru. Tablet 8–11 inci, **landscape utama**; portrait didukung untuk tablet 8 inci dengan layout satu kolom.

## Stack

Kotlin, Jetpack Compose, Material 3 dengan token Tapumi (warna, font, radius dari `../cafely/docs/DESIGN_SYSTEM.md`), coroutines + Flow, ViewModel, Room, WorkManager, OkHttp + kotlinx.serialization (client generate dari OpenAPI di `core/api`, generator Kotlin dengan library OkHttp, tanpa Ktor), token perangkat dienkripsi dengan kunci Android Keystore (AES-GCM), argon2id native (Argon2Kt) untuk verifikasi PIN offline, CameraX + **ZXing** (scan QR pairing & member Tapumi; bukan ML Kit, karena banyak terminal POS Android tanpa Google Play Services dan ML Kit bundled menambah ±2–3 MB per ABI), **DI manual** (tanpa Hilt/kapt). Gradle Kotlin DSL + version catalog.

Aplikasi tidak boleh bergantung pada Google Play Services untuk alur kasir (terminal POS sering tanpa GMS). Library baru yang menambah > 500 KB ke APK rilis perlu alasan di PR.

Berbeda dengan Tapumi Bisnis Android (yang meniru iOS 1:1), aplikasi kasir **tidak punya padanan iOS**: pakai komponen Material 3 bertema Tapumi, tetapi tetap lewat `core/designsystem` agar konsisten.

## Struktur modul

```
/app                      Application, navigasi, DI
/core/api                 client hasil generate (jangan diedit)
/core/db                  Room: entity, DAO, migrasi
/core/sync                outbox, SyncWorker, push/pull
/core/money               perhitungan harga/pajak/pembulatan, hari bisnis (vektor test sama dengan Go)
/core/order               aturan kasir murni JVM: UUIDv7, Varian/Tambahan, tender & kembalian, kas laci, kebijakan preset
/core/sales               repositori jualan di atas Room: shift, keranjang, bayar, void, override, outbox
/core/printer             JVM murni: model struk/tiket/ringkasan shift, renderer 32/48 kolom, encoder ESC/POS teks + raster
/core/printer-android     transport Bluetooth/LAN/USB, rasterizer Canvas, antrean per printer, pengaturan printer, `PrintDocs` dari Room
/core/auth                token perangkat, sesi PIN, override
/core/designsystem        token & komponen
/feature/onboarding       pairing perangkat (scan QR / ketik kode)
/feature/staff            pilih staf, PIN pad, aktivasi PIN
/feature/register         komponen kasir bersama semua edisi: grid katalog, keranjang, layar bayar
/feature/register-counter alur edisi Counter (dibangun pertama)
/feature/register-table   alur edisi Table (dibuat saat fasenya tiba)
/feature/register-bakery  alur edisi Bakery (dibuat saat fasenya tiba)
/feature/orders           open bill, riwayat, refund
/feature/shift            buka/tutup shift, kas masuk/keluar
/feature/settings         printer (dibangun P3), sinkron, perangkat, tentang
```

## Edisi & ukuran aplikasi

Diputuskan 2026-12-13 (latar belakang di `MARKET_RESEARCH.md` §5):

- **Satu APK untuk semua edisi** (Counter, Table, Bakery). Tidak memakai product flavor per edisi dan tidak memakai Play Feature Delivery (distribusi awal APK langsung, dan unduhan modul butuh internet).
- **Edisi milik outlet**, diatur di backoffice dan ikut tersalin ke perangkat lewat pull master data. Aplikasi hanya membuka navigasi dan layar edisi itu; layar edisi lain tidak pernah tampil.
- **Kunci otomatis** mengikuti `idle_lock_minutes` outlet (default 5 menit); persetujuan manajer memakai dialog PIN bersama (`feature/register/ManagerApproval`) yang memverifikasi hash PIN offline.
- **Modul edisi terpisah** (`feature/register-<edisi>`): modul edisi boleh bergantung pada `feature/register` dan `core/*`, tidak boleh bergantung pada modul edisi lain. Aturan bersama (harga, pajak, shift, bayar, sinkron, cetak) tetap di `core/*`, tidak disalin ke modul edisi.
- **Ganti edisi** hanya saat tidak ada shift terbuka dan outbox kosong (semua transaksi tersinkron), agar tidak ada pesanan setengah jalan yang alurnya berubah.
- **Batas ukuran:** APK rilis (R8 + shrink resources) maksimal **20 MB**; CI gagal bila terlampaui. Gambar memakai WebP/vektor, font hanya bobot yang dipakai.
- Modul edisi baru dibuat saat fasenya dikerjakan, bukan dibuat kosong lebih dulu.
- Rilis: R8 full mode, shrink resources, **baseline profile** (layar register & bayar), APK dipisah per ABI (`arm64-v8a`, `armeabi-v7a`) untuk distribusi APK langsung; App Bundle saat masuk Play Store. Target realistis 6–10 MB.

## Layar utama (landscape)

Desain acuan: kanvas "Redesign kasir tablet" (6 layar, 1280×800). Warna dan komponen bersama ada di `core/designsystem` (`PosColors`, `PosIcons`, `QtyStepper`, `StatusPill`, `ChargeButton`).

- **Rel kiri (96 dp):** Register, Open Bills, Orders (preset Dengan dapur), Receipts, Shift, dengan badge jumlah; tombol Lock berisi inisial staf di bawah. Menu dan keranjang mendapat tinggi layar penuh.
- **Header terang:** outlet + "Shift {staf} · dibuka {jam} · Kasir {kode}", kolom **cari menu atau scan barcode** (hanya di Register; scanner HID mengetik kode lalu Enter, kode cocok langsung masuk keranjang), pil status sinkron berwarna (hijau tersinkron, kuning offline/gagal, merah ditolak/jam salah), tombol Settings.
- **Register:** kiri = pil kategori + grid kartu (140 dp, strip warna per kategori dari urutannya, inisial nama, harga terendah, angka jumlah di keranjang, kartu Tidak tersedia diredupkan); pencarian mencari di semua kategori. Kanan (lebar tetap 440 dp) = keranjang: nomor antrean kuning, nama/meja + nomor struk dan jam, tipe pesanan (segmented), baris dengan stepper 44 dp dan status dapur ("Di dapur: n", "Di dapur: n · m baru", "Baru, belum ke dapur") untuk Open bill preset Dengan dapur, ringkasan, Discount / Save bill / Void, tombol **Charge** dengan nominal.
- **Pay (layar penuh):** panel kiri biru tua berisi total, rincian, dan Diterima/Kembalian (kuning) yang selalu terlihat; kanan = 5 tombol metode, nominal cepat (Uang pas + pecahan terdekat), keypad besar, tombol Confirm payment yang menyebut ulang metode, nominal, dan kembalian.
- **Lunas (layar penuh):** kembalian sangat besar, nomor antrean, status struk/laci/dapur (struk mengikuti hasil cetak sebenarnya), New order / Print receipt again; kembali otomatis ke pesanan baru setelah 5 detik kecuali kasir menyentuh layar. Preset Cepat tetap memakai banner singkat.
- **Void item yang sudah ke dapur:** satu sheet kanan berisi jumlah yang dibatalkan, alasan (Pelanggan batal, Salah input, Stok habis, Lainnya), pilih manajer + PIN; tombol merah "Void n item · cetak BATAL".
- **Open Bills:** kartu per bill, urut paling lama: lama menunggu (hijau < 20 mnt, kuning, merah ≥ 45 mnt), ringkasan item, status dapur, total, Open dan **Charge** langsung dari kartu.
- **Close shift (layar penuh):** langkah 1 Hitung kas per pecahan (100rb–100, tombol +/− atau ketik jumlah), 2 Lihat selisih (kas seharusnya baru tampil di sini bila blind close), 3 Tutup & cetak. Yang disimpan tetap total kas (`CashDrawer.counted`), rincian pecahan tidak disimpan.
- Target sentuh ≥ 48 dp, angka uang ≥ 20 sp, kontras tinggi (tablet di bawah lampu/terik).

- **Halaman lain** (Shift, Receipts, Settings, Pairing, buka shift) memakai komponen bersama di `core/designsystem/Page.kt`: `PageHeader` (judul besar + satu baris keterangan), `SectionCard`, `InfoRow`, `StatTile` (angka ringkas di atas), `ActionTile` (aksi dengan ikon dan bantuan, yang utama biru penuh), `NoticeBar` (peringatan/galat, termasuk gagal cetak), dan `AmountBox`. Alasan kas masuk/keluar dan buka laci punya pilihan cepat yang mengisi kolom alasan; kasir tetap bisa mengetik sendiri.

## Warna

Diputuskan 2027-01-01: POS memakai palet sendiri, tidak lagi ungu Tapumi. Sumber: `PosColors` (`Theme.kt`) di tablet, token di `web/ui/src/styles.css` untuk backoffice dan admin (terang + gelap).

| Token | Nilai | Dipakai untuk |
|---|---|---|
| `primary` / `--primary` | `#1769E0` Electric Blue | tombol utama, rel kiri, pilihan aktif, tautan (gelap: `#8DB9FF`) |
| `primaryDeep` | `#0F4DA8` | panel besar berteks kuning atau teks redup: Pay, Lunas, buka shift, hasil hitung kas |
| `primaryTint` / `--tint` | `#ECF3FE` | latar ikon, baris terpilih |
| `highlight` / `--accent` | `#FFC83D` | nomor antrean, kembalian, menu aktif di rel |
| `onHighlight` | `#0B2A5B` | teks dan ikon di atas kuning |
| `surface` / `--bg` | `#F4F8FE` | latar halaman |
| `muted` / `--muted` | `#52607A` / `#5A6882` | teks keterangan |

- Jangan menaruh teks kecil kuning di atas `primary` atau teks `primary` di atas kuning: kontrasnya hanya 3,3:1. Pakai `primaryDeep` dan `onHighlight`.
- Hijau, kuning, dan merah tetap khusus untuk status. Tone info di web (`--blue`) memakai cyan supaya beda dari warna merek.

## Kinerja

- Tambah item ke keranjang < 100 ms; bayar → struk mulai cetak < 1 detik, offline.
- Katalog hingga 1.000 item lancar (LazyVerticalGrid, gambar opsional dan di-cache).
- Uji di tablet murah (2–3 GB RAM) sebagai acuan.

## Mode kios

- Disarankan screen pinning / app pinning; mode perangkat terkelola (kiosk penuh) setelah MVP.
- Aplikasi tetap hidup saat layar mati; sinkron di WorkManager, bukan foreground service.

## Checklist QA

Pairing, PIN offline, buka shift, pesanan dengan Varian & Tambahan, diskon + override, cetak 58/80 mm, laci, mode pesawat 1 jam penuh transaksi lalu online (tanpa duplikat), crash saat bayar, ganti `business_date` 04:00, tutup shift dengan selisih, refund, perangkat dicabut.
