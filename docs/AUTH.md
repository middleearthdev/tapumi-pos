# AUTH.md — Tapumi POS

Polanya mengikuti Tapumi (`../cafely/docs/AUTH.md`); bagian yang beda dari Tapumi ditandai **POS**.

## Owner (web backoffice)

- Google (email yang terdaftar) atau passkey; sesi cookie HttpOnly. Tanpa self-signup di MVP (merchant dibuat di admin platform, `ADMIN.md`), **keputusan terbuka** apakah POS punya self-signup.
- **Dibangun (P1):** Google OIDC `GET /v1/auth/google/login` → Google → `GET /v1/auth/google/callback` (di luar kontrak OpenAPI karena redirect). State + nonce di Redis (`auth:oidc:{state}`, 10 menit, `GETDEL`) dan cookie `poidc` (anti login-CSRF). Email terverifikasi dicocokkan ke `staff.email` baris **owner** aktif; masuk pertama mengikat `staff.google_sub`, akun Google lain dengan alamat sama ditolak. Gagal → `/login/?error=login_failed|login_expired|sso_unavailable|sso_not_configured` (tidak pernah membedakan email terdaftar atau tidak).
- Sesi `owner_sessions` (hash SHA-256 token, 30 hari, `revoked_at`), token hanya di cookie **`psid`** (`HttpOnly; SameSite=Lax; Secure` di luar development). Backoffice mem-proxy `/v1` di origin yang sama sehingga cookie first-party. Sesi ditolak bila dicabut, kedaluwarsa, owner dinonaktifkan, atau merchant dinonaktifkan admin. `GET /v1/auth/session`, `POST /v1/auth/logout`.
- **CSRF:** setiap request tulis dengan cookie `psid` wajib header `X-Pos-Client: web` (403 `client_header_required`), karena `pos.tapumi.app` satu *site* dengan aplikasi lain di `tapumi.app`.
- Satu email owner di beberapa merchant: sesi dibuka ke merchant pertama; pilih merchant menyusul bila ada kasusnya.
- Lokal: `POST /v1/auth/dev-login {email}` hanya saat `APP_ENV=development`; seed membuat owner dev `owner@rawabelong.test`. Konfigurasi: `BACKOFFICE_URL`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` (redirect `{BACKOFFICE_URL}/v1/auth/google/callback`).
- Akun bersama dengan Tapumi (satu login untuk keduanya): **keputusan terbuka**, lihat `TAPUMI_INTEGRATION.md` → Akun.

## Perangkat kasir: pairing

- Owner: backoffice → Cashiers & Devices → Set up device → nama perangkat → QR + kode 6 karakter, TTL 5 menit, sekali pakai (Redis `GETDEL`), sama dengan Tapumi.
- Tablet: scan QR atau ketik kode → `POST /v1/device/pairing` → `{deviceToken, device, outlet}` sekali. Token dienkripsi AES-GCM dengan kunci **Android Keystore** lalu disimpan di SharedPreferences; aplikasi menolak backup dan transfer perangkat (`allowBackup=false`, `data_extraction_rules`).
- **Dibangun (P1):** `POST /v1/backoffice/outlets/{id}/device-pairings` membuat kode dari alfabet tanpa huruf/angka mirip (`ABCDEFGHJKMNPQRSTUVWXYZ23456789`), payload QR `tapumipos-pair:KODE`. Redis: `device:pairing:code:{KODE}` (SetNX, 5 menit) dan `device:pairing:{id}` (status untuk polling backoffice, 10 menit). Klaim memakai `GETDEL`, jadi kode yang sama tidak bisa dipakai dua kali; backoffice bisa membatalkan. Klaim dibatasi per IP klien (`X-Forwarded-For` hanya dipercaya bila `TRUST_PROXY=true`).
- Tablet memindai QR dengan CameraX + ZXing (tanpa Google Play Services) dan hanya menerima QR berawalan `tapumipos-pair:`; kode juga bisa diketik (huruf kecil, spasi, dan `-` dinormalkan). Setelah pairing tablet langsung menarik master data.
- **POS:** server memberi `deviceCode` 2 karakter unik per outlet untuk nomor struk (`ORDERS.md`): A1…A9, B1…Z9, kode terkecil yang belum pernah dipakai. Kode perangkat yang dicabut **tidak dipakai ulang**, supaya nomor struk lama tidak bentrok.
- Cabut perangkat: `revoked_at`; request perangkat berikutnya ditolak 403 `device_revoked` dan push berikutnya ditolak untuk event setelah waktu itu (`OFFLINE_SYNC.md`). Tablet yang menerima `device_revoked` menampilkan "Device removed" dan bisa dipasang ulang; pasang ulang ditolak selama masih ada transaksi belum terkirim (dibangun P3; push tetap boleh untuk event sebelum `revoked_at`).

## Staf: PIN

- Kasir & manajer: nama + PIN 6 angka (tidak boleh satu angka berulang), aktivasi dengan kode dari backoffice; owner tidak pernah melihat PIN.
- **Dibangun (P1):** backoffice → Team → Create PIN code membuat kode aktivasi 8 angka (disimpan sebagai SHA-256, berlaku 24 jam, ditampilkan sekali). Membuat kode baru menghapus PIN lama. Di tablet (online): pilih nama → kode + PIN baru dua kali (formulir langsung muncul bila staf belum punya PIN; yang PIN-nya baru direset membukanya lewat "Punya kode baru?", tanpa menunggu pull) → `POST /v1/device/staff/{id}/activate` (dibatasi 5 / 10 menit per perangkat) → tablet langsung pull sehingga hash baru ada di perangkat. Staf hanya bisa diaktifkan dari perangkat outlet tempat ia ditugaskan.
- Parameter hash: argon2id `m=65536 KiB, t=3, p=1`, salt 16 byte, hasil 32 byte, format PHC `$argon2id$v=19$m=…,t=…,p=…$salt$hash`. Tablet menolak hash dengan memori < 19 MiB, jadi hash yang diubah menjadi murah tidak diterima. Vektor bersama Go/Kotlin: `testdata/pin_vectors.json`.
- **POS: verifikasi offline.** Hash argon2id PIN staf outlet dikirim ke perangkat lewat pull dan diverifikasi lokal. Konsekuensi yang diterima: reset PIN/nonaktifkan staf baru berlaku setelah perangkat online; hash bisa diekstrak dari perangkat yang di-root, jadi parameter argon2id harus berat (≥ 64 MB, 3 iterasi, diukur di tablet murah ≤ 500 ms) dan PIN tetap hanya berlaku di perangkat outlet itu.
- 5× salah → kunci 15 menit (lokal + dilaporkan). **Dibangun (P1):** kunci lokal per staf per perangkat (tabel Room `pin_lockouts`); setiap kunci dilaporkan lewat outbox (entitas `pin_lockout`, satu transaksi Room dengan penguncinya) dan tampil di backoffice → Team dan Cashiers selama 7 hari (`PinLockoutsTest`).
- Sesi PIN di memori; layar terkunci kembali ke pilih staf setelah idle (default 5 menit, pengaturan outlet) dan setelah setiap transaksi bila opsi "PIN per transaksi" aktif. **Dibangun:** keduanya diatur per outlet di backoffice → Settings. "PIN per transaksi" (`outlets.pin_per_transaction`, default mati) mengunci tablet setelah layar Lunas ditutup, jadi kembalian tetap terbaca; preset Cepat juga menampilkan layar Lunas bila opsi ini aktif. Cetak struk tetap selesai walau layar sudah terkunci.

## Override manajer

- Aksi yang butuh override (`PRODUCT.md`, `PAYMENTS.md`): dialog "Butuh persetujuan manajer" → manajer/owner yang punya PIN di outlet memasukkan PIN → `overrides` dicatat (aksi, penyetuju, peminta, alasan) dan ditautkan ke event.
- Owner bisa punya PIN kasir di outlet? **POS: ya** (beda dengan Tapumi, owner sering ikut jaga kasir di bisnis kecil). **Keputusan terbuka**, default ya.

## Rate limit

Penghitung di Redis (sama dengan Tapumi), berlaku lintas instance API.

| Aksi | Batas |
|---|---|
| Klaim pairing | 10 / 10 menit per IP |
| Aktivasi PIN staf | 5 / 10 menit per perangkat |
| Push/pull | 120 / menit per perangkat, push dan pull dihitung bersama; 429 `rate_limited`. Bila Redis mati, sinkron tetap jalan tanpa batas |
| Login owner | sama dengan Tapumi |
