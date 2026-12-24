# ORDERS.md — Pesanan, harga, pajak, struk

## Siklus pesanan

```
draft ──► open (Open bill, disimpan) ──► paid (ditutup)
  │            │
  └────────────┴──► voided (sebelum bayar, wajib alasan)
paid ──► refund (sebagian/penuh, event terpisah, PIN manajer)
```

- `draft`: keranjang di layar, belum disimpan. Hilang bila aplikasi ditutup? **Tidak**: keranjang aktif disimpan di Room agar aplikasi crash tidak menghilangkan pesanan.
- `open`: Open bill; boleh tambah/kurangi item. Mengurangi item yang sudah tercetak ke dapur = **void item** (alasan + PIN manajer). **Dibangun (P3):** `order_lines.kitchenQty` di Room mencatat jumlah yang sudah dicetak ke dapur (hanya preset Dengan dapur). Simpan Open bill atau lunas mengirim selisih `qty − kitchenQty` (tiket pertama biasa, berikutnya "TAMBAHAN"). Mengurangi di bawah `kitchenQty` ditolak `SentToKitchen` dan lewat `voidSentItem`: alasan + PIN manajer, override `void_item`, tiket "BATAL" untuk jumlah yang dibatalkan.
- `paid`: total terbayar ≥ total tagihan. Setelah `paid`, order dan barisnya **immutable**.
- `voided`: seluruh order batal sebelum bayar. Tidak dihitung penjualan, tetap tampil di laporan void.
  - Keranjang yang belum bernomor (belum pernah disimpan sebagai Open bill atau dibayar) cukup dibuang, tanpa alasan dan tanpa jejak.
  - Order bernomor wajib alasan (pilihan cepat: Pelanggan batal, Salah input, Pesanan uji, atau teks bebas). PIN manajer tidak wajib untuk void order yang belum ke dapur; order yang sudah ke dapur **wajib** PIN manajer (dibangun P3) dan dapur menerima tiket "BATAL" untuk semua yang sudah dicetak. Persetujuannya dicatat di `voidApprovedBy`.
- **Refund** tidak mengubah order: membuat `refunds` + `refund_lines` (item & jumlah, atau nominal), metode pengembalian, alasan, staf, manajer yang menyetujui. Refund tunai mengurangi kas laci shift yang sedang berjalan, bukan shift asal.
  - Bisa **per item** (jumlah per baris) atau **nominal**, boleh bertahap; total refund tidak pernah melebihi yang dibayar (total + pembulatan tunai).
  - Nilai per item: jumlah yang dibayar dibagi ke baris menurut harga bersih plus service dan pajak baris itu sendiri, dijumlah tepat sampai rupiah terakhir (`Refunds.shares`). Mengembalikan 3 buah satu per satu sama nilainya dengan sekaligus.
  - Refund nominal lebih dulu mengurangi sisa: refund item berikutnya dibatasi sisa itu.
  - Refund tunai **tidak** dibulatkan ke pecahan tunai; nilainya persis bagian yang dibayar.
  - Selalu butuh shift terbuka, alasan, dan PIN manajer/owner (tercatat sebagai override `refund`), semuanya jalan offline. Refund masuk `business_date` dan shift saat uang dikembalikan.
  - **Struk dari tablet lain:** kasir mengetik nomor struk lengkap di Receipts lalu menekan Search other tablets. Tablet mengambil penjualan itu beserta semua refund-nya dari server (`GET /v1/device/sales`), jadi langkah ini **butuh internet**. Refund keluar dari laci shift yang sedang terbuka di tablet yang melakukan refund; penjualannya tidak dihitung ke shift itu.
  - Untuk struk milik tablet itu sendiri, refund dari tablet lain juga diambil dulu bila online (maksimal 3 detik). Saat offline refund tetap jalan dengan data lokal; bila ternyata sudah di-refund di tablet lain, server menandai `refund_exceeds_paid`.

## Baris pesanan

Setiap `order_line` menyimpan **snapshot**: `item_id`, `variant_id`, nama item, nama Varian, harga satuan, Tambahan yang dipilih (nama + harga), jumlah, catatan, diskon baris, kategori (untuk laporan), flag kena pajak/service. Perubahan katalog tidak mengubah baris lama.

- Varian: tepat satu (item tanpa Varian = satu Varian bernama kosong, sama dengan Tapumi).
- Tambahan: grup dengan `min`/`max` pilihan (mis. "Level gula" wajib 1, "Topping" 0–3), harga ≥ 0.
- Harga satuan baris = harga Varian + jumlah harga Tambahan.
- Jumlah: bilangan bulat ≥ 1 (item berat/desimal: belum didukung).

## Urutan perhitungan (per order)

Semua nilai `int64` rupiah. Default per outlet, dapat diubah owner di backoffice → Settings → Tax & service.

1. `gross` = Σ (harga satuan × jumlah) per baris.
2. Diskon baris (persen/nominal) → `line_net`. Diskon order (persen/nominal) dibagi proporsional ke baris kena pajak dan tidak kena pajak (sisa pembulatan ke baris terbesar), agar dasar pajak benar.
3. `subtotal` = Σ `line_net`.
4. `service` = `round(subtotal_kena_service × service_rate)`, bila service aktif.
5. `tax` = `round((subtotal_kena_pajak + service_bila_kena_pajak) × tax_rate)`.
6. `total` = `subtotal + service + tax`.
7. **Pembulatan tunai** (opsional per outlet, ke Rp100/Rp500/Rp1.000, ke bawah/terdekat) dihitung saat bayar tunai saja, dicatat sebagai `rounding_amount` terpisah, tidak mengubah `total` pajak.

- `round` = pembulatan setengah ke atas ke rupiah, sekali per komponen per order (bukan per baris), diimplementasikan satu kali di `core/money` (Go) dan `core/money` (Kotlin) dengan **test vektor yang sama** di kedua bahasa (`testdata/pricing_vectors.json`).
- Tarif disimpan dalam **basis poin** (`int`, 1000 = 10%), tidak pernah float.
- **Harga termasuk pajak** (opsi outlet): harga menu sudah termasuk pajak (dan service bila dipilih). Pajak dihitung mundur: `tax = total_kena_pajak - round(total_kena_pajak × 10000 / (10000 + tax_rate))`. Struk tetap menampilkan rincian.
- Pajak restoran di Indonesia umumnya **PBJT makanan dan/atau minuman** (UU 1/2022 HKPD, tarif maks 10%, ditetapkan Perda), bukan PPN. Apakah service charge masuk dasar pengenaan bisa berbeda per daerah: karena itu `service_taxable` adalah opsi outlet (default ya). **Perlu konfirmasi konsultan pajak sebelum rilis.**
- Label pajak di struk diatur owner (mis. "PB1 10%", "PBJT 10%").

## Diskon

- Preset diskon dari backoffice (nama, persen/nominal, berlaku per item/order). Kasir boleh memakai preset tanpa PIN.
  - Dibuat owner di Menu → Discounts, sampai ke tablet lewat pull. Nama preset disalin ke order atau baris (`order_discount_name`, `discount_name`) dan tercetak di struk; preset yang diubah atau dihapus tidak mengubah pesanan yang sudah memakainya.
- Diskon manual oleh kasir: sampai batas outlet (default 0 = selalu butuh PIN manajer).
- Diskon tidak boleh membuat baris/order negatif.
- Promo otomatis: backlog.

## Pindah meja dan split bill

- **Pindah meja** = mengganti nama atau nomor meja (teks bebas) di Open bill lewat Move table. Nomor struk tidak berubah. Tidak ada daftar meja di edisi Counter.
- **Split bill** per item: kasir memilih item, atau sebagian jumlahnya, yang pindah ke Open bill baru. Bill baru punya nomor struk, nomor antrean, pajak, dan pembayaran sendiri. Minimal satu item harus tersisa di bill asal.
  - Ini satu-satunya cara patungan: tiap bill dibayar penuh dengan satu metode (`PAYMENTS.md`).
  - Diskon persen ikut ke kedua bill. Diskon rupiah (baris dan order) dibagi menurut nilai item, sisa pembulatan tetap di bill asal, jadi total diskon kedua bill sama dengan sebelumnya.
  - Jumlah yang sudah ke dapur ikut pindah lebih dulu; tidak ada item yang tercetak dua kali sebagai pesanan baru.
  - Baris yang pindah mendapat ID baru, karena baris lama masih ada di server sampai snapshot bill asal diterima.
- Keduanya jalan offline. Di preset Dengan dapur, item yang sudah dikirim dicetak sebagai tiket "PINDAH" (dari nomor/nama lama ke yang baru).
- Test: `BillAndShiftTest`.

## Nomor struk

- Format: `{deviceCode}-{yymmdd}-{seq}` mis. `A1-261213-0042`.
  - `deviceCode`: 2 karakter unik per outlet, dibagikan server saat pairing.
  - `yymmdd`: `business_date` outlet, bukan tanggal kalender.
  - `seq`: urut per perangkat per `business_date`, mulai 0001, dibuat **di perangkat** (offline).
- Unik per outlet tanpa koordinasi server; constraint unique `(outlet_id, receipt_no)` di server sebagai pagar.
- Nomor antrean/pesanan pendek untuk pelanggan (opsional, mis. "#42") = `seq` harian, dicetak besar di struk dan tiket dapur.
- Nomor dibagikan saat order **keluar dari draft**: disimpan sebagai Open bill atau menerima pembayaran pertama. Keranjang yang dibuang tidak memakan nomor.
- Preset **Dengan dapur**: order yang lunas masuk daftar Orders **Diproses → Siap → Diambil** (`prepStatus`), satu ketukan per langkah; salah ketuk bisa dikembalikan (Back di kartu Siap, Undo 8 detik setelah Picked up). Kartu menampilkan item, Varian, Tambahan, catatan, dan lama tunggu (kuning ≥ 10 menit, merah ≥ 20 menit sejak bayar). Status ini boleh berubah setelah order `paid` karena bukan data uang. Preset **Cepat**: tanpa daftar, setelah bayar langsung kembali ke pesanan baru dengan banner kembalian.

## Struk

Isi minimum: nama bisnis + outlet, alamat, NPWPD/nomor pajak daerah bila diisi, nomor struk, tanggal & jam lokal, kasir, tipe pesanan + nama/nomor, baris (jumlah × nama, Varian, Tambahan, harga), subtotal, diskon, service, pajak (label + tarif), total, pembulatan, pembayaran per metode, kembalian, footer bebas owner. "Powered by Tapumi" kecil di bawah (bisa dimatikan? **keputusan terbuka**).

- Cetak ulang ditandai "SALINAN".
- Struk refund dan void dicetak dengan judul jelas ("REFUND", "VOID").

## Test wajib

- Vektor perhitungan: tanpa pajak, pajak exclusive, inclusive, service kena/tidak kena pajak, diskon order proporsional dengan baris tidak kena pajak, pembulatan tunai, jumlah besar (tidak overflow).
- Order `paid` tidak bisa diubah (Go + Kotlin + constraint DB).
- Void item terkirim butuh override; refund > sisa yang bisa direfund ditolak.
- Nomor struk berganti di `business_date` baru (04:00 lokal), bukan tengah malam.
- Vektor bersama ada di `testdata/pricing_vectors.json` (dibuat oleh `testdata/pricing_ref.py`) dan `testdata/bizday_vectors.json`; Go (`internal/core/money`, `internal/core/bizday`) dan Kotlin (`core/money`) membaca file yang sama.
