# ROADMAP.md — Tapumi POS

## Fase

| Fase | Isi | Selesai bila |
|---|---|---|
| **P0 Fondasi** | monorepo, Makefile, docker compose, Go skeleton (core, tenant, device), OpenAPI kerangka, Android skeleton (modul, Room, designsystem), backoffice skeleton, CI | `make dev`, `make test`, `make build-android` jalan di CI |
| **P1 Katalog & perangkat** | backoffice: outlet, pajak/service, katalog + Varian + Tambahan, staf + PIN, pairing; tablet: pairing, pull master data, PIN offline | tablet baru dipasang, katalog tampil offline, staf masuk PIN tanpa internet. **Tercapai 2026-12-13** di emulator tablet terhadap API lokal (pairing dengan kode, katalog + Tidak tersedia offline, PIN offline, aktivasi PIN, perubahan menu tersinkron, cabut perangkat) |
| **P2 Jualan offline** | register (edisi Counter, preset Cepat & Dengan dapur), keranjang, diskon, open bill, nomor antrean & daftar pesanan Diproses/Siap, bayar (tunai, QRIS statis, EDC, transfer; satu metode per tagihan), shift, kas masuk/keluar, override, Room + outbox | satu hari jualan penuh dalam mode pesawat dengan ringkasan shift benar. **Tercapai 2026-12-13** di emulator tablet dalam mode pesawat (Varian & Tambahan, tunai dengan kembalian, QRIS, nomor antrean & Diproses/Siap/Diambil, diskon dengan PIN manajer offline, Open bill lalu void, kas keluar, tutup shift blind dengan selisih dan catatan; pagar SQLite menolak ubah shift tertutup) dan oleh `SalesDayTest` (split tender, pembulatan tunai, nomor struk ganti di 04:00). Push ke server, cetak, no-sale (buka laci), dan refund belum: P3/P4 |
| **P3 Sinkron & cetak** | push/pull, idempotensi, rollup laporan; struk & tiket dapur ESC/POS (teks + raster), printer bawaan terminal POS, laci, Test print | data offline masuk server tanpa duplikat; struk tercetak di 58 & 80 mm. **Bagian sinkron tercapai 2026-12-14:** push idempoten + rollup harian (`TestPushIsIdempotentAndFinalRowsStay`, `TestPushFlagsButNeverRefusesASale`), `OutboxPusher` + WorkManager di emulator (`OutboxPusherTest`). **Bagian cetak dibangun 2026-12-14** (struk, tiket dapur, ringkasan shift, laci + No sale, cetak ulang SALINAN, Test print, Bluetooth/LAN/USB/raster; lihat `PRINTING.md` → Dibangun) tetapi kriteria "tercetak di 58 & 80 mm" baru terbukti di emulator dan printer TCP palsu, belum di printer fisik. Celah yang ditutup 2026-12-14: tiket TAMBAHAN/BATAL Open bill + PIN untuk void item/order yang sudah ke dapur (`KitchenTicketsTest`), push perangkat dicabut untuk event sebelum `revoked_at` (`TestRevokedDeviceStillDeliversEarlierSales`), layar Settings → Sync dengan Send again. Export terenkripsi untuk support dibangun 2026-12-28 |
| **P4 Laporan & refund** | laporan backoffice, export CSV, refund, cetak ulang, riwayat | owner menutup buku harian dari backoffice. **Dibangun 2026-12-24:** refund per item/nominal offline dengan PIN manajer (`RefundTest`, `RefundsTest`), push refund (`TestRefundIsIdempotentAppendOnlyAndNeverChangesTheSale`), 7 laporan + export CSV (`TestReports`), riwayat dan pencarian struk, struk REFUND. Diuji ujung ke ujung di emulator + database sementara. **Ditambah 2026-12-24** (branch `feat/register-advanced`): preset diskon owner, koreksi shift, refund struk dari tablet lain, pindah meja, split bill per item (`BillAndShiftTest`, `SaleLookupTest`, `register_advanced_integration_test.go`). **Celah P0–P4 ditutup 2026-12-28:** gambar QRIS outlet, logo struk, PIN per transaksi, laporan PIN terkunci, rate limit push/pull, export untuk support. Belum: struk REFUND di printer fisik, konfirmasi pajak atas refund. Open bill bersama antar tablet ditunda (keputusan founder 2026-12-24) |
| **P5 Integrasi Tapumi** | Connect Tapumi, stempel dari transaksi, kirim menu ke draf Tapumi, "Tidak tersedia" | kasir memberi stempel Tapumi dari layar setelah bayar |
| **P6 Rilis** | billing, APK publik, staging/production, backup, pilot 2–3 kedai | merchant pilot berjualan ≥ 2 minggu tanpa kehilangan atau penggandaan data, kas cocok, kasir bisa tanpa didampingi |

### Urutan berikutnya

Diputuskan 2027-01-01: **P6 (rilis) dikerjakan sebelum P5 (integrasi Tapumi)**, supaya masalah kasir dan masalah integrasi tidak bercampur. Kode fase tidak berubah.

1. **Stabilkan:** foto import yang tertinggal dibersihkan, integration test dan test emulator lolos, lalu merge.
2. **Uji perangkat nyata:** tablet + printer Bluetooth 58 mm (terminal POS dengan printer bawaan bila calon merchant memakainya); jualan seharian offline, struk, laci, tutup shift, lalu sinkron.
3. **Pilot** di 2–3 kedai beralur Counter, utamakan merchant Tapumi.
4. **Rilis edisi Counter:** nama, harga, landing page, panduan merchant.
5. **Integrasi Tapumi (P5):** stempel lewat scan QR member dulu; tukar voucher menyusul. Syarat: keputusan #14.
6. **Edisi berikutnya** (Table atau Bakery) dipastikan dari permintaan merchant pilot; default tetap Table dulu.

## Keputusan terbuka

| # | Pertanyaan | Default sementara |
|---|---|---|
| 1 | Nama komersial (copy Tapumi melarang "POS") | nama kerja "Tapumi POS" hanya di internal |
| 2 | Model harga: terpisah, bundel Tapumi Standar, add-on per perangkat | belum; bahas dengan agen `jeffbozz` (`../cafely`) |
| 3 | Manajer di web backoffice | tidak, manajer hanya di tablet |
| 4 | Owner punya PIN kasir | ya |
| 5 | SSO akun owner dengan Tapumi | tidak di MVP; Connect Tapumi pakai token integrasi |
| 6 | Self-signup merchant | tidak; dibuat tim Tapumi di admin platform (`ADMIN.md`, dibangun 2026-12-24) |
| 7 | Enkripsi database lokal (SQLCipher) | tidak; dikecualikan dari backup |
| 8 | Dukungan printer bawaan tablet POS (Sunmi-type) | **diputuskan 2026-12-13:** masuk MVP (P3), lewat printer virtual ESC/POS atau SDK vendor |
| 9 | Open bill dibagi antar tablet | per perangkat di edisi Counter; lintas perangkat jadi bagian **edisi Table** |
| 10 | "Powered by Tapumi" di struk bisa dimatikan | tidak bisa dimatikan |
| 11 | Dasar PBJT termasuk service charge | opsi outlet, default ya; konfirmasi konsultan pajak |
| 12 | Hilt vs DI manual di Android | **diputuskan 2026-12-13:** DI manual |
| 13 | Satu VPS dengan Tapumi atau terpisah | **diputuskan 2026-12-13:** terpisah (server, database, Redis sendiri); integrasi hanya lewat API |
| 14 | Membuka aturan 1 Tapumi ("tanpa integrasi kasir") untuk Tapumi POS | wajib diputuskan sebelum P5 |
| 15 | Edisi POS dan urutan rilis | **diputuskan 2026-12-13:** Counter → Table → Bakery (`PRODUCT.md` → Target pengguna); urutan Table/Bakery ditinjau setelah pilot (2027-01-01) |

## Backlog setelah rilis

Edisi Table (denah meja, HP pelayan, open bill lintas tablet, gabung bill, printer per stasiun), edisi Bakery (barcode, stok & kedaluwarsa, pre-order + DP), QRIS dinamis/payment gateway, KDS, stok & resep, promo otomatis, struk digital, iPad, integrasi akuntansi, pesan-antar.
