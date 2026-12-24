# REPORTS.md — Laporan

Semua laporan per **`business_date`** outlet dan zona waktu outlet. Data dari tabel ringkasan (`ARCHITECTURE.md` → Laporan).

## Backoffice → Reports

| Laporan | Isi |
|---|---|
| Summary | penjualan kotor, diskon, penjualan bersih, service, pajak, total, jumlah transaksi, rata-rata per transaksi, refund, void; banding periode sebelumnya |
| Sales by item | qty & penjualan bersih per item/Varian/kategori |
| Payment methods | total per metode, termasuk selisih tunai |
| Shifts | per shift: perangkat, staf, modal, tunai seharusnya, dihitung, selisih, catatan, koreksi setelah tutup, selisih akhir, alasan dan penyetuju koreksi |
| Voids & refunds | per staf, alasan, penyetuju override |
| Hourly | penjualan per jam lokal (untuk jadwal staf) |

- Rentang tanggal, filter outlet (owner multi-outlet), export CSV (UTF-8, pemisah koma, angka tanpa format).
- Laporan pajak: total dasar pengenaan + pajak per bulan per outlet, untuk lapor PBJT.
- Data yang belum tersinkron tidak tampil; banner "n perangkat belum sinkron sejak …" bila ada perangkat dengan `last_sync_at` lama.

## Definisi angka (dibangun P4)

- **Endpoint:** `GET /v1/backoffice/reports/{summary,items,payments,shifts,voids-refunds,hourly,tax}?from&to&outletId`, sesi owner, rentang maksimal 366 hari. Export CSV dibuat di browser dari data yang sama; sel teks yang diawali `= + - @` diberi apostrof agar tidak dijalankan sebagai formula.
- **Diterima setelah refund** = total + pembulatan tunai - refund. **Rata-rata** = (total + pembulatan tunai) / jumlah transaksi, sebelum refund.
- **Refund** dihitung pada hari uangnya dikembalikan, bukan hari penjualan; hari penjualan tidak pernah berubah.
- **Sales by item** tidak dikurangi refund.
- **Tax** menampilkan refund terpisah dan **tidak** mengurangi pajak. Perlakuan refund untuk PBJT menunggu konfirmasi konsultan pajak.
- **Banner:** perangkat tanpa sinkron > 24 jam, atau yang punya baris ditolak server.

## Di aplikasi kasir

- Ringkasan shift berjalan (lokal, offline) dan riwayat pesanan perangkat di tab Receipts: This shift / All shifts (200 terakhir), cari nomor struk atau nama di semua shift, cetak ulang, refund.
- Laporan lintas perangkat hanya di backoffice.
