# PRINTING.md — Printer, struk, laci

## Hardware yang didukung (MVP)

| Jenis | Koneksi | Catatan |
|---|---|---|
| Printer thermal 58 mm (32 kolom) | Bluetooth SPP, USB | paling umum di kedai |
| Printer thermal 80 mm (48 kolom) | USB, LAN (TCP 9100), Bluetooth | restoran/dapur |
| Laci uang | lewat port RJ11 printer (perintah ESC/POS `ESC p`) | dibuka setelah bayar tunai, kas masuk/keluar, No sale |
| Scanner barcode | USB/Bluetooth HID (keyboard) | input ditangkap di layar register |
| Printer bawaan terminal POS Android (Sunmi, iMin, dan sejenisnya) | printer Bluetooth virtual yang menerima ESC/POS; SDK vendor bila tidak ada | **MVP** (keputusan #8, 2026-12-13) |
| Printer tanpa code page yang cocok / logo | ESC/POS **mode raster** (baris dicetak sebagai gambar) | cadangan otomatis/manual per printer, lebih lambat |
| Layar pelanggan terminal dua layar | Android Presentation API: total + QRIS statis outlet | setelah struk jalan |

## Hardware per edisi (setelah MVP)

| Jenis | Bahasa/koneksi | Edisi |
|---|---|---|
| Printer label (stiker cup) | **TSPL** lewat USB/Bluetooth/LAN | Counter |
| Printer per stasiun (dapur/bar) | ESC/POS LAN/USB | Table |
| Timbangan | serial/USB CDC, protokol per merek | Bakery |
| Printer khusus StarPRNT (tanpa emulasi ESC/POS) | StarPRNT | hanya bila ada permintaan |

EDC tidak diintegrasikan (aturan #5), hanya dicatat.

## Arsitektur

- Modul `core/printer` tiga lapis:
  - **Renderer**: model struk/tiket/label → baris teks/kolom/gambar per lebar kertas (`ReceiptRenderer`, `KitchenTicketRenderer`, `LabelRenderer`).
  - **Driver** (bahasa perintah): `EscPosDriver` (teks + raster), `TsplDriver` (label), `VendorDriver` per SDK terminal bila printer virtual ESC/POS tidak tersedia.
  - **Transport**: Bluetooth classic (SPP), USB host, TCP 9100, bawaan terminal.
- Kombinasi driver + transport dipilih di pengaturan printer; menambah merek baru = driver/transport baru, renderer tidak berubah.
- Tidak menjanjikan "semua printer": aplikasi punya **Test print** di pengaturan, dan daftar printer yang sudah diuji dipelihara di dokumen ini (bagian Printer teruji) sebagai yang dijanjikan ke merchant.
- Renderer murni (tanpa Android API) → bisa di-unit test dengan snapshot teks per lebar 32/48 kolom.
- Encoding teks: CP437/PC858 dengan transliterasi karakter non-ASCII; nama item dengan emoji/aksara non-Latin dibersihkan.
- Logo struk: bitmap monokrom diproses sekali saat pengaturan disimpan (raster `GS v 0`), maks lebar printer.
- Antrean cetak per printer (coroutine channel); gagal cetak tidak membatalkan transaksi, tampil "Struk tidak tercetak" + tombol Try again. Cetak ulang selalu bisa dari riwayat pesanan.

## Printer per perangkat

- Pengaturan printer disimpan **di perangkat** (bukan server): printer struk, printer dapur (opsional), lebar kertas, jumlah salinan, buka laci otomatis.
- Tiket dapur: hanya item + Varian + Tambahan + catatan + jumlah + nomor antrean + tipe pesanan, tanpa harga. Item yang ditambahkan ke open bill mencetak tiket tambahan; void item terkirim mencetak tiket "BATAL".
- Routing per kategori ke beberapa printer dapur: backlog.

## Printer teruji

Diisi saat P3 (merek, model, lebar, koneksi, driver, catatan). Kosong sampai ada uji fisik.

## Test wajib

- Snapshot struk 32 dan 48 kolom: nama panjang dibungkus, Tambahan, diskon, pajak inclusive/exclusive, split tender, pembulatan, SALINAN, REFUND.
- Angka rupiah selalu format `Rp25.000` (titik ribuan), rata kanan.
