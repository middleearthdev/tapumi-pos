# PRODUCT.md — Tapumi POS

Sumber kebenaran perilaku produk. Bila tidak tercakup di sini atau di dokumen domain (`ORDERS.md`, `PAYMENTS.md`, `OFFLINE_SYNC.md`), tanyakan ke founder.

## Masalah yang diselesaikan

Bisnis F&B kecil-menengah di Indonesia mencatat penjualan dengan nota tulis, kalkulator, atau aplikasi kasir yang terputus dari alat lain. Owner tidak tahu angka harian yang bisa dipercaya, selisih kas sulit dilacak, dan data pelanggan (loyalti Tapumi) terpisah dari data penjualan. Tapumi POS mencatat penjualan dengan cepat, tetap jalan saat internet putus, dan menjadi sumber data transaksi untuk produk Tapumi lain.

## Batas dengan Tapumi

Diputuskan 2027-01-01. Dua produk terpisah untuk merchant yang sama: bisa dipakai sendiri-sendiri, terhubung hanya lewat API resmi (`TAPUMI_INTEGRATION.md`). Tapumi POS mencatat penjualan hari ini, Tapumi membuat pelanggan datang lagi.

| Urusan | Pemilik |
|---|---|
| Pesanan, total, metode bayar, struk, shift & kas, laporan penjualan | Tapumi POS |
| Item, Varian, Tambahan, dan harga jual di kasir | Tapumi POS |
| Member, stempel, hadiah, voucher, kotak saran | Tapumi |
| Tampilan menu pelanggan: foto, label, alergen | Tapumi |

Fitur tidak diduplikasi: POS tidak membuat loyalti atau daftar member sendiri, Tapumi tidak mencatat transaksi.

## Target pengguna

- **Edisi POS** (diputuskan 2026-12-13, latar belakang `MARKET_RESEARCH.md` §4–5): satu inti, tiga edisi, satu outlet = satu edisi yang dipilih saat outlet dibuat. Satu APK untuk semua edisi (`ANDROID.md`).

| Edisi | Alur | Jenis usaha | Rilis |
|---|---|---|---|
| **Counter** | pesan & bayar dulu, nomor antrean | kedai kopi & minuman, makanan cepat saji, kedai dine-in kasual (open bill ringan di satu perangkat), prasmanan/warteg (harga terbuka) | **rilis pertama (MVP)** |
| Table | pesan di meja, bayar belakangan | cafe dine-in, rumah makan, restoran keluarga | setelah MVP |
| Bakery | etalase, barcode, pre-order + DP | toko roti, kue, pastry, frozen food | setelah Table |

- **Preset edisi Counter** (diputuskan 2026-12-13): dua kumpulan setelan bawaan di kode yang sama, dipilih per outlet di backoffice. Preset hanya mengisi setelan awal, bukan layar atau alur terpisah; owner tetap bisa mengubah setelannya satu per satu.

| Preset | Untuk | Setelan bawaan |
|---|---|---|
| **Cepat** | booth, jajanan, toko roti etalase tanpa pre-order, minuman sederhana | tanpa nomor antrean, tanpa tiket dapur, tanpa daftar pesanan; setelah bayar langsung kembali ke pesanan baru |
| **Dengan dapur** | kedai kopi, minuman racikan, makanan cepat saji | nomor antrean otomatis, tiket ke bar/dapur, daftar pesanan **Diproses → Siap → Diambil** untuk memanggil pelanggan |

- Toko roti yang hanya jualan dari etalase memakai Counter preset Cepat sejak rilis pertama; pre-order + DP, barcode, dan kedaluwarsa menunggu edisi Bakery.
- **Prinsip layar kasir (semua edisi):** jangan bertanya bila jawabannya selalu sama. Tipe pesanan hanya ditanyakan bila outlet mengaktifkan lebih dari satu tipe; nama/nomor pesanan hanya diminta bila outlet memakainya; setelah bayar kembali ke pesanan baru tanpa langkah tambahan.

- **Segmen awal:** F&B 1–5 outlet, 1–2 tablet kasir per outlet, **edisi Counter**.
- **Bukan target rilis pertama:** alur meja (denah, HP pelayan, open bill lintas tablet → edisi Table), pre-order & stok kedaluwarsa (→ edisi Bakery), restoran besar dengan KDS, franchise dengan pusat produksi, food court, catering, bisnis non-F&B. Retail baru dipertimbangkan setelah edisi Bakery terbukti; grocery dan grosir tidak direncanakan (2027-01-01).

## Peran

| Peran | Tempat | Masuk | Bisa |
|---|---|---|---|
| Owner | Web backoffice | Google / passkey (pola sama dengan Tapumi) | Semua outlet: menu, harga, pajak, diskon, staf, perangkat, laporan, langganan |
| Manajer | Aplikasi kasir (PIN) | Nama + PIN di perangkat kasir | Semua yang kasir bisa + **override**: refund, void item terkirim, diskon manual di atas batas, buka laci, koreksi shift; atur "Tidak tersedia" |
| Kasir | Aplikasi kasir (PIN) | Nama + PIN di perangkat kasir | Buka/tutup shift, buat pesanan, terima bayar, cetak struk, open bill, void sebelum bayar |

- Manajer di web backoffice: **keputusan terbuka** (lihat `ROADMAP.md`). Default: belum ada, manajer hanya di aplikasi kasir.
- Kasir tidak punya nomor WhatsApp atau email; hanya nama + PIN di perangkat yang sudah dipasang (sama dengan Tapumi).

## Fitur rilis pertama (MVP)

1. **Pairing perangkat kasir** ke satu outlet (QR dari backoffice) + login staf dengan PIN.
2. **Katalog per outlet:** kategori, item, Varian, grup Tambahan, harga, SKU/barcode opsional, "Tidak tersedia". Diatur di backoffice, tersalin ke perangkat setelah Publish.
2a. **Draf menu** (sama dengan Tapumi, 2026-12-29): tambah, ubah, hapus, dan urutkan item, kategori, atau grup Tambahan masuk ke draf outlet. Tablet tetap memakai menu lama sampai owner memilih **Publish**, yang mengirim semua perubahan sekaligus. **Discard draft** kembali ke menu yang sedang dipakai tablet. Harga baru juga menunggu Publish. "Tidak tersedia" pada item dan diskon siap pakai **langsung berlaku**, tanpa Publish. Menu tanpa item tidak bisa di-publish. Pilihan Tambahan yang ditandai tidak tersedia ikut draf, karena disimpan bersama grupnya.
2b. **Import from photo:** owner memilih atau memotret 1–5 foto menu; AI membaca kategori, item, deskripsi, Varian, dan harga, lalu hasilnya masuk ke draf (tidak pernah langsung ke tablet). Kategori bernama sama dipakai ulang, item yang sudah ada di kategori itu dilewati, item tanpa nama atau harga terbaca tidak dimasukkan dan jumlahnya disebutkan. Item baru kena pajak dan service charge. Tambahan tidak dibaca. Batas 10 import per jam per outlet.
3. **Layar kasir (register):** grid kategori + item, cari, scan barcode, keranjang, catatan item, jumlah, diskon.
4. **Tipe pesanan:** Dine in, Take away, diaktifkan per outlet; bila hanya satu yang aktif, kasir tidak ditanya. Nama/nomor pesanan bebas (mis. nama pelanggan atau nomor meja yang diketik kasir), opsional per outlet.
4a. **Preset Counter** Cepat / Dengan dapur (lihat Target pengguna). Preset Dengan dapur: nomor antrean otomatis per hari bisnis dan daftar pesanan Diproses → Siap → Diambil di perangkat (offline, tanpa layar dapur).
5. **Open bill:** simpan pesanan, tambah item, bayar belakangan (di perangkat yang sama, lihat `OFFLINE_SYNC.md`).
6. **Pembayaran:** Tunai (uang diterima + kembalian), QRIS statis, Debit/Kredit EDC, Transfer (dicatat manual); satu tagihan satu metode, dibayar penuh.
7. **Pajak & service charge** per outlet (PBJT/pajak restoran, service), harga termasuk/belum termasuk pajak.
8. **Struk** cetak (ESC/POS) dan **tiket dapur** opsional; cetak ulang struk.
9. **Shift & kas laci:** modal awal, kas masuk/keluar, tutup shift dengan hitung kas, selisih.
10. **Void & refund** dengan alasan + PIN manajer.
11. **Offline-first** dengan sinkron otomatis.
12. **Laporan di backoffice:** ringkasan harian, per metode bayar, per item/kategori, per shift/kasir, void & refund, export CSV.

## Di luar rilis pertama (backlog)

- Integrasi Tapumi (stempel dari transaksi, sinkron menu & "Tidak tersedia") → fase P5, `TAPUMI_INTEGRATION.md`.
- QRIS dinamis / payment gateway, EDC terintegrasi.
- Gabung bill, daftar dan denah meja. (Split bill per item dan pindah meja teks bebas sudah ada di Counter, lihat `ORDERS.md`.)
- Open bill dibagi antar beberapa tablet (butuh online atau LAN).
- Kitchen Display System (KDS), banyak printer per stasiun. Daftar pesanan Diproses/Siap di tablet kasir (preset Dengan dapur) **bukan** KDS dan masuk rilis pertama.
- Stok bahan & resep (inventory), pembelian, supplier.
- Promo otomatis (happy hour, beli X gratis Y), member diskon.
- Struk digital (WhatsApp/email), e-Faktur, integrasi akuntansi.
- Integrasi aplikasi pesan-antar dan pemesanan online.
- iPad / iOS.

## Paket & harga

**Keputusan terbuka.** Belum diputuskan apakah POS dijual terpisah, dibundel dengan Tapumi Standar, atau sebagai add-on per perangkat. Bahas dengan agen `jeffbozz` (`../cafely`). Billing teknis kemungkinan memakai pola Tapumi (langganan per outlet, Midtrans, tanpa refund, `../cafely/docs/ADMIN.md`).

## Copy & istilah

| Pakai | Jangan |
|---|---|
| Varian | Ukuran dan harga |
| Tambahan | Topping/Add-on/Modifier (di UI) |
| Tidak tersedia | Habis |
| Open bill | Bon, tagihan gantung |
| Shift, Open shift, Close shift | Sesi kasir |
| Kas masuk, Kas keluar | Petty cash |
| Selisih kas | Minus/plus |
| Void (sebelum bayar), Refund (setelah bayar) | Batal, Retur (untuk keduanya) |
| stempel | poin |
| owner | pemilik (di UI staf) |

Error dan konsekuensi tindakan selalu jelas, tanpa jargon teknis: "Pesanan sudah dibayar. Pakai Refund untuk mengembalikan uang."
