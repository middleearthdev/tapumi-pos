---
name: db-migration
description: Buat migration goose (Postgres) dan/atau migrasi Room (Android) untuk Tapumi POS, lengkap dengan merchant_id, RLS, constraint immutable transaksi, change_seq, dan test migrasi. Gunakan setiap kali skema server atau database lokal tablet berubah.
---

# Migrasi skema

## Postgres (goose)

1. Baca `docs/DATA_MODEL.md`. Satu perubahan per file `backend/db/migrations/NNNNN_<desc>.sql`, `-- +goose Up/Down`. Jangan edit migrasi yang sudah di-merge.
2. Tabel bisnis: `id uuid primary key`, `merchant_id uuid not null`, (`outlet_id` bila per outlet), `created_at timestamptz default now()`; uang `bigint`, tarif `int` (basis poin) dengan `check (x >= 0)`.
3. RLS: `enable row level security` + policy `merchant_id = current_setting('app.merchant_id')::uuid`.
4. Master data: kolom `change_seq bigint not null` diisi trigger dari sequence; soft delete `deleted_at` (tombstone untuk pull). Index `(merchant_id, change_seq)`.
5. Transaksi: trigger yang menolak `UPDATE`/`DELETE` pada order `paid`/`voided`, dan pada tabel append-only (`order_lines` setelah order tutup, `payments`, `refunds`, `cash_movements`, `overrides`, shift tertutup).
6. Unique untuk aturan bisnis: `(outlet_id, receipt_no)`, `(outlet_id, device_code)`, satu shift terbuka per perangkat (`unique (device_id) where closed_at is null`).
7. Query sqlc di `backend/db/queries/*.sql` (selalu filter `merchant_id`), `make sqlc`.
8. Integration test (testcontainers) untuk constraint & RLS.

## Room (Android)

1. Naikkan `version` database, tulis `Migration(n, n+1)` eksplisit di `core/db/migrations/`; ekspor skema (`room.schemaLocation`) dan commit JSON skemanya.
2. Dilarang `fallbackToDestructiveMigration` (data `pending` bisa hilang).
3. Test `MigrationTestHelper` dari **setiap** versi yang pernah rilis ke versi terbaru, dengan baris `pending` di outbox yang harus tetap utuh.
4. Kolom baru di entitas yang dikirim push: opsional di kontrak (`api-contract`).
