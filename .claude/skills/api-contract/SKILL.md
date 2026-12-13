---
name: api-contract
description: Ubah atau tambah endpoint Tapumi POS lewat kontrak OpenAPI (api/openapi.yaml) sebelum implementasi, lalu generate server Go dan client Kotlin/TS. Gunakan setiap kali endpoint, payload sinkron, atau error API berubah.
---

# Ubah kontrak API

Urutan wajib: **kontrak → generate → implementasi**.

1. Baca `docs/API.md` dan dokumen domain terkait.
2. Ubah `api/openapi.yaml`:
   - Prefix: `/v1/device/*` (tablet, token perangkat), `/v1/backoffice/*` (owner, cookie), `/v1/auth/*`.
   - `camelCase`; uang `integer` rupiah (`format: int64`); tarif `integer` basis poin; waktu ISO 8601 UTC; `businessDate` sebagai `date`.
   - ID entitas transaksi dikirim klien (`uuid`), bukan dibuat server.
   - Error `application/problem+json` dengan `code` dari `docs/API.md`.
   - List: cursor pagination.
3. **Payload sinkron** (push/pull): tambah field baru sebagai opsional; perangkat lama harus tetap bisa push. Jangan pernah mengubah arti field yang ada; field baru + versi skema event bila perlu.
4. `make openapi`. Jangan edit hasil generate.
5. Perbarui `docs/API.md` bila permukaan berubah.

## Checklist

- Tenant tidak pernah dari path/query/body.
- Tidak ada nomor WhatsApp/data member Tapumi di payload POS.
- Endpoint backoffice yang menimbulkan efek uang: `Idempotency-Key`.
