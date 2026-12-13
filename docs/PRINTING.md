# PRINTING.md — Printer, struk, laci

## Hardware yang didukung (MVP)

| Jenis | Koneksi | Catatan |
|---|---|---|
| Printer thermal 58 mm (32 kolom) | Bluetooth SPP, USB | paling umum di kedai |
| Printer thermal 80 mm (48 kolom) | USB, LAN (TCP 9100), Bluetooth | restoran/dapur |
| Laci uang | lewat port RJ11 printer (perintah ESC/POS `ESC p`) | dibuka setelah bayar tunai, kas masuk/keluar, No sale |
| Scanner barcode | USB/Bluetooth HID (keyboard) | input ditangkap di layar register |
| Printer bawaan tablet POS Android (Sunmi-type) | SDK vendor | **keputusan terbuka**, setelah MVP |

## Arsitektur

- Modul `core/printer`: `ReceiptRenderer` (model struk → daftar baris teks/kolom per lebar kertas) terpisah dari `PrinterTransport` (Bluetooth, USB, TCP) dan `EscPosEncoder`.
- Renderer murni (tanpa Android API) → bisa di-unit test dengan snapshot teks per lebar 32/48 kolom.
- Encoding teks: CP437/PC858 dengan transliterasi karakter non-ASCII; nama item dengan emoji/aksara non-Latin dibersihkan.
- Logo struk: bitmap monokrom diproses sekali saat pengaturan disimpan (raster `GS v 0`), maks lebar printer.
- Antrean cetak per printer (coroutine channel); gagal cetak tidak membatalkan transaksi, tampil "Struk tidak tercetak" + tombol Try again. Cetak ulang selalu bisa dari riwayat pesanan.

## Printer per perangkat

- Pengaturan printer disimpan **di perangkat** (bukan server): printer struk, printer dapur (opsional), lebar kertas, jumlah salinan, buka laci otomatis.
- Tiket dapur: hanya item + Varian + Tambahan + catatan + jumlah + nomor antrean + tipe pesanan, tanpa harga. Item yang ditambahkan ke open bill mencetak tiket tambahan; void item terkirim mencetak tiket "BATAL".
- Routing per kategori ke beberapa printer dapur: backlog.

## Test wajib

- Snapshot struk 32 dan 48 kolom: nama panjang dibungkus, Tambahan, diskon, pajak inclusive/exclusive, split tender, pembulatan, SALINAN, REFUND.
- Angka rupiah selalu format `Rp25.000` (titik ribuan), rata kanan.
