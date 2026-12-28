# PAYMENTS.md — Pembayaran, shift, kas laci

## Prinsip

- Rilis pertama **tanpa payment gateway**. Semua metode non-tunai **dicatat** oleh kasir setelah pelanggan membayar di luar aplikasi (scan QRIS statis outlet, gesek di EDC bank, transfer).
- Aplikasi tidak pernah meminta, menampilkan, atau menyimpan data kartu (nomor, CVV, PIN). Nomor referensi EDC/QRIS (approval code, 4–12 karakter) opsional.
- **Satu order dibayar penuh dengan satu metode.** Tidak ada bayar sebagian atau campur metode (keputusan founder 2026-12-24: hampir tidak pernah dipakai dan membingungkan kasir). Pelanggan yang patungan memakai Split bill per item (`ORDERS.md`).

## Metode

| Kode | Label UI | Catatan |
|---|---|---|
| `cash` | Tunai | Input uang diterima, tombol nominal cepat (pas, 50rb, 100rb), kembalian otomatis; pembulatan tunai bila aktif |
| `qris_static` | QRIS | Kasir konfirmasi setelah melihat notifikasi masuk di HP/merchant app; referensi opsional |
| `card_debit` | Debit | EDC terpisah; referensi opsional |
| `card_credit` | Kredit | EDC terpisah; referensi opsional |
| `transfer` | Transfer | Referensi opsional |
| `other` | nama dari owner | Metode tambahan buatan owner (mis. voucher kertas) |

- Owner mengaktifkan metode per outlet (`payment_methods`, minimal satu). Metode `other` belum dibuat di P2.
- **Nominal:** hanya tunai yang boleh lebih dari tagihan (kembalian); tunai yang kurang ditolak. Non-tunai selalu sebesar tagihan, jadi kasir tidak mengetik nominal. Pembulatan tunai dicatat sebagai `rounding_amount` di order. Skema `payments` dan server tetap menerima beberapa baris per order, supaya penjualan dari versi lama tidak pernah ditolak.
- Nominal cepat tunai: uang pas, lalu pembulatan ke atas ke Rp1.000, Rp5.000, Rp10.000, Rp50.000, Rp100.000 yang lebih besar dari sisa (maksimal 4 tombol, tanpa duplikat).
- Nomor referensi non-tunai opsional, huruf dan angka saja, maksimal 12 karakter (cukup untuk 4 digit terakhir atau nomor approval EDC, bukan nomor kartu). QRIS statis: owner bisa upload gambar QRIS outlet untuk ditampilkan di layar pelanggan/tablet (opsional, **bukan** QR dinamis). **Dibangun:** upload di backoffice → Settings (PNG/JPEG, maks. 1 MB dan 2000 px); tablet mengunduhnya setelah pull, mencocokkan SHA-256, lalu menampilkannya di layar bayar saat QRIS dipilih, juga saat offline. Gambar yang sudah diganti owner tidak pernah ditampilkan lagi, walau unduhan penggantinya gagal.
- Metode non-tunai tidak memengaruhi kas laci.

## Shift

- Shift milik **satu perangkat** (bukan satu staf): staf boleh berganti di tengah shift dengan PIN, setiap transaksi mencatat staf yang membuatnya.
- **Open shift:** modal awal (`opening_cash`), staf pembuka, `opened_at`. Satu perangkat hanya punya satu shift terbuka.
- **Kas masuk/keluar:** nominal + alasan (mis. beli es batu). Kas keluar di atas batas outlet (`cash_out_limit`, default Rp100.000) butuh PIN manajer.
- **Buka laci tanpa transaksi** ("No sale"): butuh PIN manajer, tercatat. **Dibangun (P3):** tombol Open drawer di tab Shift → alasan → PIN manajer/owner → `cash_movements` jenis `no_sale` nominal 0 + override `no_sale`, lalu perintah laci ke printer struk. Tidak mengubah kas yang seharusnya.
- **Close shift:**
  1. Kasir menghitung kas fisik (input per pecahan atau total).
  2. Sistem menghitung `expected_cash = opening_cash + tunai masuk - kembalian - refund tunai + kas masuk - kas keluar`.
  3. `difference = counted - expected` dicatat; selisih ≠ 0 wajib catatan.
  4. Ringkasan shift dicetak (total per metode, jumlah transaksi, void, refund, selisih).
  - **Blind close** (opsi outlet, default aktif): kasir tidak melihat `expected_cash` sebelum menginput hitungan.
- Shift tertutup immutable. Koreksi = event `shift_adjustment` oleh manajer/owner dengan alasan.
  - **Dibangun:** Past shifts (tab Shift dan layar Open shift) menampilkan 30 shift terakhir yang ditutup di tablet itu. Manajer mengisi uang tunai yang benar; yang disimpan adalah selisihnya terhadap hitungan sebelumnya, plus alasan dan PIN. Jalan offline, boleh lebih dari sekali.
  - Baris shift, termasuk selisih saat ditutup, tidak berubah. Laporan menampilkan selisih awal, koreksi, dan selisih akhir.
- Shift yang lupa ditutup melewati `business_date` tetap terbuka; aplikasi mengingatkan, laporan memakai `business_date` tiap transaksi.
- Open bill yang belum dibayar saat tutup shift: dipindah ke shift berikutnya di perangkat yang sama saat shift baru dibuka (peringatan di layar tutup shift: backlog).
- Di P2 tunai masuk dihitung bersih (`payments.amount` tunai = bagian tagihan yang dibayar tunai, kembalian sudah dikurangkan), jadi `expected_cash = opening_cash + tunai bersih - refund tunai + kas masuk - kas keluar`. Vektor bersama: `testdata/cash_vectors.json`.
- Refund (P4) dicatat dengan metode pengembaliannya sendiri; hanya refund **tunai** yang mengurangi `expected_cash`, di shift tempat uangnya keluar. Refund non-tunai dikembalikan staf lewat EDC/transfer lalu dicatat; aplikasi tidak memindahkan uang.
- Persetujuan manajer: pilih nama manajer/owner yang punya PIN di perangkat, masukkan PIN, diverifikasi **offline** dengan hash yang sama seperti login staf (kunci 15 menit setelah 5 salah). Setiap persetujuan tercatat di `overrides` (aksi, entitas, peminta, penyetuju).

## Setoran (backlog)

Pencatatan setoran kas ke bank/owner per hari: backlog setelah MVP.

## Test wajib

- `expected_cash` untuk kombinasi tunai, non-tunai, kembalian, refund tunai di shift lain, kas masuk/keluar.
- Tidak bisa membuat order tanpa shift terbuka; tidak bisa membuka dua shift di satu perangkat.
- Shift tertutup tidak bisa diubah; adjustment tercatat terpisah (`BillAndShiftTest`, `TestShiftAdjustmentLeavesTheClosedShiftAndCountsInReports`).
- Pembulatan tunai tidak mengubah dasar pajak.
- Di P2 tercakup oleh `core/order` (`OrderRulesTest`), `core/sales` (`SalesDayTest`, satu hari jualan di emulator) dan pagar SQLite (`SalesGuardsTest`).
