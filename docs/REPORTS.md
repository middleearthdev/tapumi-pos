# REPORTS.md — Laporan

Semua laporan per **`business_date`** outlet dan zona waktu outlet. Data dari tabel ringkasan (`ARCHITECTURE.md` → Laporan).

## Backoffice → Reports

| Laporan | Isi |
|---|---|
| Summary | penjualan kotor, diskon, penjualan bersih, service, pajak, total, jumlah transaksi, rata-rata per transaksi, refund, void; banding periode sebelumnya |
| Sales by item | qty & penjualan bersih per item/Varian/kategori |
| Payment methods | total per metode, termasuk selisih tunai |
| Shifts | per shift: perangkat, staf, modal, tunai seharusnya, dihitung, selisih, catatan |
| Voids & refunds | per staf, alasan, penyetuju override |
| Hourly | penjualan per jam lokal (untuk jadwal staf) |

- Rentang tanggal, filter outlet (owner multi-outlet), export CSV (UTF-8, pemisah koma, angka tanpa format).
- Laporan pajak: total dasar pengenaan + pajak per bulan per outlet, untuk lapor PBJT.
- Data yang belum tersinkron tidak tampil; banner "n perangkat belum sinkron sejak …" bila ada perangkat dengan `last_sync_at` lama.

## Di aplikasi kasir

- Ringkasan shift berjalan (lokal, offline) dan riwayat pesanan perangkat (cari nomor struk, cetak ulang, refund).
- Laporan lintas perangkat hanya di backoffice.
