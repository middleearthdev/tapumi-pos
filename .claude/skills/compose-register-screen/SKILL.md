---
name: compose-register-screen
description: Bangun layar Jetpack Compose aplikasi kasir Tapumi POS (register, keranjang, bayar, open bill, shift, PIN, pengaturan) untuk tablet landscape, cepat disentuh, offline, dengan design system Tapumi. Gunakan saat membuat atau mengubah layar Android.
---

# Layar kasir Compose

Baca `docs/ANDROID.md` (layar utama, kinerja) dan dokumen domain layar itu.

## Struktur

- `feature/<x>/<Screen>.kt` (composable stateless menerima `UiState` + lambda) + `<Screen>ViewModel.kt` (`StateFlow<UiState>`) + preview untuk tablet landscape 1280×800 dan portrait 800×1280.
- ViewModel membaca Room lewat repository (Flow); aksi kasir menulis ke Room + outbox. **Tidak ada panggilan jaringan di jalur kasir.**
- Perhitungan total selalu dari `core/money`, tidak dihitung ulang di UI.

## Tampilan

- Komponen dari `core/designsystem` (Material 3 bertema token Tapumi); jangan hardcode warna/ukuran.
- Target sentuh ≥ 48 dp, kartu item ≥ 96 dp, angka uang ≥ 20 sp, total di layar bayar besar.
- Satu tangan, sedikit ketukan: tambah item = 1 ketuk (item tanpa Varian/Tambahan wajib), sheet pilihan hanya bila perlu.
- State wajib: loading katalog pertama, kosong (maskot + langkah berikutnya), offline (indikator, bukan blokir), Tidak tersedia (redup + label, tidak bisa ditambah), error cetak.
- Aksi berisiko (void, refund, No sale, diskon di atas batas) membuka dialog override PIN manajer.
- Copy: judul/tombol Inggris (Charge, Pay, Open shift, Print receipt), penjelasan/error Indonesia; cek dengan `ui-copy`.

## Selesai bila

Preview dua orientasi, unit test ViewModel, alur dicoba dalam mode pesawat, dan tidak ada string hardcode di composable.
