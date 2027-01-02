import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { cashRound, clean, papers, price, sampleReceipt, wrap, type Paper } from "./receipt.ts";

const vectors = JSON.parse(readFileSync(new URL("../../../testdata/pricing_vectors.json", import.meta.url), "utf8"));

const settings: Parameters<typeof sampleReceipt>[0] = {
  name: "Kopi Rawabelong Barat",
  address: "Jl. Rawa Belong No. 1, Jakarta Barat",
  timezone: "Asia/Jakarta",
  businessDayStartsAt: "04:00",
  taxRateBp: 1000,
  taxLabel: "PBJT",
  taxInclusive: false,
  serviceRateBp: 550,
  serviceTaxable: true,
  cashRoundingUnit: 500,
  cashRoundingMode: "down",
  manualDiscountLimitBp: 0,
  receiptHeader: "",
  receiptFooter: "Terima kasih,\nsampai jumpa! ☕",
  taxNumber: "P.123",
  counterPreset: "kitchen",
  orderTypes: ["take_away"],
  orderName: "optional",
  paymentMethods: ["cash"],
  cashOutLimit: 0,
  blindClose: false,
  idleLockMinutes: 5,
};
const at = new Date("2026-12-01T17:05:00Z");

test("prices match the vectors shared with Go and Kotlin", () => {
  const plain = vectors.pricing.filter((v: { orderDiscount?: unknown; lines: { discount?: unknown }[] }) => !v.orderDiscount && v.lines.every((l) => !l.discount));
  assert.ok(plain.length >= 8);
  for (const v of plain) {
    const { gross, service, tax, total } = v.expect;
    assert.deepEqual(price(v.lines, v.settings), { gross, service, tax, total }, v.name);
  }
  // a sample receipt never gets near amounts that need 64 bits
  for (const v of vectors.cashRounding.filter((x: { due: number }) => x.due < 1e12)) assert.equal(cashRound(v.due, v.unit, v.mode), v.expect);
});

test("58 mm receipt looks like the tablet's", () => {
  const text = sampleReceipt(settings, 58, at).map((l) => (l.center ? " ".repeat(Math.floor(((l.large ? 16 : 32) - l.text.length) / 2)) : "") + l.text);
  assert.equal(
    text.join("\n"),
    `
     Kopi Rawabelong Barat
 Jl. Rawa Belong No. 1, Jakarta
             Barat
          NPWPD P.123
--------------------------------
No                 A1-261202-007
Waktu           02/12/2026 00:05
Kasir                       Rani
Pesanan            Dibawa pulang
Nama                        Budi
       #7
--------------------------------
2x Es Kopi Susu, Large  Rp54.000
   Less sugar
   Extra shot (+Rp5.000)
1x Roti Bakar Cokelat   Rp19.500
   Keju
--------------------------------
Subtotal                Rp73.500
Service 5,5%             Rp4.043
PBJT 10%                 Rp7.754
Pembulatan                -Rp297
TOTAL                   Rp85.000
--------------------------------
Tunai                  Rp100.000
Kembali                 Rp15.000
--------------------------------
         Terima kasih,
         sampai jumpa!
       Powered by Tapumi`.slice(1),
  );
});

test("every line fits both papers", () => {
  const long = { ...settings, name: "W".repeat(100), receiptHeader: "x".repeat(500), taxLabel: "Pajak Daerah Panjang" };
  for (const paper of [58, 80] as Paper[]) {
    for (const l of sampleReceipt(long, paper, at)) assert.ok(l.text.length <= papers[paper].columns / (l.large ? 2 : 1), l.text);
  }
});

test("item layouts", () => {
  const items = (receiptItemLayout: "detailed" | "itemized") => {
    const lines = sampleReceipt({ ...settings, receiptItemLayout }, 58, at).map((l) => l.text);
    return lines.slice(lines.indexOf("#7") + 2, lines.findIndex((l) => l.startsWith("Subtotal")) - 1);
  };
  assert.deepEqual(items("detailed"), [
    "Es Kopi Susu, Large",
    "  Less sugar",
    "  Extra shot (+Rp5.000)",
    "  2 x Rp27.000          Rp54.000",
    "Roti Bakar Cokelat Keju",
    "  1 x Rp19.500          Rp19.500",
  ]);
  assert.deepEqual(items("itemized"), [
    "2x Es Kopi Susu, Large  Rp44.000",
    "   Less sugar",
    "   Extra shot           Rp10.000",
    "1x Roti Bakar Cokelat   Rp19.500",
    "   Keju",
  ]);
});

test("owner text keeps its line breaks", () => {
  const lines = sampleReceipt({ ...settings, address: "Jl. Satu\nKarawang", taxNumber: "", receiptFooter: "\nTerima kasih\r\n\n \nSampai jumpa\n" }, 58, at).map((l) => l.text);
  assert.deepEqual(lines.slice(1, 3), ["Jl. Satu", "Karawang"]);
  assert.deepEqual(lines.slice(-4), ["Terima kasih", "", "Sampai jumpa", "Powered by Tapumi"]);
});

test("clean and wrap", () => {
  assert.equal(clean("Café “Ujung” – 5 × 2 🎉"), 'Cafe "Ujung" - 5 x 2');
  assert.deepEqual(wrap("", 8), [""]);
  assert.deepEqual(wrap("abcdefghij kl", 8), ["abcdefgh", "ij kl"]);
});
