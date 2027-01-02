# CLAUDE.md

Panduan kerja untuk Claude Code (dan developer) di repo **Tapumi POS**.

> **Status (2026-12-24): P0–P2 selesai dan sudah di-merge ke `development`; P3 sinkron (push + rollup) sudah di-merge; P3 cetak dibangun** (branch `feat/p3-printing`) dan celah P3 ditutup (branch `feat/p3-gaps`: tiket TAMBAHAN/BATAL, push perangkat dicabut, Settings → Sync), menunggu uji di printer fisik; redesign UI kasir (rel kiri, Payment/Lunas/Close shift layar penuh, sheet Void item, kartu Open Bills) di branch `feat/ui-redesign`; **P4 Laporan & refund dibangun** dan sudah di-merge; **preset diskon, koreksi shift, refund struk tablet lain, pindah meja, dan split bill dibangun** (branch `feat/register-advanced`; open bill bersama antar tablet ditunda); berikutnya (2027-01-01): stabilkan → uji perangkat nyata → pilot & rilis (P6) → integrasi Tapumi (P5), lihat `docs/ROADMAP.md` → Urutan berikutnya. Keputusan awal (2026-12-13): aplikasi kasir **Android tablet**, **offline-first**, backend **repo, service, server, dan database terpisah** dari Tapumi (integrasi menu & loyalti lewat API resmi, nanti; **fokus sekarang membangun POS**), pembayaran rilis pertama **tunai + QRIS statis/EDC dicatat manual** (tanpa payment gateway). Keputusan yang masih terbuka ada di `docs/ROADMAP.md` → Keputusan terbuka. Lihat `docs/ROADMAP.md`.

Baca dokumen ini dulu, lalu dokumen di `docs/` yang relevan dengan tugas:

| Dokumen | Isi |
|---|---|
| `docs/PRODUCT.md` | Produk, peran, fitur, aturan bisnis (sumber kebenaran perilaku) |
| `docs/ORDERS.md` | Pesanan: keranjang, Varian & Tambahan, diskon, pajak & service, nomor struk, void, refund |
| `docs/PAYMENTS.md` | Metode bayar (tunai, QRIS statis, EDC manual), shift & kas laci, setoran |
| `docs/OFFLINE_SYNC.md` | Offline-first: database lokal, outbox, sinkron push/pull, konflik, penomoran offline |
| `docs/ARCHITECTURE.md` | Komponen sistem, URL, modul backend, infrastruktur |
| `docs/DATA_MODEL.md` | Skema Postgres + Room, constraint, aturan multi-tenant |
| `docs/API.md` | Konvensi API, permukaan endpoint, error |
| `docs/AUTH.md` | Login owner (web), perangkat kasir (pairing + PIN), izin manajer (PIN override) |
| `docs/ADMIN.md` | Admin platform untuk tim Tapumi (merchant, kesehatan tablet, audit) |
| `docs/PRINTING.md` | Printer thermal ESC/POS, struk, tiket dapur, laci uang |
| `docs/ANDROID.md` | Aplikasi kasir Android tablet: stack, struktur, layout, design system, hardware |
| `docs/REPORTS.md` | Laporan penjualan, tutup hari, export |
| `docs/TAPUMI_INTEGRATION.md` | Integrasi dengan Tapumi (loyalti stempel, menu, "Tidak tersedia", akun) |
| `docs/CONVENTIONS.md` | Gaya kode Go / Kotlin / TypeScript, git, testing |
| `docs/ROADMAP.md` | Fase P0–P6, kriteria selesai, keputusan terbuka |
| `docs/guide/` | Panduan pemakaian untuk owner, manajer, dan kasir (`README.md`), daftar fitur, lembar kasir A4; sumber halaman publik `/help` di backoffice; perbarui saat layar atau alur berubah |
| `docs/MARKET_RESEARCH.md` | Kompetitor, pasar F&B Indonesia, klasifikasi usaha, edisi POS (riset, bukan aturan) |

Konteks Tapumi (produk induk, stack, brand) ada di repo `../cafely` (`CLAUDE.md`, `docs/`). Baca dari sana bila perlu, jangan disalin ke sini kecuali sudah diputuskan berlaku untuk POS.

## Produk dalam 5 kalimat

Tapumi POS adalah aplikasi kasir untuk bisnis F&B di Indonesia (kedai, cafe, restoran, bakery), produk kedua dari keluarga Tapumi.
Kasir mencatat pesanan di **tablet Android**, menerima pembayaran **tunai, QRIS statis, atau EDC** (dicatat manual), lalu mencetak struk di printer thermal.
Aplikasi tetap bisa berjualan saat internet putus (**offline-first**); transaksi disinkron ke server saat online lagi.
Owner melihat laporan penjualan, mengatur menu, harga, pajak, dan staf dari **web backoffice**.
Ke depan Tapumi POS terhubung ke Tapumi: kasir memberi **stempel** Tapumi dari transaksi, dan menu/ketersediaan bisa dikirim ke halaman pelanggan Tapumi.

## Brand

- Penyelenggara sama dengan Tapumi: **PT Bungah Elinika Inovasi Digital** (detail legal di `../cafely/web/marketing/lib/legal.ts`).
- Nama kerja: **Tapumi POS**. Nama komersial final belum diputuskan (lihat Keputusan terbuka): copy Tapumi melarang kata "POS", jadi nama ini **tidak** dipakai di copy Tapumi (aplikasi pelanggan, Tapumi Bisnis, situs `tapumi.app`) sampai founder memutuskan.
- Identifier usulan: package Android `id.tapumi.pos`, module Go `github.com/middleearthdev/tapumi-pos`, backoffice `pos.tapumi.app`, API `api.pos.tapumi.app`.
- Font dan maskot mengikuti Tapumi (`../cafely/docs/DESIGN_SYSTEM.md`); palet POS sendiri, utama Electric Blue `#1769E0` (`docs/ANDROID.md` → Warna); aplikasi kasir mengutamakan keterbacaan dan kecepatan, maskot hanya di layar kosong/status.

## Bahasa UI

Sama dengan Tapumi (`../cafely/CLAUDE.md` → Bahasa UI):
- **Inggris Title Case** untuk judul halaman, navigasi, tab: Orders, Menu, Shift, Reports, Settings, Cashiers & Devices, Team.
- **Inggris sentence case** untuk tombol: Charge, Pay, Save changes, Open shift, Close shift, Print receipt, Void item, Try again.
- **Indonesia** (sapaan "kamu", singkat, pakai "tidak") untuk deskripsi, helper, validasi, notifikasi, empty state, error, dan isi struk.
- Istilah wajib: **Varian** (bukan "ukuran"), **Tambahan** (modifier/add-on), **Tidak tersedia** (bukan "Habis"), **stempel** (bukan poin), **owner** untuk pemilik bisnis di UI staf.

## Stack

| Lapisan | Teknologi |
|---|---|
| Backend | Go, modular monolith, `chi`, `pgx/v5`, `sqlc`, `goose`, `River`, `go-redis`, `slog` (sama dengan Tapumi) |
| Database | PostgreSQL (sumber kebenaran server), Redis sejak awal (data sementara saja) |
| Aplikasi kasir | Android tablet, Kotlin + Jetpack Compose, **Room** (SQLite) sebagai database lokal, **WorkManager** untuk sinkron, OkHttp + kotlinx.serialization, ZXing (scan QR), DI manual, `minSdk 28` |
| Web backoffice | Next.js (App Router, TypeScript), **ekspor statis** (`output: 'export'`), tanpa server Node |
| Kontrak API | OpenAPI 3.1 di `api/openapi.yaml` → generate server Go + client Kotlin/TS |
| Hardware | Printer thermal ESC/POS 58/80 mm (Bluetooth, USB, LAN), printer bawaan terminal POS Android, printer label TSPL, laci uang via printer, scanner barcode HID |

Bahasa hanya **Go, Kotlin, TypeScript**. Tidak memakai Rust/C++ lewat JNI, Flutter, atau React Native (alasan: `docs/ARCHITECTURE.md` → Keputusan stack).

## Struktur repo (monorepo, rencana)

```
/backend            Go module github.com/middleearthdev/tapumi-pos
  /cmd/api          HTTP API
  /cmd/worker       worker River
  /cmd/migrate      migrasi goose ter-embed
  /cmd/seed         data dev
  /cmd/admin        tambah admin platform pertama
  /internal/<modul> auth, tenant, device, catalog, order, payment, shift, sync, report, tapumi, billing, platform (admin)
  /internal/core    config, clock, bizday, ids, money, db, dbq (sqlc), httpx, problem, logging, ratelimit, jobs
  /db/migrations    goose SQL
  /db/queries       sqlc .sql
/android            aplikasi kasir: /app, /core/{api,db,sync,printer,designsystem,auth}, /feature/{register,orders,shift,settings}
/web/backoffice     web owner (Next.js)
/web/admin          web admin platform untuk tim Tapumi (Next.js)
/web/ui             komponen dan gaya bersama backoffice + admin
/web/api-client     client TS hasil generate
/api/openapi.yaml   kontrak API
/docs               dokumen produk & teknis
```

Berbeda dengan Tapumi, Android **tidak** dipisah ke repo sendiri: satu repo, satu PR untuk kontrak + backend + klien.

## Aturan yang TIDAK boleh dilanggar

1. **Uang `int64` rupiah.** Tidak pernah float, di Go, Kotlin, TypeScript, maupun SQL (`bigint`). Pembulatan hanya di titik yang ditentukan `docs/ORDERS.md`.
2. **Transaksi yang sudah dibayar tidak pernah diubah atau dihapus.** Koreksi = event baru (refund, void) yang menunjuk transaksi asal. Tabel order/payment/shift event **append-only** setelah order ditutup.
3. **Offline-first.** Semua alur kasir (buka shift, pesanan, bayar, struk, tutup shift) harus jalan tanpa internet. Jangan menambah langkah kasir yang butuh server, kecuali disebut online-only di `docs/OFFLINE_SYNC.md`.
4. **ID dibuat di perangkat (UUIDv7)** untuk semua entitas transaksi; server menerima ID klien dan **idempoten** berdasarkan ID itu. Sinkron yang diulang tidak boleh menggandakan penjualan.
5. **Tanpa payment gateway dan tanpa data kartu** di rilis pertama. QRIS statis dan EDC hanya **dicatat** (metode + nomor referensi opsional); aplikasi tidak pernah meminta atau menyimpan nomor kartu, PIN kartu, atau CVV.
6. **Void sebelum bayar, refund setelah bayar**, keduanya wajib alasan; refund, void item yang sudah dicetak ke dapur, diskon manual di atas batas, dan buka laci tanpa transaksi wajib **PIN manajer/owner** (override) dan tercatat.
7. **Shift wajib.** Penjualan hanya bisa dibuat dalam shift terbuka di perangkat itu; tutup shift = hitung kas fisik, selisih dicatat, tidak bisa diedit setelah ditutup.
8. **Hari bisnis outlet** (`business_date`, pergantian di `business_day_starts_at`, default 04:00, zona waktu outlet) dipakai untuk laporan, nomor struk harian, dan tutup hari. Bukan tengah malam.
9. **Pajak dan service charge dikonfigurasi per outlet**, tidak di-hardcode. Struk menampilkan rincian sesuai `docs/ORDERS.md`.
10. **Tidak menyebut brand pihak ketiga** di UI dan copy, kecuali integrasi resmi yang dipakai (mis. Google, WhatsApp) dan nama metode bayar yang umum (QRIS, Debit, Kredit). Tidak ada integrasi aplikasi pesan-antar di rilis pertama.
11. **Integrasi Tapumi lewat API resmi Tapumi saja**, tidak pernah query langsung ke database Tapumi. Aturan privasi Tapumi tetap berlaku: POS tidak menerima nomor WhatsApp pelanggan, hanya token/QR member yang dipindai (lihat `docs/TAPUMI_INTEGRATION.md`).

## Aturan teknis inti

- **Multi-tenant:** setiap tabel bisnis punya `merchant_id` (+ `outlet_id` bila per outlet); setiap query difilter `merchant_id` + RLS. `merchant_id` diambil dari sesi/token perangkat, tidak pernah dari parameter request.
- **Waktu:** `timestamptz` UTC di server; di perangkat simpan epoch millis UTC + zona waktu outlet. Logika domain menerima `clock.Clock` (Go) / `Clock` (Kotlin), jangan `time.Now()` / `System.currentTimeMillis()` langsung.
- **Jam perangkat tidak dipercaya** untuk keamanan: server mencatat `received_at` sendiri; `occurred_at` dari perangkat dipakai untuk laporan, dengan deteksi selisih jam (lihat `docs/OFFLINE_SYNC.md`).
- **Snapshot harga:** baris order menyimpan nama, harga, pajak saat transaksi; perubahan menu tidak mengubah transaksi lama.
- **Redis hanya untuk data yang boleh hilang** (kode pairing, rate limit, anti-replay, cache, pub/sub). Sumber kebenaran Postgres (server) dan Room (perangkat, sampai tersinkron).
- **Job latar belakang** lewat River, idempoten. Sinkron di perangkat lewat WorkManager, idempoten.
- Error API `application/problem+json` (RFC 9457).
- **Tanpa PII di log.** Nomor HP tersamar.
- **Bahasa:** kode, simbol, komentar, commit dalam **bahasa Inggris**; UI dan struk Bahasa Indonesia.
- **Komentar kode maksimal 1 baris** di semua bahasa; penjelasan panjang ke `docs/`.

## Perintah (rencana, dibuat di P0)

```
make dev            # postgres + redis via docker compose, migrate, api + worker hot reload
make migrate        # goose up
make seed           # merchant, outlet, menu, staf, perangkat dev
make sqlc           # generate query
make openapi        # generate server Go + client Kotlin/TS
make test           # unit test
make test-int       # integration test (testcontainers)
make lint           # golangci-lint, ktlint, eslint + tsc
make build-android  # APK debug kasir
```

## Agen & skill Claude

| Agen (`.claude/agents/`) | Wilayah | Skill |
|---|---|---|
| `pos-backend-go` | `backend/`, skema DB, endpoint sinkron | `api-contract`, `db-migration`, `pos-business-rule-test`, `offline-sync` |
| `pos-android` | `android/` (aplikasi kasir tablet) | `compose-register-screen`, `offline-sync`, `receipt-printing`, `ui-copy`, `api-contract` |
| `pos-web-backoffice` | `web/` (backoffice owner) | `ui-copy`, `api-contract` |
| `pos-domain` | aturan kasir F&B Indonesia: pajak, struk, shift, alur kasir, riset kompetitor (tanpa kode) | — |

Untuk strategi bisnis (harga, segmen, prioritas), pakai agen `jeffbozz` di repo `../cafely`.

Fitur lintas lapisan: kontrak dulu (`api-contract`), lalu backend, lalu Android/web.

## Cara bekerja di repo ini

- Ubah kontrak `api/openapi.yaml` dulu, generate, lalu implementasi.
- Perubahan skema = migration baru; skema Room memakai migrasi Room bernomor, **tidak pernah** `fallbackToDestructiveMigration` (data penjualan belum tersinkron bisa hilang).
- Setiap aturan bisnis di `docs/ORDERS.md`, `docs/PAYMENTS.md`, `docs/OFFLINE_SYNC.md` harus punya test.
- Saat ragu soal perilaku produk, ikuti `docs/PRODUCT.md`; kalau tidak tercakup, **tanyakan**, jangan menebak.
- Perubahan yang menyentuh Tapumi (endpoint baru di Tapumi, aturan produk Tapumi) dikerjakan di repo `../cafely` dengan aturannya sendiri; catat di `docs/TAPUMI_INTEGRATION.md`.
