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

## Dibangun (P3)

- `core/printer` (JVM murni): `ReceiptRenderer`, `KitchenTicketRenderer`, `ShiftSummaryRenderer`, `TestPageRenderer` → `PrintJob` (baris sudah pas lebar kertas) → `EscPos` (teks: rata, tebal, ukuran ganda, potong, laci `ESC p 0 25 250`) atau `EscPosRaster` (`GS v 0` per pita 128 baris). Teks dibersihkan ke ASCII (aksen dibuang, tanda kutip/elipsis diganti, emoji dihapus), jadi tidak ada perintah code page.
- `core/printer-android`: `LanTransport` (TCP, timeout 5 detik), `BluetoothTransport` (SPP; printer bawaan terminal POS dipilih dari perangkat Bluetooth yang dipasangkan), `UsbTransport` (kelas printer, bulk OUT, minta izin USB sekali); `Rasterizer` menggambar job dengan font monospace di lebar titik kertas (384/576). `Printers` = satu antrean (mutex) per printer; gagal → `lastFailure` untuk banner "Struk tidak tercetak" + Try again, transaksi tidak tersentuh.
- Pengaturan per perangkat (`PrinterSettingsStore`, SharedPreferences, tidak ikut backup): printer struk, cetak otomatis (default ya), buka laci saat bayar tunai dan kas masuk/keluar (default ya), tiket dapur Off / printer struk (default) / printer lain, lebar 58/80, mode raster per printer. Layar Settings → Printer dengan Test print.
- Kapan mencetak: lunas → struk (bila otomatis) dengan laci bila ada tender tunai; preset Dengan dapur → tiket dapur untuk item yang belum dicetak saat Open bill disimpan atau order lunas; tutup shift → ringkasan shift; tab Receipts → cetak ulang "SALINAN" (order void tercetak "VOID"); Open drawer (No sale) → laci saja; refund → struk "REFUND" (selalu dicetak, menyebut nomor struk asal), laci dibuka bila tunai.
- Open bill: simpan berikutnya dan pelunasan hanya mencetak item yang belum dicetak sebagai tiket "TAMBAHAN"; void item atau void order yang sudah ke dapur mencetak tiket "BATAL" (lihat `ORDERS.md` → Status order, kolom Room `kitchenQty`).
- Pindah meja dan split bill mencetak tiket "PINDAH" untuk item yang sudah ke dapur, dengan nomor/nama lama dan baru.
- Alamat, header, dan footer struk dicetak per baris seperti yang ditulis owner; beberapa baris kosong berurutan menjadi satu (`Layout.paragraph`).
- Nama outlet di struk dan REFUND dicetak ukuran biasa dan tebal; ukuran ganda hanya untuk nomor antrean dan tanda SALINAN/VOID/REFUND.
- **Susunan item** di struk dipilih per outlet (`receipt_item_layout`): `compact` (Ringkas, default: `2x Nama, Varian` + total), `detailed` (Rinci: nama satu baris penuh, `2 x harga satuan` di bawah), `itemized` (Tambahan terpisah: harga Tambahan berbayar × jumlah di kolom kanan; harga item tanpa Tambahan). Hanya tampilan: total tidak berubah. Struk refund dan tiket dapur tidak ikut.
- **Preview struk** di backoffice → Settings → Receipt (`web/backoffice/lib/receipt.ts`) meniru `ReceiptRenderer`, `Layout`, dan `LogoLoader` untuk 58 dan 80 mm. Isi atau tata letak struk berubah → ubah keduanya; hitungannya diuji dengan `testdata/pricing_vectors.json`.
- Logo struk (PNG/JPEG dari backoffice → Settings) dicetak di atas struk penjualan, SALINAN, dan REFUND, tidak di tiket dapur atau ringkasan shift: maks. 60% lebar kertas dan 160 titik tinggi, hitam putih (Floyd-Steinberg), dikirim sebagai `GS v 0` juga di mode teks. File tidak terbaca → struk tercetak tanpa logo (`LogoLoaderTest`, `EscPosTest`).
- **Belum:** SDK vendor terminal tanpa printer Bluetooth virtual, printer label TSPL.
- Test: `RendererTest` (snapshot 32 kolom, 48 kolom SALINAN + pajak termasuk + laci, semua baris muat di kedua lebar, ASCII, tarif), `EscPosTest` (byte perintah, raster), `PrintersTest` (Try again, tanpa printer, raster), `PrintDocsTest` (emulator: jualan di Room → struk, tiket, ringkasan shift; raster 576 titik), `LanTransportTest` (emulator: printer 9100 palsu).

## Printer teruji

Diisi saat uji fisik (merek, model, lebar, koneksi, driver, catatan). **Belum ada printer fisik yang diuji**; semua uji P3 memakai emulator dan printer TCP palsu.

## Test wajib

- Snapshot struk 32 dan 48 kolom: nama panjang dibungkus, Tambahan, diskon, pajak inclusive/exclusive, pembulatan, SALINAN, REFUND.
- Angka rupiah selalu format `Rp25.000` (titik ribuan), rata kanan.
