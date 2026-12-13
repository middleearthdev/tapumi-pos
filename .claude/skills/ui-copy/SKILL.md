---
name: ui-copy
description: Periksa dan tulis teks UI, struk, dan pesan error Tapumi POS dalam gaya Tapumi (judul/tombol Inggris, penjelasan Indonesia) dengan daftar istilah wajib (Varian, Tambahan, Tidak tersedia, Open bill, Void, Refund, stempel, owner). Gunakan setiap kali menulis atau mereview teks yang dilihat kasir, owner, atau pelanggan di struk.
---

# Copy UI Tapumi POS

Acuan gaya: `../cafely/docs/BRAND.md` dan `CLAUDE.md` → Bahasa UI. Daftar istilah: `docs/PRODUCT.md` → Copy & istilah.

## Aturan

- Judul halaman, tab, navigasi: Inggris Title Case (Orders, Shift, Reports, Devices).
- Tombol: Inggris sentence case, satu istilah per aksi: Charge, Pay, Save changes, Open shift, Close shift, Print receipt, Try again, Cancel, Delete, Discard.
- Deskripsi, helper, validasi, empty state, error, isi struk: Indonesia, sapaan "kamu", singkat, "tidak" (bukan "nggak").
- Istilah wajib: Varian, Tambahan, Tidak tersedia (bukan "Habis"), Open bill, Void (sebelum bayar), Refund (setelah bayar), stempel (bukan poin), owner (bukan pemilik) di UI staf.
- Error menyebut apa yang terjadi + apa yang bisa dilakukan: "Struk tidak tercetak. Cek printer, lalu Try again." / "Pesanan sudah dibayar. Pakai Refund untuk mengembalikan uang."
- Status offline tidak menakutkan: "Offline. Penjualan tetap tersimpan dan akan dikirim otomatis."
- Uang `Rp25.000` (titik ribuan, tanpa spasi, tanpa ",00").
- Jangan menyebut merek aplikasi kasir atau pihak ketiga lain; nama metode bayar umum (QRIS, Debit, Kredit, Transfer) boleh.
- Nama "Tapumi POS" belum final: jangan dipakai di copy yang akan tampil ke pelanggan atau di produk Tapumi.

## Cara mereview

Daftar setiap string yang melanggar dengan usulan pengganti; tandai yang mengubah makna untuk dikonfirmasi.
