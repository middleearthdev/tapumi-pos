---
name: offline-sync
description: Rancang dan implementasikan entitas atau alur yang ikut sinkron offline-first Tapumi POS (Room + outbox di tablet, push/pull di server, idempotensi ID klien, change_seq, tombstone, konflik). Gunakan saat menambah entitas transaksi/master data baru, mengubah payload sinkron, atau men-debug data ganda/hilang.
---

# Offline sync

Baca `docs/OFFLINE_SYNC.md` dulu. Tentukan dulu jenis entitasnya:

## Entitas transaksi (perangkat → server)

1. ID UUIDv7 dibuat di perangkat; `occurredAt` dari `Clock`; `businessDate` dihitung lokal.
2. Room: entity + `syncState` + `syncedAt`. Tulis data **dan** baris `sync_outbox` dalam satu `withTransaction`.
3. Payload push = agregat utuh yang immutable (atau snapshot terakhir untuk yang masih terbuka, mis. open bill).
4. Server: `INSERT ... ON CONFLICT (id) DO NOTHING` (atau upsert hanya selama status terbuka), hitung ulang `business_date`, validasi; balas `accepted`/`duplicate`/`rejected{code}` per item.
5. Jangan menolak penjualan yang sudah terjadi karena validasi bisnis; tandai flag.
6. Rollup laporan di-enqueue (River, unique per `outlet_id + business_date`).

## Entitas master data (server → perangkat)

1. Kolom `change_seq` + `deleted_at` di Postgres (skill `db-migration`).
2. Tambah ke respons pull (tipe + tombstone), terurut `change_seq`.
3. Room: upsert by id, hapus saat tombstone; transaksi lama memakai snapshot sehingga tidak terpengaruh.
4. Bila perangkat boleh mengubahnya (hanya "Tidak tersedia"), kirim lewat outbox dan pakai last-write-wins dengan waktu terima server.

## Checklist

- [ ] Alur bekerja di mode pesawat dari awal sampai struk.
- [ ] Push diulang = tanpa duplikat (test).
- [ ] Crash setelah tulis lokal sebelum push → data + outbox selamat (test).
- [ ] Field payload baru opsional; perangkat versi lama tetap bisa push.
- [ ] Migrasi Room + Postgres ada dan dites.
- [ ] Indikator sinkron di UI tetap benar (jumlah pending).
