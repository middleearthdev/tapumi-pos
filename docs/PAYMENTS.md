# PAYMENTS.md — Pembayaran, shift, kas laci

## Prinsip

- Rilis pertama **tanpa payment gateway**. Semua metode non-tunai **dicatat** oleh kasir setelah pelanggan membayar di luar aplikasi (scan QRIS statis outlet, gesek di EDC bank, transfer).
- Aplikasi tidak pernah meminta, menampilkan, atau menyimpan data kartu (nomor, CVV, PIN). Nomor referensi EDC/QRIS (approval code, 4–12 karakter) opsional.
- Satu order bisa dibayar beberapa metode (split tender). Order `paid` bila Σ pembayaran ≥ total (tunai boleh lebih → kembalian).

## Metode

| Kode | Label UI | Catatan |
|---|---|---|
| `cash` | Tunai | Input uang diterima, tombol nominal cepat (pas, 50rb, 100rb), kembalian otomatis; pembulatan tunai bila aktif |
| `qris_static` | QRIS | Kasir konfirmasi setelah melihat notifikasi masuk di HP/merchant app; referensi opsional |
| `card_debit` | Debit | EDC terpisah; referensi opsional |
| `card_credit` | Kredit | EDC terpisah; referensi opsional |
| `transfer` | Transfer | Referensi opsional |
| `other` | nama dari owner | Metode tambahan buatan owner (mis. voucher kertas) |

- Owner mengaktifkan metode per outlet. QRIS statis: owner bisa upload gambar QRIS outlet untuk ditampilkan di layar pelanggan/tablet (opsional, **bukan** QR dinamis).
- Metode non-tunai tidak memengaruhi kas laci.

## Shift

- Shift milik **satu perangkat** (bukan satu staf): staf boleh berganti di tengah shift dengan PIN, setiap transaksi mencatat staf yang membuatnya.
- **Open shift:** modal awal (`opening_cash`), staf pembuka, `opened_at`. Satu perangkat hanya punya satu shift terbuka.
- **Kas masuk/keluar:** nominal + alasan (mis. beli es batu). Kas keluar di atas batas outlet butuh PIN manajer.
- **Buka laci tanpa transaksi** ("No sale"): butuh PIN manajer, tercatat.
- **Close shift:**
  1. Kasir menghitung kas fisik (input per pecahan atau total).
  2. Sistem menghitung `expected_cash = opening_cash + tunai masuk - kembalian - refund tunai + kas masuk - kas keluar`.
  3. `difference = counted - expected` dicatat; selisih ≠ 0 wajib catatan.
  4. Ringkasan shift dicetak (total per metode, jumlah transaksi, void, refund, selisih).
  - **Blind close** (opsi outlet, default aktif): kasir tidak melihat `expected_cash` sebelum menginput hitungan.
- Shift tertutup immutable. Koreksi = event `shift_adjustment` oleh manajer/owner dengan alasan.
- Shift yang lupa ditutup melewati `business_date` tetap terbuka; aplikasi mengingatkan, laporan memakai `business_date` tiap transaksi.
- Open bill yang belum dibayar saat tutup shift: dipindah ke shift berikutnya di perangkat yang sama (peringatan di layar tutup shift).

## Setoran (backlog)

Pencatatan setoran kas ke bank/owner per hari: backlog setelah MVP.

## Test wajib

- `expected_cash` untuk kombinasi tunai, split tender, kembalian, refund tunai di shift lain, kas masuk/keluar.
- Tidak bisa membuat order tanpa shift terbuka; tidak bisa membuka dua shift di satu perangkat.
- Shift tertutup tidak bisa diubah; adjustment tercatat terpisah.
- Pembulatan tunai tidak mengubah dasar pajak.
