# MARKET_RESEARCH.md — Kompetitor, pasar, dan jenis POS Tapumi

Riset 2026-12-13. Bahan untuk keputusan produk dan harga, **bukan** sumber kebenaran perilaku (itu `PRODUCT.md`). Angka vendor kebanyakan klaim sendiri atau sudah lama; tingkat keyakinan ditandai di tiap bagian.

## 1. Ringkasan

1. **Pasar sangat besar dan sebagian besar belum memakai POS berbayar.** BPS mencatat ±5,28 juta usaha penyediaan makan-minum (2024). Pemain POS terbesar yang mengumumkan angka berada di kisaran puluhan ribu merchant berbayar (majoo ±45 ribu, Pawoon ±25 ribu data lama). Lawan utama Tapumi POS adalah **nota tulis, kalkulator, dan aplikasi gratis di HP**, bukan Moka atau majoo.
2. **Bisnis pemain besar bergantung pada pembayaran** (GoPay/Moka, majoo pay, Qasir + Xendit, ESB Order). Fitur dan harga mereka dibentuk untuk mendorong QRIS dinamis dan MDR. Sejak **1 Oktober 2026 MDR QRIS 0% untuk transaksi ≤ Rp100 ribu berlaku untuk semua merchant** (UMI tetap ≤ Rp500 ribu). QRIS statis bank milik merchant sendiri kini praktis gratis. Batasan "tanpa payment gateway" bisa dijual sebagai **"uang langsung ke rekeningmu, tanpa potongan, tanpa menunggu pencairan"**.
3. **Celah terbesar:** harga per outlet tinggi (Rp249–799 ribu/bulan + add-on Rp499 ribu), produk "satu aplikasi untuk semua jenis usaha" yang berat, keluhan bug dan layanan, offline yang setengah hati (majoo punya opsi "wajib online"; multi-perangkat offline butuh Local Server di paket Prime), dan loyalti yang dijual sebagai add-on mahal.
4. **Rekomendasi jenis POS: 1 inti + 3 edisi**, dirilis berurutan. Bukan satu POS yang bisa diatur untuk semua usaha, dan bukan 9 aplikasi terpisah:
   - **Edisi Counter** (pesan & bayar dulu): kedai kopi, minuman, makanan cepat saji, warung/prasmanan. **Bangun pertama.**
   - **Edisi Table** (pesan di meja, bayar belakangan): cafe dine-in, rumah makan, restoran keluarga.
   - **Edisi Bakery** (etalase & pre-order): toko roti, kue, pastry, frozen food.
   - Tidak dilayani: food court multi-tenant, catering, bar/klub, chain besar dengan ERP/central kitchen.

## 2. Peta kompetitor

Keyakinan: **sedang** untuk harga (sumber pihak ketiga, angka sering beda), **rendah** untuk jumlah pengguna (klaim vendor, beberapa sudah lama).

| Vendor | Posisi | Harga (per bulan) | Skala (klaim) | Kekuatan | Kelemahan |
|---|---|---|---|---|---|
| **Moka POS** (GoTo Financial) | Cloud POS F&B & retail, kelas menengah | ±Rp299 ribu Basic, Rp499 ribu Pro, Rp799 ribu Enterprise, **per outlet**, add-on berbayar | tidak diumumkan; "500 ribu" yang sering dikutip adalah jaringan merchant GoBiz, bukan pengguna Moka | Merek paling dikenal, ekosistem GoTo (GoFood, GoPay, pinjaman), perangkat Moka Prime, multi-perangkat & meja offline (klaim) | Mahal untuk usaha kecil, biaya naik per outlet & add-on, arah produk mengikuti kepentingan pembayaran GoTo |
| **majoo** | "Super app" UMKM: F&B, retail, jasa, akuntansi, CRM | Starter ±Rp249 ribu/outlet; Prime ±Rp999 ribu (data lama); Prime+ konsultasi; add-on (loyalti, AI WhatsApp, Order+) ±Rp499 ribu masing-masing; ada skema tahunan | ±45 ribu UMKM (Sep 2025), 60 kota CS | Fitur paling lengkap, banyak vertikal, tim lapangan, majoolite gratis | Ulasan toko aplikasi didominasi keluhan **bug, lambat, akses akun, chat CS lambat**; produk berat karena melayani semua jenis usaha; offline: ada setelan "Buka kasir wajib online", multi-perangkat offline butuh **Local Server** (Prime) |
| **ESB** (ESB Core, POS, Order, Kitchen, Kiosk) | Restoran & chain menengah-besar, POS + ERP | POS penuh: penawaran khusus; POSLite ±Rp116–125 ribu | 500+ brand, 40 juta order/tahun (data 2021); Seri B US$29 juta (2022); Forbes Asia 100 to Watch 2025 | Terkuat untuk restoran ber-dapur: KDS, self-order QR, kiosk, ERP, central kitchen | Berat dan mahal untuk 1–5 outlet; ESB Order mendorong pembayaran digital dengan syarat volume (min. 500 bill/outlet/bulan untuk promo) |
| **Pawoon** | Android POS sederhana, UMKM | Gratis (maks. 7 transaksi/hari), Basic ±Rp149 ribu, Pro ±Rp299 ribu | ±25 ribu merchant, 250 kota (data ±2020–21) | Sederhana, cepat, harga lebih rendah | Momentum rendah (sedikit berita 2025–26), tier gratis hampir tidak terpakai untuk jualan nyata |
| **Qasir** | Kasir gratis untuk UMKM mikro | Gratis + Pro | 100 ribu unduhan (2019); 177 juta transaksi (2021) | Gratis, mudah, akses pinjaman modal dari data transaksi | Dangkal untuk F&B (tanpa alur meja/dapur yang kuat), fokus pembayaran & lending |
| **Kasir Pintar** | Kasir murah untuk toko & warung | Pro ±Rp55 ribu | klaim 1–1,5 juta pengguna (kebanyakan gratis) | Sangat murah, ada mode offline (Client), basis besar | Berorientasi toko retail; alur F&B (Varian, Tambahan, tiket dapur, open bill) generik |
| **Olsera** | POS + toko online, menengah | ±Rp128–298 ribu/outlet | — | Harga tengah, kirim pesanan ke dapur/bar, label cup, resep | Ulasan independen sangat sedikit; banyak fitur toko online yang tidak dibutuhkan F&B |
| **iSeller** | Omnichannel, brand menengah-atas | ±Rp300 ribu – Rp1 juta+ | — | KDS & order point lewat Wi-Fi lokal, offline (iPad) | Mahal (software + hardware) |
| **Accurate POS** | POS yang terhubung ke akuntansi Accurate | ±Rp222 ribu/outlet | — | Pembukuan kuat | Bukan produk F&B-first |
| **GoBiz Plus / perangkat agregator** | Perangkat kasir dari ekosistem ojol + bank | perangkat ±Rp899 ribu (belum terverifikasi) | — | Murah, nempel ke GoFood/GoPay | Terkunci ke satu ekosistem; fitur kasir dasar |

Catatan: nama vendor hanya untuk riset internal. Aturan CLAUDE.md #10 tetap berlaku: tidak ada nama kompetitor di UI atau copy.

### Pola yang sama di hampir semua pemain

1. **Harga per outlet + add-on.** Paket dasar terlihat murah, lalu loyalti, self-order, multi-perangkat offline, atau laporan lanjutan jadi tambahan.
2. **Pembayaran sebagai mesin uang.** Dashboard, promo, dan onboarding mengarahkan merchant ke QRIS dinamis/e-wallet vendor.
3. **Satu aplikasi untuk semua jenis usaha.** Layar kasir yang sama melayani salon, toko baju, dan restoran; setelan menumpuk.
4. **Offline sebagai fitur sampingan.** Aplikasi dibangun cloud-first; offline biasanya hanya penyangga sementara, atau butuh perangkat server tambahan.
5. **Loyalti pelanggan terpisah atau berbayar mahal.**

## 3. Pasar Indonesia

Keyakinan: **tinggi** untuk data BPS/BI, **rendah** untuk estimasi ukuran pasar POS (laporan riset pasar saling bertentangan satu orde besaran; jangan dipakai).

| Data | Angka | Sumber |
|---|---|---|
| Usaha penyediaan makan-minum | ±5,28 juta (2024); 4,85 juta (2023), naik 21% dari 2016 | BPS |
| Komposisi 2023 | restoran/rumah makan 24,75%; keliling 14,55%; jasa boga 3,48%; sisanya warung/kedai/kafe dan lainnya | BPS |
| Nilai penjualan sektor | Rp998,37 triliun (2023) | BPS |
| Tenaga kerja | 9,8 juta (2023) | BPS |
| Gerai kopi | ±462 ribu titik (Nov 2025, basis data POI), terbanyak di dunia | Kontan/SWA |
| Merchant QRIS | ±51,3 juta (Okt 2026), >93% UMKM | BI |
| MDR QRIS | 0% ≤ Rp100 ribu untuk semua merchant sejak 1 Okt 2026; UMI 0% ≤ Rp500 ribu, di atasnya 0,3% | BI |
| UMK yang memakai internet | 36,81% (BPS 2023), mayoritas untuk pemasaran, bukan pencatatan | BPS via jurnal IPB |
| Pajak restoran (PBJT) | Pemda makin gencar memasang **tapping box** di restoran yang kasirnya sudah terkomputerisasi; integrasi terhambat respons vendor kasir yang lambat (studi Batam) | DDTC, repositori Polibatam |

### Perkiraan pasar yang bisa dilayani (asumsi kasar, perlu divalidasi)

- Dari ±5,3 juta usaha, buang usaha keliling dan jasa boga (±18%) → ±4,3 juta outlet tetap.
- Anggap 10–15% punya omzet dan disiplin operasional yang membenarkan tablet + printer (mis. ≥ Rp2–3 juta/hari, ada karyawan kasir) → **±430–650 ribu outlet**.
- Pemain berbayar yang mengumumkan angka jumlahnya puluhan ribu. Artinya ratusan ribu outlet yang layak pakai POS masih memakai cara manual atau aplikasi gratis.
- Implikasi: strategi utama adalah **mengonversi non-pengguna** (harga, kemudahan, kepercayaan), bukan merebut pelanggan Moka/majoo. Merebut pelanggan mereka adalah sasaran kedua (alasan pindah: harga, offline, layanan).

## 4. Klasifikasi jenis usaha F&B

Yang membedakan alur kasir bukan jenis makanannya, melainkan enam sumbu ini:

| Sumbu | Pilihan |
|---|---|
| Kapan bayar | sebelum dibuat / sesudah makan |
| Di mana pesanan diambil | kasir / meja (pelayan) / pelanggan sendiri |
| Produksi | barang jadi di etalase / dibuat setelah pesan (dapur/bar) |
| Kecepatan | antrean panjang (detik per transaksi penting) / santai |
| Kustomisasi item | tinggi (gula, es, topping) / rendah |
| Pesanan masa depan | tidak ada / pre-order dengan DP dan tanggal ambil |

### Peta jenis usaha

| # | Jenis usaha | Contoh | Alur | Kebutuhan khas | Edisi |
|---|---|---|---|---|---|
| 1 | Minuman & kopi grab-and-go | kopi susu, es teh, boba, jus | Bayar dulu, ambil di counter | Sangat cepat, Varian & Tambahan berat, nama/nomor antrean, **label/stiker cup**, tiket ke bar | Counter |
| 2 | Makanan cepat saji lokal | ayam geprek, roti bakar, martabak, burger lokal, dimsum | Bayar dulu, nomor antrean | Tiket dapur, nomor panggil, catatan item ("pedas level 3"), pesanan ojol dicatat manual | Counter |
| 3 | Kedai dine-in kasual | warmindo, bakso, mie ayam, kedai kopi nongkrong | Bayar dulu **atau** bayar belakangan sederhana | Nomor meja diketik, open bill ringan, tambah pesanan | Counter (open bill ringan) |
| 4 | Prasmanan / warteg / nasi Padang | rumah makan Padang, warteg, prasmanan | Ambil dulu, dihitung kasir; Padang hidang dihitung dari piring yang dimakan | Grid item sangat cepat, **harga terbuka** (ketik nominal), item "lauk" banyak | Counter (mode harga terbuka) |
| 5 | Cafe dine-in & restoran keluarga | cafe, resto Sunda, seafood, rumah makan keluarga | Pesan di meja, bayar belakangan | **Meja**, open bill dibagi antar perangkat (kasir + HP pelayan), printer per stasiun (dapur/bar), pindah/gabung meja, **split bill**, service charge | Table |
| 6 | Restoran besar / fine dining | resto hotel, chain | Sama dengan #5 + course, reservasi, KDS, central kitchen | ERP, stok resep, banyak outlet | Tidak (wilayah ESB) |
| 7 | Bakery & toko kue | toko roti, pastry, kue basah, frozen food | Pilih dari etalase, bayar | **Barcode**, stok & kedaluwarsa, timbang (opsional), **pre-order kue ulang tahun dengan DP, tanggal & jam ambil**, tulisan di kue | Bakery |
| 8 | Food court / kantin multi-tenant | food court mal, kantin kantor/kampus | Kasir sentral, pendapatan dibagi per tenant | Bagi hasil, laporan per tenant, kartu/saldo | Tidak (B2B ke pengelola, model berbeda) |
| 9 | Catering / jasa boga | katering harian, hajatan | Order-invoice-DP, bukan transaksi kasir | Invoice, jadwal kirim, termin | Tidak (bukan POS) |
| 10 | Bar / lounge / klub | — | Tab terbuka, minimum charge | Kontrol alkohol, tab per tamu | Tidak |
| 11 | Usaha keliling / gerobak | gerobak kopi, cilok | Bayar langsung, tanpa printer | HP saja, gratis | Tidak sekarang (bisa jadi Counter di HP nanti) |

## 5. Berapa jenis POS yang dibangun

### Rekomendasi: 1 inti + 3 edisi

Saran "jangan satu POS untuk semua jenis usaha" benar. Tetapi memecah menjadi aplikasi yang benar-benar terpisah akan menggandakan bagian yang **sama persis** di semua jenis usaha: katalog, mesin harga/pajak/diskon, shift & kas, pembayaran, sinkron offline, cetak, laporan, PIN & perangkat. Bagian yang berbeda hanyalah **lapisan alur**: cara pesanan diambil, ke mana pesanan dikirim, dan kapan dibayar.

```
Inti bersama (satu kode, satu test)
  katalog · harga/pajak/service · diskon · shift & kas · bayar (tunai, QRIS statis, EDC, transfer)
  sinkron offline · cetak ESC/POS · laporan · staf/PIN/perangkat · stempel Tapumi

Edisi (alur kasir, layar, dan fitur khusus; satu outlet = satu edisi)
  Counter   → antrean cepat, nomor panggil, label cup, tiket bar/dapur, harga terbuka
  Table     → meja, open bill lintas perangkat, HP pelayan, printer per stasiun, split bill
  Bakery    → barcode, stok & kedaluwarsa, pre-order + DP + jadwal ambil
```

Aturan agar tidak menjadi "satu POS untuk semua":

1. **Edisi dipilih saat membuat outlet dan dikunci.** Tidak ada sakelar per fitur yang bisa dicampur sembarangan. Ganti edisi = proses migrasi yang disengaja.
2. **Layar kasir per edisi dibangun terpisah** (`feature/register-counter`, `feature/register-table`, `feature/register-bakery`), memakai komponen inti. Kasir Counter tidak pernah melihat tombol meja.
3. **Setelan per edisi minimal.** Edisi menentukan default (mis. Counter: bayar dulu, nomor antrean otomatis; Table: service charge aktif, open bill wajib nomor meja).
4. **Harga per edisi boleh berbeda** (Table paling mahal karena butuh multi-perangkat & lebih banyak dukungan).

### Urutan rilis

| Urutan | Edisi | Alasan |
|---|---|---|
| 1 | **Counter** | Segmen terbesar (±462 ribu gerai kopi + jutaan kedai makanan), alur paling sederhana, cocok dengan pelanggan Tapumi (stempel kopi), MVP di `PRODUCT.md` sudah hampir persis edisi ini. |
| 2 | **Table** | Nilai per pelanggan lebih tinggi, tetapi butuh open bill lintas perangkat (Keputusan terbuka #9, sekarang "per perangkat") dan HP pelayan, yaitu sinkron LAN/online yang jauh lebih sulit di dunia offline-first. |
| 3 | **Bakery** | Pasar jelas dan kurang dilayani dengan baik (POS F&B tidak punya pre-order; POS retail tidak paham F&B), tetapi butuh stok & kedaluwarsa yang belum ada di inti. |

Dengan urutan ini, MVP saat ini **dipersempit**: "dine-in sederhana" tetap ada sebatas open bill ringan di satu perangkat (jenis usaha #3). Denah meja, HP pelayan, dan open bill lintas perangkat masuk ke edisi Table. **Keputusan 2026-12-24:** split bill per item dan pindah meja (teks bebas) ikut dibangun di Counter.

## 6. Celah yang bisa dimanfaatkan

Diurutkan dari dampak terbesar. Setiap celah sesuai dengan batasan tanpa payment gateway.

### 6.1 "Tanpa potongan" sebagai posisi, bukan kekurangan

- Kompetitor mengarahkan merchant ke QRIS dinamis mereka (dana lewat vendor, ada jadwal pencairan). Dengan MDR 0% ≤ Rp100 ribu, QRIS statis dari bank merchant sendiri gratis dan dana langsung masuk ke rekening merchant.
- Yang harus dibuat agar QRIS statis tidak terasa "manual":
  - Layar bayar QRIS menampilkan **nominal besar** dan QR statis outlet (diunggah owner) di layar pelanggan/tablet yang diputar, plus langkah konfirmasi kasir "Dana sudah masuk".
  - **Rekonsiliasi QRIS saat tutup shift:** daftar transaksi QRIS dengan nominal dan jam yang dicocokkan kasir/owner dengan mutasi bank; selisih dicatat. Ini menjawab risiko bukti bayar palsu.
  - Nominal unik opsional (mis. +Rp1–99 dibulatkan ke pelanggan) agar mutasi mudah dicocokkan. **Perlu dicek ke `pos-domain`** apakah ini diterima pelanggan.
- Kelemahan nyata: tidak ada konfirmasi otomatis. Untuk segmen 1–5 outlet ini bisa diterima; untuk chain tidak.

### 6.2 Offline-first sungguhan, tanpa server tambahan

- Satu tablet bisa berjualan seharian tanpa internet, tanpa setelan "wajib online", tanpa perangkat Local Server berbayar.
- Ini juga yang membuat edisi Table sulit: open bill lintas perangkat tanpa internet butuh sinkron LAN antar tablet. Jika berhasil, ini pembeda yang sulit ditiru pemain cloud-first.
- Hati-hati klaim: riset ini **tidak menemukan bukti publik** bahwa offline kompetitor sering gagal. Pakai sebagai janji produk yang bisa didemokan (mode pesawat seharian), bukan serangan ke kompetitor.

### 6.3 Harga sederhana yang jujur

- Pasar: Rp249–799 ribu/outlet/bulan + add-on ±Rp499 ribu + skema tahunan.
- Celah: **harga per edisi, semua fitur edisi termasuk, bulanan, tanpa kontrak, tanpa add-on**. Hipotesis awal untuk dibahas dengan `jeffbozz`: Counter di kisaran Rp99–149 ribu per perangkat/bulan, perangkat kedua lebih murah; Table lebih tinggi.
- Bundel dengan Tapumi (Keputusan terbuka #2): loyalti stempel yang di kompetitor jadi add-on mahal menjadi alasan kuat memilih bundel.

### 6.4 Loyalti stempel Tapumi bawaan

- Satu-satunya POS yang terhubung ke aplikasi pelanggan Tapumi: scan QR member → stempel otomatis dari transaksi, tanpa nomor WhatsApp pelanggan (aturan #11).
- Paling kuat di edisi Counter (kopi/minuman = kunjungan berulang).

### 6.5 Kedalaman vertikal daripada keluasan

Fitur kecil yang menunjukkan "aplikasi ini dibuat untuk usaha saya":

| Edisi | Fitur pembeda |
|---|---|
| Counter | label cup (nama + Varian + Tambahan) di printer label, nomor panggil, mode jam sibuk (keranjang 1 sentuh, tombol "sama seperti tadi"), harga terbuka untuk prasmanan, pencatatan pesanan ojol sebagai tipe pesanan terpisah (tanpa integrasi, tanpa nama brand) |
| Table | denah meja sederhana, HP pelayan, printer per stasiun, split bill per item, pindah/gabung meja |
| Bakery | pre-order kue dengan DP, tanggal/jam ambil, tulisan kue, pengingat; stok harian & kedaluwarsa; diskon jam tutup untuk sisa roti |

### 6.6 Siap pajak daerah (PBJT)

- Pemda makin gencar memasang tapping box di restoran yang kasirnya terkomputerisasi, dan studi menyebut vendor kasir lambat merespons integrasi.
- Langkah murah: **laporan PBJT bulanan siap lapor** (dasar pengenaan, pajak terutang, per hari) di backoffice.
- Langkah lanjutan (setelah validasi): format ekspor/endpoint untuk program tapping box/e-tax pemda tertentu. Ini pekerjaan per kota; mulai dari kota tempat merchant pilot berada.

### 6.7 Onboarding dan layanan

- Keluhan paling sering di ulasan kompetitor adalah bug dan layanan lambat, bukan kurang fitur.
- Celah: setup menu dibantu (owner mengirim foto/daftar menu, tim/alat memasukkannya), dukungan WhatsApp dengan manusia, perangkat apa saja (tablet Android murah + printer Bluetooth/USB murah), tanpa kunci hardware.

### Yang sengaja tidak dikejar

QRIS dinamis/e-wallet, pinjaman modal, integrasi aplikasi pesan-antar, ERP/central kitchen, food court, catering, iPad di awal. Di area ini pemain besar unggul karena modal atau ekosistem.

## 7. Risiko posisi ini

| Risiko | Mitigasi |
|---|---|
| Merchant mengharapkan QRIS dinamis "seperti di tempat lain" | Edukasi "tanpa potongan"; rekonsiliasi shift; evaluasi ulang setelah pilot |
| Penipuan bukti bayar QRIS/transfer | Langkah konfirmasi kasir, rekonsiliasi shift, laporan per kasir |
| Moka/majoo menurunkan harga atau menggratiskan paket dasar | Bersaing di offline, vertikal, dan stempel Tapumi, bukan hanya harga |
| Pemain gratis (Kasir Pintar, Qasir, majoolite) untuk usaha paling kecil | Tidak melawan di segmen gerobak/HP; fokus ke outlet dengan tablet + printer |
| Edisi Table butuh sinkron antar perangkat yang sulit | Rilis Table hanya setelah desain sinkron LAN/online matang (`OFFLINE_SYNC.md`) |

## 8. Dampak ke dokumen lain (belum diubah, perlu keputusan founder)

1. `PRODUCT.md` → **sudah ditulis (2026-12-13):** Target pengguna = edisi Counter; jenis usaha #1–#4.
2. `ROADMAP.md` → **sudah ditulis (2026-12-13):** keputusan #15 edisi & urutan rilis; #9 dipindah ke edisi Table.
3. `PAYMENTS.md` → rekonsiliasi QRIS statis saat tutup shift, opsi nominal unik.
4. `REPORTS.md` → laporan PBJT bulanan.
5. `ANDROID.md` → **sudah diputuskan & ditulis (2026-12-13):** satu APK, modul `feature/register-<edisi>`, edisi diatur dari backoffice, batas APK 20 MB di CI.

## 9. Validasi berikutnya

- Wawancara 15–20 outlet (10 Counter, 5 Table, 5 Bakery): cara mencatat sekarang, POS yang pernah dipakai dan alasan berhenti, harga yang dianggap wajar, sikap terhadap QRIS statis vs dinamis.
- Baca langsung 100+ ulasan 1–3 bintang di Play Store untuk Moka, majoo, Pawoon, Qasir, Kasir Pintar, lalu kategorikan (riset ini hanya mendapat ringkasan agregator).
- Uji coba kompetitor (trial 14–30 hari) dalam mode pesawat dengan 2 tablet.
- Cek Perda PBJT dan program tapping box di kota pilot.

## Keterbatasan riset

- Jumlah pengguna adalah klaim vendor, sebagian dari 2019–2021. Tidak ada data pangsa pasar independen.
- Harga dari artikel pihak ketiga (sebagian ditulis kompetitor) dan sering tidak konsisten; cek situs resmi sebelum dipakai di materi jualan.
- Ulasan pengguna hanya dari ringkasan agregator (majoo); untuk vendor lain belum ada data keluhan yang cukup.
- Estimasi pasar di §3 adalah asumsi kasar, bukan data.

## Sumber

- BPS, Statistik Penyediaan Makanan dan Minuman 2023 dan 2024: https://www.bps.go.id/id/publication/2024/12/23/f2c7743c4712aaeaa4abf694/statistik-penyediaan-makanan-dan-minuman-2023.html , https://www.bps.go.id/en/publication/2025/12/31/e46a55af756331ede8016b91/statistik-penyediaan-makanan-minuman-2024.html
- BI/Katadata/Antara/CNBC, MDR QRIS: https://katadata.co.id/foto/6a882ffd488a8/foto-bi-perluas-mdr-qris-0-mulai-oktober-2026 , https://www.antaranews.com/berita/5697901/bi-perluas-kebijakan-mdr-qris-0-persen-untuk-pelaku-umkm , https://www.cnbcindonesia.com/market/20260113082606-17-701822/pakai-qris-ada-biaya-admin-ini-penjelasan-bi
- Jumlah merchant QRIS: https://kasirnesia.com/blog/aplikasi-kasir-terbaik
- Gerai kopi: https://industri.kontan.co.id/news/gerai-coffee-shop-di-indonesia-makin-menjamur-bisnis-kopi-mulai-jenuh , https://swa.co.id/read/468429/ini-dia-10-negara-dengan-jumlah-coffee-shop-terbanyak-indonesia-urutan-berapa
- majoo: https://majoo.id/news/read/6-tahun-majoo-transformasi-digital-umkm-dan-penguatan-pengalaman-pelanggan-melalui-6perience , https://majoo.id/faq , https://www.hashmicro.com/id/blog/aplikasi-majoo/ , https://majoo.id/panduan-pengguna/detail/53 , https://majoo.id/harga , https://kimola.com/reports/unlock-insights-majoo-app-user-feedback-report-google-play-en-158143 , https://kimola.com/reports/unlock-business-insights-with-our-majoo-app-user-feedback-report-app-store-id-158142 , https://majoo.id/syarat-dan-ketentuan/berlangganan
- Moka: https://www.hashmicro.com/id/blog/review-aplikasi-moka-pos/ , https://hitpayapp.com/blog/sistem-aplikasi-pos-gratis-di-indonesia , https://apps.apple.com/id/app/moka-pos/id955811575 , https://gotocompany.com/en/news/press/moka-prime-the-premium-design-and-innovative-features-elevate-the-point-of-sales-experience
- ESB: https://swa.co.id/read/364848/platform-saas-manajemen-restoran-esb-raih-pendanaan-seri-b-us29-juta , https://www.esb.id/en/solusi/produk/pos , https://www.esb.id/en/solusi/produk/poslite , https://www.esb.id/en/inspirasi/promo-ramadhan-esb-order-cashback-100-restoran , https://www.esb.id/en/inspirasi/esb-forbes-asia-100-to-watch-2025
- Pawoon: https://en.dailysocial.id/post/seven-years-of-pawoon-and-strategy-introduce-post-as-pintu-enter-umkm-go-digital
- Qasir: https://gizmologi.id/news/startup/qasir-transaksi-rp15-triliun-tahun-2019/ , https://finansial.bisnis.com/read/20211021/563/1456884/platform-qasir-bisa-beri-pinjaman-bunga-murah-bagi-umkm-ini-caranya
- Kasir Pintar: https://beritajatim.com/?p=1059576 , https://apps.apple.com/app/id1594336570
- Olsera, iSeller, Accurate: https://www.bigseller.com/blog/articleDetails/software-pos-terbaik.5025.htm , https://olsera.com/en/pos/coffee-shop , https://www.g2.com/products/iseller/reviews , https://apps.apple.com/id/app/iseller-pos-f-b/id1561376309
- GoBiz Plus: https://midtrans.com/product/in-store-payment , https://www.pymnts.com/?p=952075
- Tapping box PBJT: https://klikpajak.id/blog/tapping-box-pajak , https://news.ddtc.co.id/berita/daerah/1804152/cegah-pajak-bocor-bandung-barat-pasang-92-tapping-box-di-restoran , https://news.ddtc.co.id/berita/internasional/1816976/optimalkan-pbjt-cirebon-akan-tambah-tapping-box
- UMK & internet: https://journal.ipb.ac.id/jagbi/article/download/67402/33582/410168
- Kebutuhan food court & bakery: https://majoo.id/solusi-bisnis/commercial-business , https://accurate.id/aplikasi-kasir/aplikasi-kasir-toko-kue/
