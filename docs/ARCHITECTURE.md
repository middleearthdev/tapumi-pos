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
│ Backoffice (statis)   │ ─────────────────────────────────────────────►│
└───────────────────────┘                                                │
                                            API resmi Tapumi (P5) ◄─────┘ modul tapumi
```

## Keputusan stack (2026-12-13)

Kriteria: cepat, hemat resource, APK kecil, dukungan printer/hardware luas.

| Lapisan | Keputusan | Alasan |
|---|---|---|
| Aplikasi kasir | **Kotlin native + Jetpack Compose** | Akses langsung Bluetooth, USB, LAN, dan SDK vendor terminal POS (semuanya Java/Kotlin); APK paling kecil di antara framework UI modern; sama dengan Tapumi Bisnis Android. Flutter/React Native tetap butuh Kotlin untuk hardware dan menambah 5–12 MB. |
| Backend | **Go** | Satu biner, RAM puluhan MB, sama dengan Tapumi. Beban POS (terima sinkron, rollup laporan) dibatasi Postgres, bukan CPU. |
| Rust | **Tidak dipakai** | Tidak ada komputasi berat di kasir maupun server; JNI menambah 1–3 MB per ABI, crash native, build NDK, dan bahasa keempat. Logika bersama Go/Kotlin dijaga dengan vektor test bersama (`CONVENTIONS.md`). Pertimbangkan ulang hanya bila ada iOS/desktop dan mesin sinkron perlu satu kode (Kotlin Multiplatform juga kandidat), atau profiling membuktikan hotspot. |
| Redis | **Dipakai sejak awal** (diputuskan founder) | Pola sama dengan Tapumi (`GETDEL` kode pairing, rate limit, anti-replay); rate limit tetap benar saat API lebih dari satu instance; siap untuk pub/sub real-time edisi Table. Hanya data yang boleh hilang; Redis mati = fitur terkait gagal tertutup (pairing/rate limit), penjualan di tablet tetap jalan karena offline-first. Instance sendiri, tidak berbagi dengan Tapumi. |
| Web backoffice | **Next.js ekspor statis** | Konsisten dengan Tapumi, tanpa server Node: Caddy menyajikan file statis di `pos.tapumi.app` dan meneruskan `/v1/*` ke API di origin yang sama, jadi cookie sesi owner tetap first-party tanpa CORS (dev: rewrite `next dev` ke API lokal). Konsekuensi: tidak ada route handler, server action, atau middleware Next; penjaga login di klien, otorisasi tetap di API. |

## URL (usulan)

| Komponen | URL |
|---|---|
| API | `api.pos.tapumi.app/v1` |
| Backoffice | `pos.tapumi.app` |
| Admin platform (tim Tapumi) | `admin.pos.tapumi.app` |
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
| `platform` | admin platform: merchant, owner, outlet, kesehatan tablet, audit (`ADMIN.md`) |
| `billing` | langganan (pola Tapumi; keputusan terbuka) |

Aturan modul sama dengan Tapumi: modul lain dipanggil lewat interface `service`, tidak query tabel modul lain; event lintas modul lewat job River; jangan panggil modul lain dari dalam transaksi.

### Data pribadi

Nomor WhatsApp owner disimpan dengan pola yang sama seperti Tapumi (`internal/core/pii`): `owner_phone_enc` = AES-256-GCM (nonce acak di depan ciphertext), `owner_phone_hash` = HMAC-SHA256 dengan pepper untuk membandingkan tanpa mendekripsi. Dekripsi hanya di modul `platform` untuk web admin.

- Kunci `PII_ENC_KEY` dan `PII_PEPPER` (base64, 32 byte, `openssl rand -base64 32`) wajib di staging/production; development memakai kunci tetap yang tidak aman. Nilainya berbeda dari Tapumi.
- **Jangan dirotasi atau hilang** setelah ada data: nomor lama tidak bisa dibaca lagi. Simpan salinannya di password manager.

## Import menu dari foto

Pola sama dengan Tapumi, tanpa object storage: browser mengecilkan foto ke JPEG ≤ 2048 px, API menyimpannya di `menu_import_photos` dan membuat job River `catalog.menu_import` dalam satu transaksi, worker membacanya dengan model AI (OpenAI Responses API, skema JSON ketat, `store: false`), membersihkan hasil, menggabungkannya ke draf menu, lalu menghapus foto. Maksimal 3 percobaan.

- `OPENAI_API_KEY` diisi di **api dan worker**; `MENU_IMPORT_MODEL` opsional (default `gpt-6-luna`). Tanpa kunci: di staging/production tombol import tidak tampil, di development hasilnya menu contoh bernama "Contoh …".
- Token setiap panggilan dicatat di `menu_imports`. Foto dan isi menu tidak masuk log.

## Laporan

Laporan tidak dihitung dari tabel transaksi mentah setiap request. Job River `report.rollup` (idempoten per `outlet_id` + `business_date`) mengisi `daily_sales`, `daily_item_sales`, `daily_payment_totals` setiap push diterima; transaksi offline yang datang terlambat memicu rollup ulang hari itu.

## Infrastruktur

Pola sama dengan Tapumi (VPS + Docker Compose + Caddy + Cloudflare, GHCR, backup harian; `../cafely/docs/DEPLOY.md`), tetapi **sistem terpisah sepenuhnya**: server/VPS, Postgres, Redis, domain, secret, dan backup sendiri (keputusan #13, 2026-12-13). Satu-satunya hubungan dengan Tapumi adalah panggilan API resmi dari modul `tapumi` (P5).
