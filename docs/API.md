# API.md — Tapumi POS

Konvensi sama dengan Tapumi (`../cafely/docs/API.md`): prefix `/v1`, payload `camelCase`, uang `integer` rupiah, waktu ISO 8601 UTC, error `application/problem+json` (`type`, `title`, `status`, `detail`, `code`), list dengan cursor (`{items, nextCursor}`).

## Permukaan (rencana)

| Prefix | Pemakai | Auth |
|---|---|---|
| `/v1/device/pairing` | Perangkat baru | publik + kode pairing |
| `/v1/device/sync/push`, `/v1/device/sync/pull` | Aplikasi kasir | token perangkat (Bearer). Pull dibangun di P1 (`?cursor=`, halaman `{nextCursor, hasMore, outlet?, categories, items, modifierGroups, staff, discountPresets}`), push di P3 (`{items: [{id, entity, order|shift|cashMovement|override|pinLockout|…}]}` ≤ 100 → `{results, serverTime}`) |
| `/v1/device/images/{kind}` | Aplikasi kasir | token perangkat; gambar `qris` atau `logo` outlet (base64 + hash) |
| `/v1/backoffice/outlets/{id}/images/{kind}` | owner | baca, ganti, hapus gambar `qris` atau `logo` (PNG/JPEG ≤ 1 MB, ≤ 2000 px) |
| `/v1/device/me` | Aplikasi kasir | token perangkat |
| `/v1/device/sales?receiptNo=` | Aplikasi kasir | token perangkat; penjualan lunas di outlet yang sama beserta semua refund-nya, untuk refund di tablet lain (online). 404 bila belum tersinkron, belum lunas, atau milik outlet lain |
| `/v1/device/staff/{id}/activate` | Aplikasi kasir | token perangkat + kode aktivasi 8 angka; menyetel PIN staf (online) |
| `/v1/backoffice/*` | Web backoffice (owner) | cookie sesi |
| `/v1/backoffice/outlets/{id}/catalog`, `…/categories*`, `…/items*` (+ `/availability`), `…/modifier-groups*` | owner | katalog, Varian, Tambahan (ditulis ke draf), Tidak tersedia (langsung); metode bayar diatur di pengaturan outlet (P2) |
| `/v1/backoffice/outlets/{id}/menu/publish`, `…/menu/draft` | owner | `POST` kirim draf ke perangkat (409 `menu_empty` bila tanpa item); `DELETE` buang draf |
| `/v1/backoffice/outlets/{id}/menu-imports`, `…/{importId}` | owner | kirim 1–5 foto JPEG base64 (≤ 2 MB, ≤ 2048 px), lalu cek status; hasil masuk ke draf. 403 `feature_disabled` bila server tidak punya kunci AI, 429 di atas 10 per jam per outlet |
| `/v1/backoffice/outlets/{id}/devices*`, `…/device-pairings*` | owner | daftar & cabut perangkat, buat/pantau/batalkan kode pairing |
| `/v1/backoffice/staff*` | owner | staf lintas outlet (penugasan outlet di body), `…/{id}/activation` membuat kode PIN |
| `/v1/backoffice/reports/*` | owner | ringkasan, per item, per metode, per shift, void & refund, per jam, pajak (`REPORTS.md`); CSV dibuat di browser |
| `/v1/admin/*` | Web admin platform (tim Tapumi) | cookie sesi admin `pasid`; merchant, outlet, perangkat, audit, admin (`ADMIN.md`) |
| `/v1/auth/*` | owner | Google (`/google/login`, `/google/callback`, di luar kontrak), `session`, `logout`, dev login; passkey menyusul |
| `/v1/backoffice/outlets`, `/v1/backoffice/outlets/{id}` | owner | daftar outlet; baca & ganti pengaturan (pajak, service, hari bisnis, pembulatan, struk; sejak P2 juga preset Counter, tipe pesanan, nama pesanan, metode bayar, batas kas keluar, blind close, kunci otomatis). Edisi tidak bisa diubah di sini. Validasi gagal → 400 `validation_failed`, `detail` berisi baris `field: pesan` |

- Aplikasi kasir hampir hanya memakai **push/pull**; tidak ada endpoint CRUD per transaksi untuk perangkat. Ini menjaga satu jalur penulisan yang idempoten.
- Push membalas status per item (`accepted`, `duplicate`, `rejected` + `code`), HTTP 200 walau sebagian ditolak; 401/403 hanya untuk token/perangkat.
- Pengecualian konvensi waktu: payload push memakai epoch millis perangkat (`…AtMillis`), karena dikirim persis seperti tersimpan di outbox. Server menyimpannya sebagai `timestamptz`.
- Header `Idempotency-Key` tidak dipakai di push (idempotensi dari ID entitas); tetap wajib untuk endpoint backoffice yang membuat efek uang (mis. refund dari backoffice bila nanti ada).

## Kode error penting

`device_revoked`, `pairing_not_found`, `activation_invalid` (kode PIN salah, kedaluwarsa, atau sudah dipakai), `validation_failed`, `rate_limited`, `shift_not_open`, `order_closed`, `override_required`, `receipt_conflict` (push: nomor struk sudah dipakai order lain), `price_mismatch`, `clock_skew`, `business_date_mismatch`, `refund_exceeds_paid`, `order_missing` (flag, bukan penolakan), `login_failed`, `pin_locked`.
