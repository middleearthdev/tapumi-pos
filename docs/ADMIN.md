# ADMIN.md — Admin platform Tapumi POS

Web untuk **tim Tapumi** (bukan owner): `web/admin`, `admin.pos.tapumi.app`, lokal `http://localhost:3200`. Terpisah dari admin Tapumi di `../cafely/web/admin` karena server dan database POS sendiri.

## Isi (versi pertama, 2026-12-24)

| Halaman | Isi |
|---|---|
| Dashboard | jumlah merchant, outlet, tablet; **Perlu perhatian** (transaksi ditolak, tablet tidak sinkron > 24 jam, onboarding macet, tidak ada penjualan > 7 hari); kesehatan database, Redis, worker; aktivitas admin |
| Merchants | daftar + cari, **Add merchant** (nama, owner + email Google + WhatsApp, outlet pertama + zona waktu) → pesan undangan untuk disalin |
| Onboarding | checklist per outlet: owner masuk → menu terisi → tablet terpasang → PIN siap → penjualan pertama. **Macet** = belum lengkap > 7 hari sejak outlet dibuat |
| Detail merchant | **langkah berikutnya** (hal pertama yang menahan merchant + tombolnya), kartu per outlet (progres 5 langkah, tablet), kontak owner + **Change owner**, 5 aktivitas admin terakhir; **Add outlet**; ganti nama dan nonaktifkan/aktifkan di menu ⋯ |
| Device Health | tablet yang > 24 jam tidak sinkron atau transaksinya ditolak server |
| Audit Log | semua perubahan admin, terbaru dulu; filter jenis, merchant, admin |
| Admins | tambah dan nonaktifkan admin |

Ditunda: langganan & tagihan (keputusan terbuka #2), masuk sebagai owner, tiket bantuan, peran admin yang berbeda-beda.

## Aturan

1. **Admin tidak melihat angka penjualan, menu, atau nama staf merchant**, hanya identitas merchant, owner, outlet, kondisi tablet, dan checklist sudah/belum. Tanggal penjualan terakhir hanya muncul untuk outlet yang berhenti berjualan.
2. **Nonaktif menutup backoffice, bukan penjualan.** Owner langsung keluar dan tidak bisa masuk. Tablet yang sudah terpasang tetap berjualan, pull, dan push, supaya tidak ada transaksi hilang; pasang tablet baru otomatis tertutup karena kodenya dibuat di backoffice. Untuk menghentikan satu tablet, owner mencabutnya di Cashiers & Devices.
3. **Satu email owner hanya untuk satu merchant** (409 `owner_email_taken`), karena sesi owner hanya membuka satu merchant.
4. **Ganti email owner** mengeluarkan owner lama dan melepas ikatan akun Google-nya; login Google pertama dengan email baru mengikat akun baru.
5. **Outlet baru selalu edisi Counter** sampai edisi lain dibuat. Owner otomatis ditugaskan ke outlet baru supaya bisa membuat PIN.
6. **Setiap perubahan mencatat satu baris `admin_audit_log`** di transaksi yang sama; tabelnya append-only (trigger). Karena tidak bisa dihapus, log **tidak memuat nama, email, atau nomor owner**; perubahan owner hanya mencatat kolom mana yang berubah.
7. **Alasan wajib** saat menonaktifkan merchant dan mengganti email owner; tampil di Audit Log.
8. **WhatsApp owner hanya kontak** (`merchants.owner_phone_enc`, terenkripsi; lihat `ARCHITECTURE.md` → Data pribadi), bukan untuk masuk. Undangan disalin dan dikirim admin sendiri; platform tidak mengirim pesan.
9. Semua admin punya izin yang sama. Admin tidak bisa menonaktifkan dirinya sendiri.

## Login

Google OIDC lewat `/v1/admin/auth/google/login` dan `/callback`; email harus terdaftar dan aktif di `platform_admins`. Cookie **`pasid`** (HttpOnly, 12 jam) terpisah dari `psid` milik owner, dengan aturan CSRF yang sama (`AUTH.md`). Di Google Cloud daftarkan redirect URI `{ADMIN_URL}/v1/admin/auth/google/callback`.

Admin pertama dibuat di server: `go run ./cmd/admin add <email-google> "<nama>"` (`make admin EMAIL=… NAME=…`). Lokal: seed membuat `admin@tapumi.test` untuk Dev sign-in.

## Teknis

- `internal/platform` berjalan sebagai pemilik tabel di luar RLS; hanya handler `/v1/admin/*` dan `cmd/admin` yang boleh memanggilnya. Role `tapumipos_merchant` tidak punya akses ke tabel admin.
- Tampilan memakai paket bersama `web/ui` (sama dengan backoffice).
- Worker dianggap sehat bila heartbeat per jam selesai dalam 90 menit terakhir dan tidak ada job menunggu > 5 menit.
- "Penjualan pertama" dan "tidak ada penjualan" dibaca dari `daily_sales`, jadi muncul setelah rollup.
- Test: `internal/httpapi/admin_integration_test.go`.
