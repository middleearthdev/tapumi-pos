# OFFLINE_SYNC.md — Offline-first & sinkron

## Prinsip

1. **Perangkat adalah tempat transaksi terjadi.** Order, pembayaran, shift, dan event kas dibuat di Room dulu, lalu dikirim ke server. Kasir tidak pernah menunggu server.
2. **Server adalah sumber kebenaran master data** (katalog, harga, pajak, staf, pengaturan outlet) dan **arsip permanen** transaksi.
3. **Arah data jelas, tanpa merge dua arah:**
   - Transaksi: perangkat → server (push). Hanya perangkat pembuat yang menulis; server tidak pernah mengubahnya.
   - Master data: server → perangkat (pull). Perangkat tidak pernah mengubah master data, kecuali **"Tidak tersedia"** (lihat Konflik).
4. **Idempoten berdasarkan ID klien (UUIDv7).** Push ulang = no-op. Sinkron bisa diulang kapan saja tanpa risiko ganda.

## Database lokal (Room)

- Tabel transaksi meniru server (`orders`, `order_lines`, `payments`, `refunds`, `shifts`, `cash_movements`, `overrides`) + kolom `sync_state` (`pending`, `synced`, `failed`) dan `synced_at`.
- **Outbox** `sync_outbox(id, entity, entity_id, payload_json, created_at, attempts, last_error)`: ditulis **dalam transaksi Room yang sama** dengan perubahan datanya.
- Master data disimpan apa adanya dari server + `version` per entitas.
- Database lokal dienkripsi? **Keputusan terbuka** (SQLCipher menambah ukuran & kerumitan; data tidak berisi PII pelanggan). Default: tidak, tetapi dikecualikan dari backup Android.
- Migrasi Room bernomor dan dites (`MigrationTestHelper`). Dilarang `fallbackToDestructiveMigration`.
- Room v3 (P2) menambah `shifts`, `orders`, `order_lines`, `order_line_modifiers`, `payments`, `cash_movements`, `overrides`, `receipt_counters`, `sync_outbox`. Aturan append-only dijaga **trigger SQLite** (`SalesGuards`), bukan hanya kode: order `paid`/`voided` tidak bisa diubah kecuali `prepStatus`, baris order final dan pembayaran tidak bisa diubah/dihapus, shift tertutup tidak bisa diubah, satu shift terbuka per perangkat.
- Room v5 (P4) menambah `refunds` dan `refund_lines` (append-only lewat `SalesGuards.REFUND_SQL`; hanya order `paid` yang bisa di-refund). Daftar trigger per versi dipisah supaya migrasi lama tidak menyebut tabel yang belum ada.
- Refund dikirim sebagai entitas `refund`, idempoten per ID. Uangnya sudah keluar, jadi server tidak menolak refund yang janggal; ia menyimpannya dengan flag `refund_exceeds_paid`, `order_missing`, atau `business_date_mismatch`.
- Room v6 menambah `discount_presets`, `shift_adjustments` (append-only, hanya untuk shift yang sudah ditutup), dan nama preset di `orders`/`order_lines`. Migrasinya menghapus `pull_cursor` sekali, karena versi lama melewati preset tanpa menyimpannya. Server harus di-deploy sebelum APK ini: tablet butuh `discountPresets` di pull.
- Koreksi shift dikirim sebagai entitas `shift_adjustment`, idempoten per ID. Ditolak bila shift-nya masih terbuka di server atau milik perangkat lain.
- Penjualan yang diambil dari tablet lain disimpan di Room sebagai `synced` dengan `shiftId` dan `deviceId` aslinya: muncul di pencarian, tidak pernah di-push ulang, dan tidak masuk hitungan laci lokal.
- Baris yang ditolak server dicatat di `push_rejections` dan muncul di banner Reports; catatannya hilang begitu baris itu diterima.
- Payload outbox P2 = agregat utuh (`order` dengan baris, Tambahan, pembayaran; `shift`; `cash_movement`; `override`), ditulis setiap order keluar dari draft dan setiap perubahan setelahnya. Sejak P3 baris outbox dihapus begitu server membalas `accepted`/`duplicate`; baris `rejected` tetap ada dengan `lastError` = kode penolakan dan tidak dikirim ulang.
- Data `synced` lebih tua dari 30 hari boleh dipangkas dari perangkat; data `pending` **tidak pernah** dihapus otomatis.

## Push (transaksi)

- `POST /v1/device/sync/push` dengan batch ≤ 100 event outbox berurutan `created_at`.
- Unit push = **agregat utuh**: order dikirim bersama baris & pembayarannya saat `paid`/`voided`; open bill dikirim sebagai snapshot terbaru (server menyimpan versi terakhir, tidak memakainya di laporan sampai `paid`).
- Server memproses per item dalam transaksi DB sendiri, `INSERT ... ON CONFLICT (id) DO NOTHING` / upsert hanya untuk `open`, lalu membalas status per item: `accepted`, `duplicate`, `rejected{code}`.
- `rejected` (mis. validasi gagal, perangkat dicabut) tidak diulang otomatis: ditandai `failed`, tampil di Settings → Sync dan dilaporkan ke backoffice (laporan backoffice: P4). **Settings → Sync (dibangun P3):** jumlah belum terkirim dan ditolak, terakhir kirim/ambil data, selisih jam, Sync now, daftar yang ditolak (pesanan + nomor struk + total, alasan dalam bahasa Indonesia), dan Send again yang mengembalikan semua yang ditolak ke antrean (dinonaktifkan untuk perangkat yang dicabut). Transaksi yang ditolak **tetap ada di perangkat** dan tetap dihitung di ringkasan shift lokal.
- Server memvalidasi ulang perhitungan total dengan `core/money` yang sama. Beda hasil → diterima apa adanya (uang sudah berpindah) tetapi ditandai `price_mismatch` untuk diperiksa. **Jangan pernah menolak penjualan yang sudah terjadi.**
- **Dibangun (P3):** payload item = payload outbox apa adanya (skema `PushOrder`, `PushShift`, `PushCashMovement`, `PushOverride`; waktu perangkat dalam epoch millis, `OutboxContractTest` menjaga keduanya tetap cocok). Server (`internal/sync/push.go`) menyimpan tiap item dalam transaksi sendiri: order selalu ditulis sebagai `open` dulu, lalu baris dan pembayaran, lalu status akhirnya; trigger Postgres menolak perubahan order `paid`/`voided`, baris & pembayarannya, dan shift tertutup. Order/shift final yang dikirim lagi → `duplicate`. Kode tolak: `validation_failed` (outlet/perangkat lain, ID dipakai perangkat lain, nilai di luar batas), `receipt_conflict` (nomor struk sudah dipakai order lain di outlet). Flag di kolom `flags`: `price_mismatch`, `clock_skew` (waktu perangkat > 5 menit di depan server), `business_date_mismatch` (tanggal bisnis order di luar rentang buka–tutupnya, atau tanggal shift beda dari hitungan server; server memakai hasilnya sendiri). Order final memasukkan job River `report.rollup_day` di transaksi yang sama.
- **Dibangun (P3), perangkat:** `OutboxPusher` mengirim outbox urut `createdAtMillis` per 100, dijaga mutex; `SyncWorker` menjalankan push lalu pull. Order `paid`/`voided` dan shift mendapat `syncState` `synced`/`failed` setelah balasan. Baris yang tidak bisa dibaca sebagai kontrak ditandai `payload_invalid` tanpa dikirim.

## Pull (master data)

- `GET /v1/device/sync/pull?cursor=…` → perubahan sejak cursor (katalog, Tambahan, pajak, metode bayar, staf + hash PIN, pengaturan outlet, preset diskon) + `nextCursor`.
- Cursor = `change_seq` monotonik server, bukan timestamp perangkat. **Dibangun (P1):** satu sequence Postgres `change_seq`; trigger `bump_change_seq` mengisi kolom itu pada setiap INSERT/UPDATE `outlets`, `categories`, `items`, `modifier_groups`, `staff`, setelah mengambil `pg_advisory_xact_lock` per merchant. Kunci itu membuat urutan nomor sama dengan urutan commit di satu merchant, jadi pull tidak pernah melewatkan baris yang commit belakangan dengan nomor lebih kecil. Anak (Varian, Tambahan, tautan item–grup) selalu ditulis ulang bersama induknya sehingga induknya ikut naik.
- Halaman: tiap jenis dibatasi `limit` (default 500). Bila ada jenis yang penuh, batas halaman = `change_seq` terakhir terkecil dari jenis yang penuh; baris di atas batas dibuang dari halaman ini, `hasMore=true`, dan `nextCursor` = batas itu. Perangkat menulis satu halaman beserta cursor-nya dalam satu transaksi Room, jadi pull yang terputus aman diulang.
- Item dan grup Tambahan dikirim utuh (Varian, pilihan, tautan grup); perangkat mengganti seluruh anaknya.
- Staf yang dinonaktifkan atau tidak lagi ditugaskan ke outlet dikirim sebagai tombstone tanpa hash PIN; perangkat menghapusnya.
- Penghapusan dikirim sebagai tombstone (`deleted: true`).
- Pull hanya berisi menu yang sudah di-publish; draf menu tidak pernah dikirim ke perangkat.
- Perubahan katalog tidak memengaruhi keranjang/open bill yang sudah berisi snapshot harga.

## Pemicu sinkron

- WorkManager periodik (15 menit, constraint jaringan) + segera setelah order `paid`, tutup shift, dan saat jaringan kembali. **Dibangun (P3):** aplikasi mengamati jumlah outbox `pending`; setiap kenaikan meminta `SyncScheduler.syncNow` (debounce 2 detik, menunggu jaringan). Di layar, loop 60 detik menjalankan push lalu pull.
- Pull juga saat aplikasi dibuka dan sebelum Open shift (bila online). **Dibangun (P1):** saat aplikasi di layar: pull langsung, lalu tiap 60 detik selama online, dan segera saat internet kembali. Di latar belakang: WorkManager periodik 15 menit. Pull dijaga mutex sehingga tidak pernah berjalan dua sekaligus.
- Indikator di header register: Online / Offline / n transaksi belum terkirim. Tidak memblokir kasir.

## PIN staf offline

- Verifikasi PIN harus jalan offline. Server mengirim **hash PIN** (argon2id + salt per staf) ke perangkat yang dipasang di outletnya lewat pull; perangkat memverifikasi lokal.
- Kunci setelah 5× salah berlaku lokal (15 menit) dan dilaporkan saat sinkron.
- Reset PIN / staf dinonaktifkan berlaku setelah pull berikutnya. Risiko jendela offline diterima dan dicatat di `AUTH.md`.

## Jam perangkat

- `occurred_at` dari perangkat dipakai untuk laporan; server menyimpan `received_at` sendiri.
- Saat online, perangkat membandingkan jam dengan header `Date` server; selisih > 5 menit → peringatan ke kasir dan flag `clock_skew` di event. **Dibangun (P3):** pembanding = `serverTime` di balasan push, disimpan di `sync_state.clock_skew_millis`; header register menampilkan "Jam tablet tidak sesuai". Flag `clock_skew` dipasang server sendiri dari waktu event vs `received_at`.
- `business_date` dihitung di perangkat dari `occurred_at` + zona waktu outlet + `business_day_starts_at`, lalu **dihitung ulang di server**; bila berbeda, server memakai hasilnya sendiri dan mencatat flag.

## Konflik

| Kasus | Aturan |
|---|---|
| Transaksi | Tidak ada konflik: satu penulis (perangkat pembuat), immutable setelah ditutup |
| Open bill di dua perangkat | Tidak didukung di MVP: open bill milik perangkat pembuatnya |
| "Tidak tersedia" diubah di perangkat & backoffice | Last-write-wins dengan timestamp server saat diterima; perangkat mengirim perubahan lewat outbox |
| Item dihapus di backoffice saat ada di keranjang offline | Transaksi tetap memakai snapshot; tidak ditolak |
| Perangkat dicabut saat offline | Push berikutnya ditolak `device_revoked` untuk event setelah `revoked_at`; event sebelum itu diterima. **Dibangun (P3):** hanya `POST /v1/device/sync/push` yang tetap menerima token yang dicabut; waktu terakhir sebuah item (order: dibuat, ditutup, pembayaran; shift: buka/tutup; kas dan override: kejadian) dibandingkan dengan `revoked_at`. Route perangkat lain tetap 403. Tablet tetap mengirim outbox setelah dicabut, layar Device removed menampilkan jumlah yang belum terkirim, dan Set up again baru aktif setelah outbox kosong (yang ditolak tidak menghalangi). Data yang ditolak tetap di perangkat. Export terenkripsi: lihat Export untuk support |

## Export untuk support

- Settings → Sync → Export data, dan layar Device removed bila masih ada data yang belum masuk ke server. Isinya outbox yang belum terkirim dan yang ditolak, ditambah info perangkat dan status sinkron; data di tablet tidak berubah. File disimpan lewat pemilih file sistem, jadi bisa offline.
- Format `TPX1`: magic, panjang kunci (u16), kunci AES terbungkus RSA-OAEP-SHA256, nonce 12 byte, lalu isi AES-256-GCM. Vektor bersama Go/Kotlin: `testdata/support_export_vector.json`.
- APK hanya memuat kunci publik (`android/app/src/main/assets/support_public_key.pem`). Kunci privat ada di `.secrets/support_private_key.pem` (tidak pernah di-commit) dan wajib punya cadangan: tanpa itu export tidak bisa dibuka. Mengganti pasangan kunci (`make support-keygen`) butuh APK baru.
- Tim Tapumi membuka file dengan `make support-open FILE=export.tpx OUT=export.json`. Hasilnya berisi data penjualan merchant; hapus setelah kasus selesai.

## Online-only

Hal yang memang butuh server: pairing perangkat, aktivasi PIN staf (sekali per kode), login owner di backoffice, laporan lintas perangkat, membuka struk dari tablet lain untuk refund (`SaleLookup`), (P5) stempel Tapumi. Stempel Tapumi offline → diantrekan, lihat `TAPUMI_INTEGRATION.md`.

## Test wajib

- Push yang sama dua kali → satu order di server. **P3:** `TestPushIsIdempotentAndFinalRowsStay` (Go, testcontainers) dan `OutboxPusherTest` (emulator: hari jualan, balasan hilang lalu diulang, item ditolak, selisih jam).
- Matikan jaringan di tengah batch → sebagian diterima, sisa diulang, hasil akhir tanpa duplikat.
- Crash aplikasi setelah bayar sebelum push → order dan outbox masih ada saat dibuka ulang.
- `business_date` offline di batas 04:00 dengan zona `Asia/Jayapura`.
- Migrasi Room dari setiap versi skema yang pernah rilis. **P1:** `core/db/src/androidTest/MigrationTest` (1→2), dijalankan di emulator dengan `./gradlew :core:db:connectedDebugAndroidTest`; belum di CI karena butuh emulator.
