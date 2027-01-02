# Panduan owner

Semua pengaturan dilakukan di web backoffice. Tablet kasir mengambil perubahan saat online, dan pesanan yang sudah dibuat tidak ikut berubah.

**Urutan menyiapkan outlet baru:** [masuk](#1-masuk) → [atur outlet](#2-atur-outlet) → [isi menu](#3-isi-menu) → [tambah manajer dan kasir](#4-tambah-manajer-dan-kasir) → [pasang tablet](#5-pasang-tablet) → [pasang printer](#6-pasang-printer) → coba satu transaksi.

## 1. Masuk

Buka backoffice, lalu pilih **Sign in with Google**. Pakai akun Google yang didaftarkan tim Tapumi sebagai owner; akun lain ditolak.

![Halaman masuk](images/web-login.webp)

## 2. Atur outlet

Buka **Settings**. Setelah mengubah isian, pilih **Save changes**. Gambar QRIS dan logo langsung tersimpan saat diupload.

### Outlet dan pajak

![Outlet dan pajak](images/web-settings-outlet.webp)

| Isian | Penjelasan |
|---|---|
| Business day starts at | Penjualan sebelum jam ini masuk ke hari sebelumnya. Cocok untuk outlet yang tutup lewat tengah malam |
| Tax label, Tax rate | Nama pajak di struk dan tarifnya, maksimal 10%. Isi label tanpa angka, misalnya "PBJT", karena tarif dicetak otomatis |
| Harga menu sudah termasuk pajak | Nyalakan bila harga di menu sudah harga akhir |
| Service charge | Isi 0 bila tidak dipakai |
| Tax number | NPWPD, opsional |

Aturan pajak bisa berbeda per daerah. Tanyakan ke konsultan pajak bila ragu.

### Alur kasir

![Pengaturan kasir](images/web-settings-register.webp)

| Isian | Penjelasan |
|---|---|
| Counter preset | **Cepat:** tanpa antrean, setelah bayar langsung kembali ke pesanan baru. **Dengan dapur:** nomor antrean, tiket dapur, dan papan pesanan |
| Order name | Apakah kasir mengisi nama pelanggan atau nomor meja |
| Order types | Kasir hanya ditanya bila lebih dari satu aktif |
| Payment methods | Matikan metode yang tidak dipakai outlet |
| Lock after idle | Tablet terkunci setelah tidak dipakai sekian menit |
| PIN per transaksi | Tablet terkunci setelah setiap pembayaran. Berguna bila satu tablet dipakai beberapa kasir |
| QRIS image | Gambar QRIS statis outlet, tampil di tablet saat kasir memilih QRIS |

Setelah mengupload QRIS, scan sekali dari layar tablet dan pastikan nama usahanya benar.

### Kas, diskon, dan struk

![Kas dan struk](images/web-settings-receipt.webp)

| Isian | Penjelasan |
|---|---|
| Cash rounding | Pembulatan, hanya untuk pembayaran tunai |
| Manual discount without PIN | Diskon manual di atas batas ini butuh PIN manajer. 0 berarti selalu butuh PIN |
| Cash out without PIN | Kas keluar di atas jumlah ini butuh PIN manajer |
| Kasir menghitung laci tanpa melihat kas seharusnya | Sebaiknya tetap menyala, supaya hitungan kasir jujur |
| Item layout | Susunan item di struk: Ringkas, Rinci (ada harga satuan), atau Tambahan terpisah. Lihat hasilnya di Preview |
| Receipt logo, header, footer | Tampil di struk. Logo dicetak hitam putih, jadi pilih yang garisnya tebal |

## 3. Isi menu

Buka **Menu**.

![Menu](images/web-menu.webp)

1. Pilih **+ Category** untuk membuat kategori, misalnya Kopi.
2. Pilih **Add item**, isi nama, kategori, dan harga.
3. Satu harga saja? Biarkan nama Varian kosong. Lebih dari satu? Pilih **Add Varian** dan beri nama masing-masing, misalnya Regular dan Large.
4. Centang grup Tambahan yang berlaku, lalu pilih **Save item**.
5. Pilih **Publish**. Sebelum itu semua perubahan masih draf dan tablet kasir memakai menu lama.

**Punya menu di kertas?** Pilih **Import from photo**, lalu pilih atau foto sampai 5 halaman menu. Item, harga, dan Varian terisi otomatis di draf dengan tanda Baru. Periksa nama dan harganya sebelum Publish. Tambahan seperti topping tidak ikut terbaca, jadi buat sendiri di tab Tambahan.

**Salah ubah?** Pilih **View changes**, lalu **Discard draft** untuk kembali ke menu yang sedang dipakai tablet.

![Tambah item](images/web-add-item.webp)

**Tambahan.** Di tab Tambahan, buat grup seperti Level gula atau Topping. Minimum 1 berarti pelanggan wajib memilih, 0 berarti boleh dilewati. Setelah itu pasang grupnya ke item.

![Tambahan](images/web-tambahan.webp)

**Item sedang tidak ada?** Pilih tombol **⋯** di baris item, lalu **Mark unavailable**. Item tetap terlihat di tablet dengan tanda Tidak tersedia, tetapi tidak bisa dipesan. Tanda ini langsung berlaku, tanpa Publish.

![Aksi item](images/web-item-menu.webp)

**Diskon siap pakai.** Di tab Discounts, buat diskon yang boleh dipakai kasir tanpa PIN, misalnya Promo Senin 10%. Diskon juga langsung berlaku.

![Diskon](images/web-discounts.webp)

## 4. Tambah manajer dan kasir

- **Kasir:** Cashiers & Devices → **Add cashier**
- **Manajer:** Team → **Add manager**

Isi nama dan pilih outletnya. Kamu mendapat kode 8 angka.

![Kode PIN](images/web-pin-code.webp)

Berikan kode itu kepada orangnya. Di tablet yang online, ia mengetuk namanya, memasukkan kode, lalu membuat PIN sendiri. Kode hanya ditampilkan sekali dan berlaku 24 jam. Kamu tidak pernah melihat PIN siapa pun.

- **Lupa PIN:** pilih **⋯** → **Reset PIN**, lalu berikan kode baru. Kunci 15 menit karena salah PIN tetap berjalan sampai habis.
- **Staf berhenti:** pilih **⋯** → **Edit**, lalu matikan **Aktif**. PIN-nya ikut terhapus. Tablet yang sedang offline baru tahu setelah online.
- **Kamu ikut jaga kasir?** Di Team, buat kode PIN untuk namamu sendiri.

![Team](images/web-team.webp)

- Tulisan "PIN salah 5 kali di …" di samping nama berarti seseorang salah memasukkan PIN sampai terkunci. Tanyakan ke orangnya; bila bukan dia, lakukan Reset PIN.

## 5. Pasang tablet

![Perangkat kasir](images/web-cashiers.webp)

1. Pasang aplikasi kasir di tablet Android dan hubungkan ke internet.
2. Di backoffice, buka Cashiers & Devices → **Set up device**. Beri nama, misalnya Kasir depan, lalu pilih **Show pairing code**.
3. Arahkan kamera tablet ke QR, atau ketik kode 6 karakternya, lalu ketuk **Connect**.

![QR pemasangan](images/web-setup-device.webp)
![Tablet saat dipasang](images/pairing.webp)

Kode berlaku 5 menit dan sekali pakai.

**Tablet hilang?** Pilih **⋯** di baris tablet, lalu **Revoke device**. Tablet itu tidak bisa dipakai berjualan lagi. Penjualan sebelum dicabut tetap diterima bila tabletnya kembali online.

## 6. Pasang printer

Printer diatur di **setiap tablet**, bukan di backoffice.

1. Di tablet, ketuk ikon gerigi → **Printer** → **Choose printer**.
2. Pilih jalurnya:
   - **Bluetooth:** pasangkan printer di pengaturan Bluetooth tablet lebih dulu.
   - **LAN:** isi alamat IP printer. Port biasanya 9100.
   - **USB:** colokkan kabelnya, lalu buka lagi layar ini.
3. Pilih lebar kertas 58 mm atau 80 mm, lalu **Save**.
4. Ketuk **Test print**. Hurufnya berantakan? Nyalakan **Cetak sebagai gambar**.

![Pengaturan printer](images/printer.webp)

Laci uang dicolokkan ke printer struk dan terbuka sendiri saat pembayaran tunai. Tiket dapur bisa memakai printer yang sama atau printer lain.

## 7. Baca laporan

**Overview** menampilkan angka hari ini. **Reports** untuk rentang tanggal bebas.

![Overview](images/web-overview.webp)

![Laporan](images/web-reports.webp)

| Laporan | Menjawab |
|---|---|
| Summary | Berapa yang diterima, dibandingkan periode sebelumnya |
| Sales by item | Item apa yang paling laku |
| Payment methods | Berapa yang harus cocok dengan mutasi QRIS, EDC, dan rekening |
| Shifts | Siapa memegang laci, dan berapa selisihnya |
| Voids & refunds | Siapa membatalkan, alasannya, dan siapa yang menyetujui |
| Hourly | Jam ramai, untuk mengatur jadwal staf |
| Tax | Dasar pengenaan dan pajak per bulan |

![Laporan shift](images/web-report-shifts.webp)

- Pilih **Export CSV** untuk membuka laporan di aplikasi spreadsheet.
- Refund masuk ke hari uangnya dikembalikan, bukan hari penjualannya. Sales by item dan pajak tidak dikurangi refund.
- Muncul "Laporan ini mungkin belum lengkap"? Ada tablet yang belum mengirim data. Hubungkan tabletnya ke internet, lalu muat ulang laporan.

**Kebiasaan harian yang disarankan:** cek selisih di Shifts, lihat Voids & refunds, lalu cocokkan total QRIS dan EDC dengan mutasi bank.
