---
name: receipt-printing
description: Bangun atau ubah struk, tiket dapur, ringkasan shift, dan perintah laci untuk printer thermal ESC/POS (58 mm/32 kolom, 80 mm/48 kolom) di aplikasi kasir Tapumi POS. Gunakan saat menyentuh core/printer, isi struk, atau koneksi printer Bluetooth/USB/LAN.
---

# Cetak struk

Baca `docs/PRINTING.md` dan `docs/ORDERS.md` → Struk.

## Lapisan

1. **Model** (`ReceiptModel`, `KitchenTicketModel`, `ShiftSummaryModel`): data murni dari order/shift, termasuk snapshot nama & harga.
2. **Renderer** (murni Kotlin): model + lebar kolom → daftar `Line` (teks kiri/kanan, rata tengah, tebal, besar, garis, spasi, logo). Bungkus nama panjang; angka rata kanan; format `Rp25.000`.
3. **Encoder** ESC/POS: `Line` → byte (init `ESC @`, align `ESC a`, bold `ESC E`, ukuran `GS !`, potong `GS V`, laci `ESC p 0 25 250`), codepage dengan transliterasi.
4. **Transport**: Bluetooth SPP, USB, TCP 9100; antrean per printer, timeout, retry manual.

## Aturan

- Gagal cetak tidak pernah membatalkan atau mengubah transaksi; tampil "Struk tidak tercetak" + Try again.
- Cetak ulang ditandai "SALINAN"; refund "REFUND"; void "VOID"; tiket dapur pembatalan "BATAL".
- Tiket dapur tanpa harga; berisi nomor antrean, tipe pesanan, label, item, Varian, Tambahan, catatan.
- Teks struk Bahasa Indonesia; label pajak dari pengaturan outlet.
- Laci hanya dibuka untuk bayar tunai, kas masuk/keluar, dan No sale (override).

## Test

Snapshot teks renderer untuk 32 dan 48 kolom (nama panjang, Tambahan, diskon, inclusive/exclusive, split tender, pembulatan, SALINAN, REFUND) + test byte encoder untuk perintah dasar. Catat di laporan bila belum diuji di printer fisik.
