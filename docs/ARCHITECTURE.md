# ARCHITECTURE.md — Tapumi POS

## Komponen

```
┌───────────────────────┐   push/pull (HTTPS, token perangkat)   ┌─────────────────────┐
│ Aplikasi kasir Android│ ─────────────────────────────────────► │  API Go (cmd/api)   │
│ Room + outbox + printer│ ◄───────────────────────────────────── │  + worker (River)   │
└───────────┬───────────┘                                        └──────┬──────┬───────┘
            │ ESC/POS (BT/USB/LAN)                                       │      │
      Printer thermal, laci                                       Postgres   Redis
                                                                         │
┌───────────────────────┐   cookie sesi owner                            │
│ Web backoffice (Next) │ ─────────────────────────────────────────────►│
└───────────────────────┘                                                │
                                            API resmi Tapumi (P5) ◄─────┘ modul tapumi
```

## URL (usulan)

| Komponen | URL |
|---|---|
| API | `api.pos.tapumi.app/v1` |
| Backoffice | `pos.tapumi.app` |
| APK (sebelum Play Store) | `pos.tapumi.app/android` |

## Modul backend (`backend/internal/`)

| Modul | Isi |
|---|---|
| `auth` | sesi owner (Google, passkey), sesi PIN perangkat, override |
| `tenant` | merchant, outlet, pengaturan outlet (zona waktu, hari bisnis, pajak, service, pembulatan) |
| `device` | pairing, token perangkat, `deviceCode`, pencabutan |
| `catalog` | kategori, item, Varian, grup Tambahan, preset diskon, metode bayar, "Tidak tersedia" |
| `order` | penerimaan order dari sinkron, validasi ulang harga, refund |
| `payment` | pembayaran per order, metode |
| `shift` | shift, kas masuk/keluar, tutup shift, adjustment |
| `sync` | endpoint push/pull, `change_seq`, tombstone, status per perangkat |
| `report` | agregat harian (tabel ringkasan diisi job), export CSV |
| `tapumi` | client API Tapumi (P5): stempel, menu, ketersediaan |
| `billing` | langganan (pola Tapumi; keputusan terbuka) |

Aturan modul sama dengan Tapumi: modul lain dipanggil lewat interface `service`, tidak query tabel modul lain; event lintas modul lewat job River; jangan panggil modul lain dari dalam transaksi.

## Laporan

Laporan tidak dihitung dari tabel transaksi mentah setiap request. Job River `report.rollup` (idempoten per `outlet_id` + `business_date`) mengisi `daily_sales`, `daily_item_sales`, `daily_payment_totals` setiap push diterima; transaksi offline yang datang terlambat memicu rollup ulang hari itu.

## Infrastruktur

Sama dengan Tapumi (VPS + Docker Compose + Caddy + Cloudflare, GHCR, backup harian; `../cafely/docs/DEPLOY.md`). Database **terpisah** dari Tapumi. Apakah satu VPS dengan Tapumi atau terpisah: keputusan saat P6.
