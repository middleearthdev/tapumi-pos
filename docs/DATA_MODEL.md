# DATA_MODEL.md — Tapumi POS

Draf skema awal. Semua tabel bisnis: `id uuid` (UUIDv7, dibuat klien untuk transaksi), `merchant_id`, RLS `merchant_id = current_setting('app.merchant_id')`. Uang `bigint` rupiah. Tarif `int` basis poin.

## Tenant & perangkat

- `merchants(id, name, tapumi_merchant_id null, created_at)`
- `outlets(id, merchant_id, name, address, edition ('counter','table','bakery'), timezone, business_day_starts_at time default '04:00', tax_rate_bp, tax_label, tax_inclusive bool, service_rate_bp, service_taxable bool, cash_rounding_unit int, cash_rounding_mode, manual_discount_limit, receipt_header, receipt_footer, tax_number, counter_preset ('quick','kitchen') default 'kitchen', order_types text[] default {dine_in,take_away}, order_name ('off','optional','required'), payment_methods text[], cash_out_limit bigint default 100000, blind_close bool default true, idle_lock_minutes int 1–60 default 5, tapumi_outlet_id null)`. Kolom jualan ditambah migrasi `00006_outlet_selling` (P2).
- `devices(id, merchant_id, outlet_id, name, device_code char(2), token_hash, last_seen_at, last_sync_at, app_version, revoked_at)` — unique `(outlet_id, device_code)`
- `staff(id, merchant_id, name, role ('owner','manager','cashier'), email null, google_sub null, pin_hash null, activation_code_hash null, activation_expires_at null, active, change_seq)`; `staff_outlets(staff_id, outlet_id)`. Owner wajib `email` (huruf kecil, unik per merchant). Kunci PIN salah disimpan di perangkat (`AUTH.md`), bukan di server.
- `owner_sessions(id, token_hash unique, staff_id, merchant_id, auth_method ('google','dev'), expires_at, revoked_at, last_seen_at)`: dicari dari token sebelum tenant diketahui, jadi tanpa RLS dan tanpa grant ke role merchant.
- Outlet: `timezone` hanya `Asia/Jakarta|Asia/Makassar|Asia/Jayapura`; pembulatan tunai `none` + unit 0, atau `down|nearest` + unit 100/500/1000.

## Admin platform

`merchants.disabled_at` (nonaktif), `merchants.owner_phone_enc` (kontak, E.164, AES-256-GCM di aplikasi) + `owner_phone_hash` (HMAC-SHA256 + pepper; keduanya null bila kosong), `platform_admins`, `admin_sessions`, `admin_audit_log` (append-only). Tanpa `merchant_id` scope dan tanpa grant ke `tapumipos_merchant`; lihat `ADMIN.md`.

## Katalog (master, server → perangkat)

- `categories(id, merchant_id, outlet_id, name, position, change_seq, deleted_at)`
- `items(id, merchant_id, outlet_id, category_id null, name, description, sku, barcode, taxable, service_applies, position, available, change_seq, deleted_at)`; `available=false` = **Tidak tersedia**. Batas waktu otomatis ("sampai besok") belum dibangun.
- `variants(id, merchant_id, item_id, name, price bigint ≥ 0, position)`; setiap item minimal satu Varian. ID Varian dipertahankan saat item disimpan ulang bila memang milik item itu.
- `modifier_groups(id, merchant_id, outlet_id, name, min_select, max_select, position, change_seq, deleted_at)`, `modifiers(id, merchant_id, group_id, name, price, available, position)`, `item_modifier_groups(merchant_id, item_id, group_id, position)`
- `discount_presets(id, merchant_id, outlet_id, name, kind ('percent','amount'), value, scope ('line','order'), position, change_seq, deleted_at)`; `value` dalam basis poin untuk persen
- `outlet_menus(outlet_id, merchant_id, draft jsonb null, published_at, updated_at)`: draf menu (kategori, item + Varian, grup Tambahan) yang belum di-publish; `null` = sama dengan menu terbit. Tabel `categories`, `items`, `variants`, dan `modifier_*` selalu berisi **menu terbit**, yang ditarik perangkat. Publish menulis hanya baris yang berubah dengan ID yang sama, jadi `change_seq` naik seperlunya dan hapus tetap menjadi tombstone. Penyimpanan draf berurutan per outlet lewat advisory lock.
- `menu_imports(id, merchant_id, outlet_id, status, error, item_count, dropped_count, skipped_count, model, input_tokens, output_tokens)` dan `menu_import_photos(import_id, position, merchant_id, data bytea ≤ 2 MB)`: foto dihapus begitu selesai dibaca atau gagal; token dicatat untuk setiap panggilan, termasuk yang gagal.
- `payment_methods(id, merchant_id, outlet_id, code, label, enabled, position)`
- Satu katalog per outlet (sama dengan "satu menu per outlet" Tapumi); salin antar outlet = salinan independen.
- `change_seq bigint` dari satu sequence `change_seq`, diisi trigger `bump_change_seq` pada setiap insert/update (hapus = soft delete `deleted_at`) di `outlets`, `categories`, `items`, `modifier_groups`, `staff`, dengan advisory lock per merchant supaya urutan nomor = urutan commit. Varian, pilihan Tambahan, dan tautan item–grup ditulis ulang bersama induknya. Detail pull: `OFFLINE_SYNC.md` → Pull.
- (Di draf, berlaku saat Publish.) Menghapus kategori membuat itemnya tanpa kategori; menghapus grup Tambahan melepasnya dari semua item (item ikut naik `change_seq`).

## Transaksi (perangkat → server, immutable setelah ditutup)

- `shifts(id, merchant_id, outlet_id, device_id, opened_by, opened_at, opening_cash, closed_by, closed_at, counted_cash, expected_cash, difference, note, business_date_open)`
- `cash_movements(id, shift_id, kind ('in','out','no_sale'), amount, reason, staff_id, override_id, occurred_at)`
- `orders(id, merchant_id, outlet_id, device_id, shift_id, receipt_no, queue_no, order_type, label, status ('open','paid','voided'), gross, discount_total, subtotal, service, tax, total, rounding_amount, tax_rate_bp, service_rate_bp, tax_inclusive, opened_by, closed_by, opened_at, closed_at, business_date, void_reason, flags text[], received_at)` — unique `(outlet_id, receipt_no)`
- `order_lines(id, order_id, item_id, variant_id, item_name, variant_name, category_name, unit_price, quantity, modifiers jsonb, line_discount, line_net, taxable, service_applies, note, sent_to_kitchen_at, voided_at, void_reason, void_override_id)`
- `payments(id, order_id, method_code, method_label, amount, tendered, change, reference, occurred_at)`
- `refunds(id, order_id, shift_id, device_id, amount, method_code, reason, staff_id, override_id, occurred_at, business_date)`, `refund_lines(refund_id, order_line_id, quantity, amount)`
- `overrides(id, merchant_id, device_id, action, approver_staff_id, requested_by, reason, occurred_at)`
- Trigger/constraint: `orders` dengan `status in ('paid','voided')` tidak bisa di-UPDATE; `order_lines`, `payments`, `refunds` append-only.
- **Dibangun (P3), migrasi `00007_sales`:** `shifts`, `orders`, `order_lines`, `payments`, `cash_movements`, `overrides` dengan nama kolom di atas kecuali: `shifts.opened_by`/`closed_by`/`close_note`/`business_date`, `orders.opened_at` (= `createdAtMillis` perangkat), `orders.staff_id`, `voided_by`, `void_approved_by`, `order_discount_*`, `tax_label`, `queue_no`, `customer_name` (bukan `label`), `order_lines.quantity`, `line_net`, `discount_*`. ID staf dan shift disimpan tanpa foreign key supaya penjualan tidak pernah ditolak karena referensi hilang; `merchant_id` + RLS di semua tabel. Trigger: `orders_final` (hanya order `open` bisa diubah), `order_lines_final` dan `payments_final` (baris/pembayaran hanya ditulis selama order `open`), `shifts_closed`. Role merchant tidak punya DELETE kecuali `order_lines` (snapshot open bill diganti utuh) dan tidak punya UPDATE di `payments`, `cash_movements`, `overrides`.

## Laporan (diisi job)

- `daily_sales(outlet_id, business_date, orders, gross, discounts, service, tax, net, refunds, voids)`
- `daily_item_sales(outlet_id, business_date, item_id, variant_id, name, qty, net)`
- `daily_payment_totals(outlet_id, business_date, method_code, amount)`
- **Dibangun (P3):** ketiganya plus `merchant_id`; `daily_sales` berisi `orders`, `voids`, `gross`, `discounts`, `subtotal`, `service`, `tax`, `total`, `rounding` (hanya order `paid`, void dihitung jumlahnya); `daily_item_sales` per `(item_id, variant_id)` dengan `quantity`, `gross`, `net`; `daily_payment_totals` dengan `payments` (jumlah). Dibangun ulang utuh per outlet dan hari bisnis oleh job `report.rollup_day` (`internal/report`), aman diulang. Kolom refund ditambah di P4.
- **Dibangun (P4), migrasi `00008_refunds_reports`:** `refunds` (`approved_by`, `reference`, `flags`, tanpa `override_id`), `refund_lines`, keduanya append-only; `push_rejections` (baris push yang ditolak per perangkat); `daily_sales.tax_base`/`refunds`/`refund_amount`, `daily_item_sales.category_name`, `daily_payment_totals.refunds`/`refund_amount`.
- **Migrasi `00009_register_advanced`:** `discount_presets`, `shift_adjustments(id, merchant_id, outlet_id, device_id, shift_id, amount, reason, staff_id, approved_by, occurred_at, received_at)` (append-only, `amount` bertanda dan tidak pernah 0), `orders.order_discount_name`, `order_lines.discount_name`.
- **Migrasi `00012_register_gaps`:** `outlets.pin_per_transaction`/`qris_image_hash`/`logo_image_hash`, `outlet_images` (QRIS statis dan logo struk, satu per jenis per outlet), `pin_lockouts` (laporan kunci PIN dari perangkat). Room skema **v7** (`MIGRATION_6_7`): `outlet_settings.pinPerTransaction`/`qrisImageHash`/`logoImageHash`, cursor pull diulang; gambarnya berupa file di `files/outlet-images`, bukan di Room.
- **Migrasi `00015_receipt_item_layout`:** `outlets.receipt_item_layout` ('compact' default, 'detailed', 'itemized'). Room v8 menambah kolom yang sama dan menarik ulang master data sekali.

## Room (perangkat)

Tabel transaksi dengan kolom yang sama (+ `sync_state`, `synced_at`), tabel master data hasil pull, `sync_outbox`, `sync_cursor`, `device_identity` (token di Keystore, bukan Room).

**Dibangun (P1), skema v2** (`android/core/db/schemas`, migrasi `MIGRATION_1_2`): `outlet_settings` (semua pengaturan outlet), `categories`, `items`, `variants` (`price` Long rupiah), `modifier_groups`, `modifiers`, `item_modifier_groups`, `staff` (`pinHash`, `activationPending`), `pin_lockouts(staffId, failures, lockedUntilMillis)`, `device_identity(deviceId, name, deviceCode, outletId, pairedAtMillis, revoked)`, `sync_state(key, value)` untuk cursor pull dan waktu pull terakhir. Tabel transaksi dan outbox menyusul di P2 sebagai v3.

**Dibangun (P2), skema v3** (`MIGRATION_2_3`): `outlet_settings` mendapat kolom jualan di atas (daftar disimpan sebagai teks dipisah koma); `shifts`, `orders` (status `draft|open|paid|voided`, snapshot pajak/service, total, `roundingAmount`, data void, `prepStatus`), `order_lines` (snapshot nama, Varian, harga), `order_line_modifiers`, `payments` (`tendered`, `changeAmount`, referensi), `cash_movements`, `overrides`, `receipt_counters(businessDate, lastSeq)`, `sync_outbox`. Semua uang `Long` rupiah. Trigger SQLite `SalesGuards` dipasang di migrasi dan saat database dibuat (`OFFLINE_SYNC.md` → Database lokal).
