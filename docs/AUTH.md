# AUTH.md — Tapumi POS

Polanya mengikuti Tapumi (`../cafely/docs/AUTH.md`); bagian yang beda dari Tapumi ditandai **POS**.

## Owner (web backoffice)

- Google (email yang terdaftar) atau passkey; sesi cookie HttpOnly. Tanpa self-signup di MVP (merchant dibuat dari CLI/admin), **keputusan terbuka** apakah POS punya self-signup.
- **Dibangun (P1):** Google OIDC `GET /v1/auth/google/login` → Google → `GET /v1/auth/google/callback` (di luar kontrak OpenAPI karena redirect). State + nonce di Redis (`auth:oidc:{state}`, 10 menit, `GETDEL`) dan cookie `poidc` (anti login-CSRF). Email terverifikasi dicocokkan ke `staff.email` baris **owner** aktif; masuk pertama mengikat `staff.google_sub`, akun Google lain dengan alamat sama ditolak. Gagal → `/login/?error=login_failed|login_expired|sso_unavailable|sso_not_configured` (tidak pernah membedakan email terdaftar atau tidak).
- Sesi `owner_sessions` (hash SHA-256 token, 30 hari, `revoked_at`), token hanya di cookie **`psid`** (`HttpOnly; SameSite=Lax; Secure` di luar development). Backoffice mem-proxy `/v1` di origin yang sama sehingga cookie first-party. Sesi ditolak bila dicabut, kedaluwarsa, atau owner dinonaktifkan. `GET /v1/auth/session`, `POST /v1/auth/logout`.
- **CSRF:** setiap request tulis dengan cookie `psid` wajib header `X-Pos-Client: web` (403 `client_header_required`), karena `pos.tapumi.app` satu *site* dengan aplikasi lain di `tapumi.app`.
- Satu email owner di beberapa merchant: sesi dibuka ke merchant pertama; pilih merchant menyusul bila ada kasusnya.
- Lokal: `POST /v1/auth/dev-login {email}` hanya saat `APP_ENV=development`; seed membuat owner dev `owner@kopisenja.test`. Konfigurasi: `BACKOFFICE_URL`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` (redirect `{BACKOFFICE_URL}/v1/auth/google/callback`).
- Akun bersama dengan Tapumi (satu login untuk keduanya): **keputusan terbuka**, lihat `TAPUMI_INTEGRATION.md` → Akun.

## Perangkat kasir: pairing

- Owner: backoffice → Devices → Set up device → nama perangkat → QR + kode 6 karakter, TTL 5 menit, sekali pakai (Redis `GETDEL`), sama dengan Tapumi.
- Tablet: scan QR atau ketik kode → `POST /v1/device/pairing` → `{deviceToken, device{deviceCode, outlet}}` sekali. Token di **Android Keystore** (EncryptedSharedPreferences/DataStore terenkripsi), dikecualikan dari backup.
- **POS:** server memberi `deviceCode` 2 karakter unik per outlet untuk nomor struk (`ORDERS.md`).
- Cabut perangkat: `revoked_at`; push berikutnya ditolak untuk event setelah waktu itu (`OFFLINE_SYNC.md`).

## Staf: PIN

- Kasir & manajer: nama + PIN 6 angka (tidak boleh satu angka berulang), aktivasi dengan kode dari backoffice; owner tidak pernah melihat PIN.
- **POS: verifikasi offline.** Hash argon2id PIN staf outlet dikirim ke perangkat lewat pull dan diverifikasi lokal. Konsekuensi yang diterima: reset PIN/nonaktifkan staf baru berlaku setelah perangkat online; hash bisa diekstrak dari perangkat yang di-root, jadi parameter argon2id harus berat (≥ 64 MB, 3 iterasi, diukur di tablet murah ≤ 500 ms) dan PIN tetap hanya berlaku di perangkat outlet itu.
- 5× salah → kunci 15 menit (lokal + dilaporkan).
- Sesi PIN di memori; layar terkunci kembali ke pilih staf setelah idle (default 5 menit, pengaturan outlet) dan setelah setiap transaksi bila opsi "PIN per transaksi" aktif.

## Override manajer

- Aksi yang butuh override (`PRODUCT.md`, `PAYMENTS.md`): dialog "Butuh persetujuan manajer" → manajer/owner yang punya PIN di outlet memasukkan PIN → `overrides` dicatat (aksi, penyetuju, peminta, alasan) dan ditautkan ke event.
- Owner bisa punya PIN kasir di outlet? **POS: ya** (beda dengan Tapumi, owner sering ikut jaga kasir di bisnis kecil). **Keputusan terbuka**, default ya.

## Rate limit

Penghitung di Redis (sama dengan Tapumi), berlaku lintas instance API.

| Aksi | Batas |
|---|---|
| Mulai pairing | 10 / 10 menit per IP |
| Push/pull | 120 / menit per perangkat |
| Login owner | sama dengan Tapumi |
