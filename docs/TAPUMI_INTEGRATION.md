# TAPUMI_INTEGRATION.md — Integrasi dengan Tapumi

Target fase **P5**, dikerjakan **setelah pilot dan rilis** (`ROADMAP.md` → Urutan berikutnya). Pembagian kepemilikan fitur: `PRODUCT.md` → Batas dengan Tapumi. Fokus sekarang membangun POS; dokumen ini hanya mencatat arah dan batasan agar keputusan di P0–P4 tidak menutup jalan integrasi.

Tapumi POS dan Tapumi adalah **sistem terpisah** di server berbeda (database, Redis, deploy sendiri). Integrasi menu dan loyalti (stempel, voucher) **hanya lewat API resmi Tapumi**, tidak pernah lewat database atau jaringan internal bersama.

## Batasan dari Tapumi (wajib dihormati)

Dari `../cafely/CLAUDE.md`:
- Tapumi sendiri **tidak** punya transaksi, keranjang, atau integrasi kasir (aturan 1), dan copy Tapumi tidak menyebut "POS". Integrasi dengan Tapumi POS berarti **founder membuka ulang aturan 1** untuk sisi Tapumi (mis. "Tapumi boleh menerima event dari Tapumi POS milik merchant yang sama"). Sampai itu diputuskan dan dicatat di `../cafely/docs/PRODUCT.md`, jangan mengubah repo Tapumi.
- Identitas pelanggan Tapumi = nomor WhatsApp, data member **terpisah per outlet**, admin/pihak luar tidak melihat nomor pelanggan. POS **tidak pernah** menerima nomor WhatsApp atau daftar member.
- Kotak saran anonim: POS tidak boleh mengaitkan feedback dengan transaksi.
- Review Google tidak pernah dikaitkan dengan stempel/hadiah.

## Akun & tenant

- Merchant POS menyimpan `tapumi_merchant_id`, outlet POS menyimpan `tapumi_outlet_id` (pemetaan 1:1, diatur owner).
- **Connect Tapumi:** owner di backoffice POS → Integrations → Connect Tapumi → login owner Tapumi (Google/passkey) → persetujuan → Tapumi menerbitkan **token integrasi per merchant** dengan scope terbatas (`loyalty:stamp`, `loyalty:redeem`, `menu:write_draft`, `availability:write`). Bisa dicabut dari web Tapumi Bisnis. Token disimpan terenkripsi di server POS, tidak pernah di tablet.
- Satu akun owner untuk kedua produk (SSO): **keputusan terbuka**; Connect Tapumi tidak bergantung padanya.

## 1. Stempel dari transaksi (prioritas pertama)

Alur:
1. Saat bayar (atau setelah `paid`), kasir ketuk **Scan member** → kamera tablet memindai **QR member dinamis** Tapumi dari HP pelanggan.
2. Tablet mengirim `{qrPayload, orderId, outletId, total}` ke API POS → modul `tapumi` memanggil API stempel Tapumi dengan `Idempotency-Key = orderId`.
3. Tapumi menerapkan aturannya sendiri (batas harian, `per_visit` / minimal belanja, program berakhir) dan membalas saldo; POS menampilkan hasil dengan copy Tapumi ("Stempel masuk! 8 dari 10 stempel.").

Aturan:
- **Online-only.** QR member dinamis berlaku ±90 detik dan dicek anti-replay, jadi tidak bisa diantrekan offline. Saat offline tombol Scan member menjelaskan: "Stempel butuh internet. Minta pelanggan menunjukkan QR ke kasir lagi setelah online." Penjualan tetap berjalan.
- Stempel tidak pernah otomatis tanpa scan (sama dengan Tapumi: tap/QR hanya membuka, kasir yang memberi stempel).
- POS mengirim `total` agar aturan "minimal belanja" Tapumi bisa diverifikasi dari transaksi nyata; itu satu-satunya data transaksi yang dikirim. Daftar item tidak dikirim.
- Refund penuh tidak otomatis mencabut stempel di MVP integrasi (koreksi manual oleh manajer di Tapumi).
- Tukar voucher Tapumi di POS (diskon/item gratis otomatis di order): fase setelah stempel.

## 2. Menu Tapumi dari katalog POS

- Arah satu: **POS → draf menu Tapumi**. Owner menekan "Send to Tapumi menu" di backoffice POS; Tapumi menerima ke **draf** (tidak langsung terbit), owner tetap menerbitkan di Tapumi.
- Pemetaan: kategori → kategori, item → item, Varian → Varian (istilah sama), harga Varian → harga. Tambahan POS **tidak** dikirim (Tapumi tidak punya Tambahan). Foto, deskripsi, label, alergen tetap diatur di Tapumi.
- Id stabil: POS menyimpan pemetaan `item_id ↔ tapumi_item_id` agar kirim ulang memperbarui, bukan menggandakan.

## 3. "Tidak tersedia"

- Saat kasir/manajer menandai item Tidak tersedia di POS, modul `tapumi` mengirim status ke outlet Tapumi yang terhubung (job River, idempoten). Reset harian tetap mengikuti hari bisnis Tapumi.
- Arah sebaliknya (Tapumi → POS): tidak di MVP integrasi.

## Yang tidak dilakukan

- Tidak menyalin data member, nomor WhatsApp, atau feedback ke POS.
- Tidak mengirim struk lewat nomor WhatsApp Tapumi (aturan Tapumi: nomor platform tidak membalas/mengirim selain tagihan owner).
- Tidak query database Tapumi langsung.

## Pekerjaan di repo Tapumi (untuk dicatat saat P5 dimulai)

Endpoint integrasi (`/v1/integrations/*`) dengan scope token, halaman Connected apps di web Tapumi Bisnis, keputusan produk tertulis yang membuka aturan 1. Dikerjakan di `../cafely` dengan agen dan skill repo itu.
