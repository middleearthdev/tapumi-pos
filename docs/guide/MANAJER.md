# Panduan manajer

Manajer memakai tablet yang sama dengan kasir dan bisa melakukan semua yang ada di [Panduan kasir](KASIR.md). Bedanya, PIN manajer bisa menyetujui tindakan yang tidak boleh dilakukan kasir sendirian. Owner yang punya PIN juga bisa.

## Yang butuh persetujuan

| Tindakan | Kapan |
|---|---|
| Refund | Selalu |
| Void item atau pesanan | Bila sudah dicetak ke dapur |
| Diskon manual | Bila di atas batas outlet |
| Cash out | Bila di atas batas outlet |
| Open drawer | Selalu |
| Koreksi shift | Selalu |

Pilih namamu, lalu masukkan PIN sendiri di tablet. **Jangan berikan PIN ke kasir:** setiap persetujuan tercatat atas namamu dan terlihat owner. Persetujuan juga jalan saat offline.

![Persetujuan manajer](images/approval.webp)

## Void item yang sudah ke dapur

1. Buka bill, lalu kurangi jumlah item dengan tombol −.
2. Tentukan jumlah yang dibatalkan dan pilih alasannya.
3. Pilih namamu, masukkan PIN, lalu ketuk **Void**.

Dapur menerima tiket BATAL.

![Void item](images/void-item.webp)

## Refund

1. Buka tab **Receipts** dan cari nomor struk atau nama. Struk dari shift lama ada di **All shifts**.
2. Ketuk **Refund**.
3. Pilih **Per item** untuk mengembalikan item tertentu, atau **Nominal** untuk jumlah bebas. Pajak dan service ikut dihitung.
4. Pilih cara pengembalian dan alasan, ketuk **Refund**, lalu masukkan PIN.

![Refund](images/refund.webp)

- **Tunai:** uangnya diambil dari laci shift yang sedang berjalan.
- **Non-tunai:** kembalikan dulu lewat EDC atau transfer, baru catat. Aplikasi tidak memindahkan uang.
- **Dibeli di tablet lain:** ketik nomor struk lengkap, lalu ketuk **Search other tablets**. Butuh internet.
- Refund bisa bertahap, tetapi totalnya tidak bisa melebihi yang dibayar.

## Buka laci tanpa transaksi

Tab **Shift** → **Open drawer**, isi alasan, lalu masukkan PIN. Jumlah kas tidak berubah, tetapi kejadiannya tercatat.

## Koreksi shift yang sudah ditutup

Dipakai bila hitungan kas ternyata salah, misalnya ada uang yang terselip.

1. Tab **Shift** → **Past shifts**. Bila shift belum dibuka, tombolnya ada di layar Open Shift.
2. Ketuk **Correct** pada shift itu.
3. Isi **Uang tunai yang benar** dan alasannya, ketuk **Save correction**, lalu masukkan PIN.

![Koreksi shift](images/correct-shift.webp)

Angka saat shift ditutup tetap tersimpan. Laporan owner menampilkan selisih awal, koreksi, dan selisih akhir. Koreksi hanya bisa dilakukan di tablet tempat shift itu ditutup.

## Cek sinkron

Ikon gerigi → **Sync**.

![Sinkron](images/sync.webp)

- **Belum terkirim** harus kembali ke 0 setelah online. Bila tidak, ketuk **Sync now**.
- **Ditolak server** lebih dari 0: ketuk **Send again**. Bila tetap ditolak, hubungi owner.
- **Export data** dipakai hanya bila diminta tim Tapumi. Filenya terenkripsi dan data di tablet tidak berubah.
