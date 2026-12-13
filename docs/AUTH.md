# AUTH.md — Tapumi POS

Polanya mengikuti Tapumi (`../cafely/docs/AUTH.md`); bagian yang beda dari Tapumi ditandai **POS**.

## Owner (web backoffice)

- Google (email yang terdaftar) atau passkey; sesi cookie HttpOnly. Tanpa self-signup di MVP (merchant dibuat dari CLI/admin), **keputusan terbuka** apakah POS punya self-signup.
- Akun bersama dengan Tapumi (satu login untuk keduanya): **keputusan terbuka**, lihat `TAPUMI_INTEGRATION.md` → Akun.

## Perangkat kasir: pairing

- Owner: backoffice → Devices → Set up device → nama perangkat → QR + kode 6 karakter, TTL 5 menit, sekali pakai. **POS:** disimpan di tabel Postgres dengan `expires_at` dan dipakai dengan `DELETE … RETURNING` (Tapumi memakai Redis `GETDEL`; POS menunda Redis).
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

Penghitung di memori proses API (satu instance). Bila API lebih dari satu instance, pindah ke Redis.

| Aksi | Batas |
|---|---|
| Mulai pairing | 10 / 10 menit per IP |
| Push/pull | 120 / menit per perangkat |
| Login owner | sama dengan Tapumi |
