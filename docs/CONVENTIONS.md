# CONVENTIONS.md — Tapumi POS

Mengikuti `../cafely/docs/CONVENTIONS.md` (Go, SQL, TypeScript, git) dengan tambahan di bawah.

## Umum

- Kode, simbol, komentar, commit: **Inggris**. UI, struk: **Indonesia** (judul/tombol Inggris sesuai `CLAUDE.md` → Bahasa UI).
- Komentar kode **maksimal 1 baris**, menjelaskan *kenapa*.
- Conventional Commits (`feat(sync): ...`, `fix(printer): ...`). Branch utama `development`; `feat/...`, `fix/...`.
- Monorepo: kontrak + backend + Android + web boleh dalam satu PR bila satu fitur.

## Go

- Struktur modul `service.go`, `handler.go`, `store.go`, `jobs.go`; `clock.Clock`; `db.InMerchantTx`; tanpa ORM (sqlc); jangan panggil modul lain di dalam transaksi.
- `core/money`: satu-satunya tempat perhitungan harga, pajak, service, diskon proporsional, pembulatan.

## Kotlin

- Compose + ViewModel + `StateFlow`; logika domain (money, receipt renderer, business date, sync planner) di modul **murni Kotlin/JVM** tanpa Android API agar bisa di-unit test cepat.
- Room: semua penulisan transaksi + outbox dalam satu `withTransaction`. Migrasi bernomor + test.
- Uang `Long`, tarif `Int` basis poin. Dilarang `Double`/`Float`/`BigDecimal` untuk uang (BigDecimal tidak perlu karena rupiah tanpa desimal).
- Waktu lewat interface `Clock`; jangan `System.currentTimeMillis()` di domain.
- String UI di `res/values/strings.xml`; cek dengan skill `ui-copy`.
- Lint `ktlint`, `detekt` opsional; test JUnit + Turbine; Compose UI test untuk alur bayar dan PIN.

## Vektor test bersama

`testdata/pricing_vectors.json` dan `testdata/business_date_vectors.json` di root dipakai test Go **dan** Kotlin. Mengubah aturan perhitungan = ubah vektor dulu, lalu dua implementasi.

## Definition of Done

- Kontrak OpenAPI diperbarui & di-generate.
- Migrasi Postgres dan Room + test lulus.
- Alur kasir yang disentuh dites dalam **mode pesawat**.
- Aturan di `PRODUCT.md`, `ORDERS.md`, `PAYMENTS.md`, `OFFLINE_SYNC.md` tidak dilanggar dan punya test.
- Tanpa PII di log.

## Tampilan web backoffice

- Mengikuti web owner Tapumi (`../cafely/web/merchant`): token warna terang/gelap, Plus Jakarta Sans, sidebar, kartu, badge, dan tab. Token ada di `web/ui/src/styles.css`; jangan menulis warna langsung di halaman.
- Komponen dasar di `web/ui` (dipakai backoffice dan admin) (`PageHeader`, `Tabs`, `Kpi`, `Badge`, `Dialog`, `ConfirmButton`, `SwitchRow`, `Empty`). Form panjang memakai `Dialog drawer`, form pendek `Dialog` biasa.
- Halaman owner ada di `app/(owner)/`; outlet terpilih dibaca lewat `useOutletSelection` dan disimpan per merchant di browser.
- Kartu "Tapumi POS for Android" di Cashiers & Devices hanya tampil bila `NEXT_PUBLIC_ANDROID_APP_URL` (halaman unduh aplikasi) diisi saat build.
