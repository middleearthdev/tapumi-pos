# ANDROID.md — Aplikasi kasir (Android tablet)

## Identitas

- Package `id.tapumi.pos`, nama aplikasi **keputusan terbuka** (nama kerja "Tapumi POS").
- Distribusi awal APK langsung (pola Tapumi Bisnis: `pos.tapumi.app/android`), Play Store menyusul.
- `minSdk 28`, `targetSdk` terbaru. Tablet 8–11 inci, **landscape utama**; portrait didukung untuk tablet 8 inci dengan layout satu kolom.

## Stack

Kotlin, Jetpack Compose, Material 3 dengan token Tapumi (warna, font, radius dari `../cafely/docs/DESIGN_SYSTEM.md`), coroutines + Flow, ViewModel, Room, WorkManager, Ktor + kotlinx.serialization (client generate dari OpenAPI di `core/api`), DataStore + Keystore untuk token, CameraX + ML Kit (scan QR pairing & member Tapumi), Hilt atau DI manual (**keputusan P0**). Gradle Kotlin DSL + version catalog.

Berbeda dengan Tapumi Bisnis Android (yang meniru iOS 1:1), aplikasi kasir **tidak punya padanan iOS**: pakai komponen Material 3 bertema Tapumi, tetapi tetap lewat `core/designsystem` agar konsisten.

## Struktur modul

```
/app                      Application, navigasi, DI
/core/api                 client hasil generate (jangan diedit)
/core/db                  Room: entity, DAO, migrasi
/core/sync                outbox, SyncWorker, push/pull
/core/money               perhitungan harga/pajak/pembulatan (vektor test sama dengan Go)
/core/printer             renderer struk, ESC/POS, transport
/core/auth                token perangkat, sesi PIN, override
/core/designsystem        token & komponen
/feature/onboarding       pairing perangkat
/feature/register         layar kasir: katalog, keranjang, bayar
/feature/orders           open bill, riwayat, refund
/feature/shift            buka/tutup shift, kas masuk/keluar
/feature/settings         printer, sinkron, perangkat, tentang
```

## Layar utama (landscape)

- **Register:** kiri = tab kategori + grid item (kartu besar, min 96 dp, nama + harga terendah, tanda Tidak tersedia), atas = cari + scan; kanan (±38%) = keranjang: tipe pesanan, label, baris (tap untuk ubah Varian/Tambahan/catatan/jumlah/diskon), ringkasan subtotal/service/pajak/total, tombol **Charge** besar.
- **Pay:** total besar, pilihan metode, input tunai dengan nominal cepat, split tender, kembalian besar; setelah bayar: Print receipt / No receipt / Scan member (P5) / New order.
- Header: outlet, staf aktif (tap = ganti staf/kunci), status sinkron, shift.
- Target sentuh ≥ 48 dp, angka uang ≥ 20 sp, kontras tinggi (tablet di bawah lampu/terik).

## Kinerja

- Tambah item ke keranjang < 100 ms; bayar → struk mulai cetak < 1 detik, offline.
- Katalog hingga 1.000 item lancar (LazyVerticalGrid, gambar opsional dan di-cache).
- Uji di tablet murah (2–3 GB RAM) sebagai acuan.

## Mode kios

- Disarankan screen pinning / app pinning; mode perangkat terkelola (kiosk penuh) setelah MVP.
- Aplikasi tetap hidup saat layar mati; sinkron di WorkManager, bukan foreground service.

## Checklist QA

Pairing, PIN offline, buka shift, pesanan dengan Varian & Tambahan, diskon + override, split tender, cetak 58/80 mm, laci, mode pesawat 1 jam penuh transaksi lalu online (tanpa duplikat), crash saat bayar, ganti `business_date` 04:00, tutup shift dengan selisih, refund, perangkat dicabut.
