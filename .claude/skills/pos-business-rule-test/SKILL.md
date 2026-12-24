---
name: pos-business-rule-test
description: Tulis test untuk aturan bisnis Tapumi POS (perhitungan harga/pajak/service/diskon/pembulatan, nomor struk, business_date, shift & kas, void/refund/override, idempotensi sinkron) di Go dan Kotlin dengan vektor bersama. Gunakan saat mengimplementasikan atau mengubah aturan di ORDERS.md, PAYMENTS.md, OFFLINE_SYNC.md.
---

# Test aturan bisnis

## Vektor bersama (wajib untuk perhitungan)

- `testdata/pricing_vectors.json`: input order (baris, Varian, Tambahan, diskon, pengaturan outlet) → `gross, discountTotal, subtotal, service, tax, total, roundingAmount` + alokasi diskon per baris.
- `testdata/business_date_vectors.json`: `occurredAt` UTC + zona + `businessDayStartsAt` → `businessDate`.
- Test Go (`core/money`, `core/bizday`) dan Kotlin (`core/money`) membaca file yang sama. Ubah aturan = ubah vektor dulu.

## Kasus wajib

| Area | Kasus |
|---|---|
| Pajak | exclusive, inclusive, tanpa pajak, item tidak kena pajak, service kena/tidak kena pajak |
| Diskon | baris %, baris nominal, order dibagi proporsional, sisa pembulatan ke baris terbesar, tidak negatif |
| Pembulatan | tunai saja, tidak mengubah pajak, mode ke bawah vs terdekat |
| Overflow | 999 baris × harga besar tetap `int64` benar |
| Hari bisnis | 03:59 vs 04:00 lokal; Jakarta vs Jayapura di instant UTC sama; nomor struk berganti di 04:00 |
| Shift | `expected_cash` dengan kembalian, bayar tunai kurang ditolak, refund tunai di shift lain, kas masuk/keluar; satu shift terbuka per perangkat; shift tertutup immutable |
| Void/refund | void sebelum bayar; void item terkirim butuh override; refund > sisa ditolak; refund tidak mengubah order |
| Override | aksi terlindung tanpa PIN manajer ditolak; PIN kasir tidak bisa menyetujui |
| Sinkron | push sama 2× = 1 order; batch terputus lalu diulang; hitungan beda → diterima + `price_mismatch`; perangkat dicabut menolak event setelah `revoked_at` saja |
| Tenant | perangkat merchant A tidak bisa push ke outlet merchant B (RLS) |

## Cara menulis

- Go: table-driven, `clock.Clock` palsu, integration test testcontainers untuk constraint/trigger/RLS.
- Kotlin: JUnit untuk domain murni, Room in-memory untuk outbox + transaksi, Turbine untuk Flow.
- Nama kasus menjelaskan aturan: `"refund larger than remaining paid amount rejected"`.

Jalankan `make test`, `make test-int`, dan test Android; laporkan hasil apa adanya.
