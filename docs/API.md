# API.md — Tapumi POS

Konvensi sama dengan Tapumi (`../cafely/docs/API.md`): prefix `/v1`, payload `camelCase`, uang `integer` rupiah, waktu ISO 8601 UTC, error `application/problem+json` (`type`, `title`, `status`, `detail`, `code`), list dengan cursor (`{items, nextCursor}`).

## Permukaan (rencana)

| Prefix | Pemakai | Auth |
|---|---|---|
| `/v1/device/pairing` | Perangkat baru | publik + kode pairing |
| `/v1/device/sync/push`, `/v1/device/sync/pull` | Aplikasi kasir | token perangkat (Bearer) + `X-Device-Id` |
| `/v1/device/me` | Aplikasi kasir | token perangkat |
| `/v1/backoffice/*` | Web backoffice (owner) | cookie sesi |
| `/v1/backoffice/outlets/{id}/catalog/*` | owner | katalog, Tambahan, diskon, metode bayar |
| `/v1/backoffice/outlets/{id}/devices*` | owner | pairing, cabut, status sinkron |
| `/v1/backoffice/outlets/{id}/staff*` | owner | staf, kode aktivasi PIN |
| `/v1/backoffice/reports/*` | owner | ringkasan, per item, per metode, per shift, export CSV |
| `/v1/auth/*` | owner | Google (`/google/login`, `/google/callback`, di luar kontrak), `session`, `logout`, dev login; passkey menyusul |
| `/v1/backoffice/outlets`, `/v1/backoffice/outlets/{id}` | owner | daftar outlet; baca & ganti pengaturan (pajak, service, hari bisnis, pembulatan, struk). Edisi tidak bisa diubah di sini. Validasi gagal → 400 `validation_failed`, `detail` berisi baris `field: pesan` |

- Aplikasi kasir hampir hanya memakai **push/pull**; tidak ada endpoint CRUD per transaksi untuk perangkat. Ini menjaga satu jalur penulisan yang idempoten.
- Push membalas status per item (`accepted`, `duplicate`, `rejected` + `code`), HTTP 200 walau sebagian ditolak; 401/403 hanya untuk token/perangkat.
- Header `Idempotency-Key` tidak dipakai di push (idempotensi dari ID entitas); tetap wajib untuk endpoint backoffice yang membuat efek uang (mis. refund dari backoffice bila nanti ada).

## Kode error penting

`device_revoked`, `pairing_not_found`, `shift_not_open`, `order_closed`, `override_required`, `refund_exceeds_paid`, `price_mismatch` (flag, bukan penolakan), `login_failed`, `pin_locked`.
