"use client";

import { useCallback, useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Icon } from "@tapumi-pos/ui/Icon";
import { ConfirmButton, Dialog, Empty, Loading, PageHeader, Tabs } from "@tapumi-pos/ui";
import { showSuccess } from "@tapumi-pos/ui/success";
import { api } from "@/lib/api";
import { formatRupiah, parseFieldErrors, parseRupiah } from "@tapumi-pos/ui/format";
import { useOutletSelection } from "@/lib/outlets";
import { webClient } from "@/lib/session";
import { DraftBar } from "./DraftBar";
import { ItemsView, itemInput } from "./ItemsView";
import { PhotoImportDialog } from "./PhotoImportDialog";
import { usePhotoImport } from "./usePhotoImport";

type Catalog = components["schemas"]["Catalog"];
type Item = components["schemas"]["Item"];
type ItemInput = components["schemas"]["ItemInput"];
type Group = components["schemas"]["ModifierGroup"];
type GroupInput = components["schemas"]["ModifierGroupInput"];
type Preset = components["schemas"]["DiscountPreset"];
type PresetInput = components["schemas"]["DiscountPresetInput"];

const header = { header: webClient };

function MoneyInput({ value, onChange, label }: { value: number; onChange: (v: number) => void; label: string }) {
  return (
    <input
      aria-label={label}
      inputMode="numeric"
      value={value === 0 ? "" : value.toLocaleString("id-ID")}
      placeholder="0"
      onChange={(e) => onChange(parseRupiah(e.target.value))}
    />
  );
}

function Err({ text }: { text?: string }) {
  return text ? <small className="error">{text}</small> : null;
}

function emptyItem(categoryId: string | undefined, position: number): ItemInput {
  return {
    categoryId,
    name: "",
    description: "",
    sku: "",
    barcode: "",
    taxable: true,
    serviceApplies: true,
    position,
    variants: [{ name: "", price: 0 }],
    modifierGroupIds: [],
  };
}

function ItemEditor({
  outletId,
  item,
  newIn,
  catalog,
  onDone,
}: {
  outletId: string;
  item: Item | null;
  newIn?: string;
  catalog: Catalog;
  onDone: (saved?: Item) => void;
}) {
  const [form, setForm] = useState<ItemInput>(() =>
    item
      ? itemInput(item)
      : emptyItem(newIn, catalog.items.length),
  );
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);
  const set = <K extends keyof ItemInput>(k: K, v: ItemInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const setVariant = (i: number, v: Partial<ItemInput["variants"][number]>) =>
    set("variants", form.variants.map((x, j) => (i === j ? { ...x, ...v } : x)));

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setSaving(true);
    const body = { ...form, categoryId: form.categoryId || undefined };
    const { data, error } = item
      ? await api.PUT("/v1/backoffice/outlets/{outletId}/items/{itemId}", {
        params: { path: { outletId, itemId: item.id }, ...header },
        body,
      })
      : await api.POST("/v1/backoffice/outlets/{outletId}/items", { params: { path: { outletId }, ...header }, body });
    setSaving(false);
    if (data) onDone(data);
    else setErrors(error?.code === "validation_failed" ? parseFieldErrors(error.detail) : { name: "Belum tersimpan. Coba lagi." });
  }

  return (
    <Dialog title={item ? "Edit item" : "New item"} onClose={() => onDone()} drawer>
      <form className="form" onSubmit={save}>
        <div className="form-row">
          <label className="field">
            <span>Name</span>
            <input value={form.name} maxLength={80} onChange={(e) => set("name", e.target.value)} required autoFocus />
            <Err text={errors.name} />
          </label>
          <label className="field">
            <span>Category</span>
            <select value={form.categoryId ?? ""} onChange={(e) => set("categoryId", e.target.value || undefined)}>
              <option value="">Tanpa kategori</option>
              {catalog.categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
            <Err text={errors.categoryId} />
          </label>
        </div>

        <div>
          <h2>Varian & harga</h2>
          <p className="muted small">
            Satu harga saja? Biarkan nama Varian kosong. Lebih dari satu Varian (mis. Regular, Large) wajib diberi nama.
          </p>
          {form.variants.map((v, i) => (
            <div key={v.id ?? `new-${i}`} className="inline-row">
              <div>
                <input
                  aria-label="Varian name"
                  placeholder={form.variants.length > 1 ? "Nama Varian" : "Nama Varian (opsional)"}
                  value={v.name}
                  maxLength={40}
                  onChange={(e) => setVariant(i, { name: e.target.value })}
                />
                <Err text={errors[`variants[${i}].name`]} />
              </div>
              <div>
                <MoneyInput label="Price" value={v.price} onChange={(price) => setVariant(i, { price })} />
                <Err text={errors[`variants[${i}].price`]} />
              </div>
              <button
                type="button"
                className="btn btn-sm"
                disabled={form.variants.length === 1}
                onClick={() => set("variants", form.variants.filter((_, j) => j !== i))}
              >
                Remove
              </button>
            </div>
          ))}
          <Err text={errors.variants} />
          {form.variants.length < 20 && (
            <button type="button" className="btn btn-sm" style={{ marginTop: 8 }} onClick={() => set("variants", [...form.variants, { name: "", price: 0 }])}>
              <Icon name="plus" size={16} /> Add Varian
            </button>
          )}
        </div>

        <div>
          <h2 style={{ marginBottom: 8 }}>Tambahan</h2>
          {catalog.modifierGroups.length === 0 ? (
            <p className="muted small">Belum ada grup Tambahan. Buat di tab Tambahan.</p>
          ) : (
            <div className="checks">
              {catalog.modifierGroups.map((g) => (
                <label key={g.id} className="check">
                  <input
                    type="checkbox"
                    checked={form.modifierGroupIds.includes(g.id)}
                    onChange={(e) =>
                      set(
                        "modifierGroupIds",
                        e.target.checked ? [...form.modifierGroupIds, g.id] : form.modifierGroupIds.filter((x) => x !== g.id),
                      )
                    }
                  />
                  {g.name}
                </label>
              ))}
            </div>
          )}
          <Err text={errors.modifierGroupIds} />
        </div>

        <div className="checks">
          <label className="check">
            <input type="checkbox" checked={form.taxable} onChange={(e) => set("taxable", e.target.checked)} />
            Kena pajak
          </label>
          <label className="check">
            <input type="checkbox" checked={form.serviceApplies} onChange={(e) => set("serviceApplies", e.target.checked)} />
            Kena service charge
          </label>
        </div>
        <div className="form-row">
          <label className="field">
            <span>SKU</span>
            <input value={form.sku} maxLength={40} onChange={(e) => set("sku", e.target.value)} />
            <Err text={errors.sku} />
          </label>
          <label className="field">
            <span>Barcode</span>
            <input value={form.barcode} maxLength={40} onChange={(e) => set("barcode", e.target.value)} />
            <Err text={errors.barcode} />
          </label>
        </div>
        <label className="field">
          <span>Description</span>
          <textarea rows={2} value={form.description} maxLength={300} onChange={(e) => set("description", e.target.value)} />
        </label>
        <div className="actions form-foot">
          <button type="submit" className="btn btn-primary" disabled={saving}>
            {saving ? "Saving…" : "Save item"}
          </button>
          <button type="button" className="btn" onClick={() => onDone()}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}

function GroupEditor({ outletId, group, onDone }: { outletId: string; group: Group | null; onDone: (saved?: Group) => void }) {
  const [form, setForm] = useState<GroupInput>(() =>
    group
      ? { name: group.name, minSelect: group.minSelect, maxSelect: group.maxSelect, position: group.position, modifiers: group.modifiers }
      : { name: "", minSelect: 0, maxSelect: 1, position: 0, modifiers: [{ name: "", price: 0, available: true }] },
  );
  const [errors, setErrors] = useState<Record<string, string>>({});
  const set = <K extends keyof GroupInput>(k: K, v: GroupInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const setMod = (i: number, v: Partial<GroupInput["modifiers"][number]>) =>
    set("modifiers", form.modifiers.map((x, j) => (i === j ? { ...x, ...v } : x)));

  async function save(e: React.FormEvent) {
    e.preventDefault();
    const { data, error } = group
      ? await api.PUT("/v1/backoffice/outlets/{outletId}/modifier-groups/{groupId}", {
        params: { path: { outletId, groupId: group.id }, ...header },
        body: form,
      })
      : await api.POST("/v1/backoffice/outlets/{outletId}/modifier-groups", { params: { path: { outletId }, ...header }, body: form });
    if (data) onDone(data);
    else setErrors(error?.code === "validation_failed" ? parseFieldErrors(error.detail) : { name: "Belum tersimpan. Coba lagi." });
  }

  return (
    <Dialog title={group ? "Edit Tambahan group" : "New Tambahan group"} onClose={() => onDone()} drawer>
      <form className="form" onSubmit={save}>
        <label className="field">
          <span>Name</span>
          <input value={form.name} maxLength={50} placeholder="Mis. Level gula, Topping" onChange={(e) => set("name", e.target.value)} required autoFocus />
          <Err text={errors.name} />
        </label>
        <div className="form-row">
          <label className="field">
            <span>Minimum choices</span>
            <input type="number" min={0} max={20} value={form.minSelect} onChange={(e) => set("minSelect", Number(e.target.value))} />
            <small className="muted">0 = boleh tidak dipilih. 1 = wajib pilih.</small>
            <Err text={errors.minSelect} />
          </label>
          <label className="field">
            <span>Maximum choices</span>
            <input type="number" min={1} max={20} value={form.maxSelect} onChange={(e) => set("maxSelect", Number(e.target.value))} />
            <Err text={errors.maxSelect} />
          </label>
        </div>
        <div>
          <h2>Pilihan</h2>
          {form.modifiers.map((m, i) => (
            <div key={m.id ?? `new-${i}`} className="inline-row three">
              <div>
                <input aria-label="Option name" placeholder="Nama pilihan" value={m.name} maxLength={50} onChange={(e) => setMod(i, { name: e.target.value })} />
                <Err text={errors[`modifiers[${i}].name`]} />
              </div>
              <div>
                <MoneyInput label="Option price" value={m.price} onChange={(price) => setMod(i, { price })} />
                <Err text={errors[`modifiers[${i}].price`]} />
              </div>
              <label className="check">
                <input type="checkbox" checked={m.available} onChange={(e) => setMod(i, { available: e.target.checked })} />
                Tersedia
              </label>
              <button
                type="button"
                className="btn btn-sm"
                disabled={form.modifiers.length === 1}
                onClick={() => set("modifiers", form.modifiers.filter((_, j) => j !== i))}
              >
                Remove
              </button>
            </div>
          ))}
          <Err text={errors.modifiers} />
          {form.modifiers.length < 30 && (
            <button type="button" className="btn btn-sm" style={{ marginTop: 8 }} onClick={() => set("modifiers", [...form.modifiers, { name: "", price: 0, available: true }])}>
              <Icon name="plus" size={16} /> Add option
            </button>
          )}
        </div>
        <div className="actions form-foot">
          <button type="submit" className="btn btn-primary">Save group</button>
          <button type="button" className="btn" onClick={() => onDone()}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}

// percent is stored in basis points: 12,5% is 1250
const percentText = (bp: number) => (bp / 100).toLocaleString("id-ID", { maximumFractionDigits: 2 });

function presetValue(p: Preset): string {
  return p.kind === "percent" ? `${percentText(p.value)}%` : formatRupiah(p.value);
}

function parsePercent(text: string): number {
  const n = Number(text.replace(",", "."));
  return Number.isFinite(n) ? Math.round(n * 100) : 0;
}

function PresetEditor({ outletId, preset, position, onDone }: { outletId: string; preset: Preset | null; position: number; onDone: (saved?: Preset) => void }) {
  const [form, setForm] = useState<PresetInput>(() =>
    preset
      ? { name: preset.name, kind: preset.kind, value: preset.value, scope: preset.scope, position: preset.position }
      : { name: "", kind: "percent", value: 0, scope: "order", position },
  );
  const [percent, setPercent] = useState(preset?.kind === "percent" ? percentText(preset.value) : "");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const set = <K extends keyof PresetInput>(k: K, v: PresetInput[K]) => setForm((f) => ({ ...f, [k]: v }));

  async function save(e: React.FormEvent) {
    e.preventDefault();
    const body = { ...form, value: form.kind === "percent" ? parsePercent(percent) : form.value };
    const { data, error } = preset
      ? await api.PUT("/v1/backoffice/outlets/{outletId}/discount-presets/{presetId}", {
        params: { path: { outletId, presetId: preset.id }, ...header },
        body,
      })
      : await api.POST("/v1/backoffice/outlets/{outletId}/discount-presets", { params: { path: { outletId }, ...header }, body });
    if (data) onDone(data);
    else setErrors(error?.code === "validation_failed" ? parseFieldErrors(error.detail) : { name: "Belum tersimpan. Coba lagi." });
  }

  return (
    <Dialog title={preset ? "Edit discount" : "New discount"} onClose={() => onDone()}>
      <form className="form" onSubmit={save}>
        <label className="field">
          <span>Name</span>
          <input value={form.name} maxLength={40} placeholder="Mis. Promo Senin, Diskon karyawan" onChange={(e) => set("name", e.target.value)} required autoFocus />
          <Err text={errors.name} />
        </label>
        <div className="form-row">
          <label className="field">
            <span>Type</span>
            <select value={form.kind} onChange={(e) => set("kind", e.target.value as PresetInput["kind"])}>
              <option value="percent">Persen</option>
              <option value="amount">Rupiah</option>
            </select>
            <Err text={errors.kind} />
          </label>
          <label className="field">
            <span>{form.kind === "percent" ? "Percent" : "Amount"}</span>
            {form.kind === "percent" ? (
              <input aria-label="Percent" inputMode="decimal" placeholder="10" value={percent} onChange={(e) => setPercent(e.target.value.replace(/[^\d.,]/g, ""))} />
            ) : (
              <MoneyInput label="Amount" value={form.value} onChange={(v) => set("value", v)} />
            )}
            <Err text={errors.value} />
          </label>
          <label className="field">
            <span>Applies to</span>
            <select value={form.scope} onChange={(e) => set("scope", e.target.value as PresetInput["scope"])}>
              <option value="order">Seluruh pesanan</option>
              <option value="line">Satu item</option>
            </select>
            <Err text={errors.scope} />
          </label>
        </div>
        <div className="actions form-foot">
          <button type="submit" className="btn btn-primary">Save discount</button>
          <button type="button" className="btn" onClick={() => onDone()}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}

function Discounts({ outletId, catalog, reload }: { outletId: string; catalog: Catalog; reload: () => void }) {
  const [editing, setEditing] = useState<Preset | "new" | null>(null);
  async function remove(p: Preset) {
    await api.DELETE("/v1/backoffice/outlets/{outletId}/discount-presets/{presetId}", {
      params: { path: { outletId, presetId: p.id }, ...header },
    });
    reload();
  }
  return (
    <section className="card">
      <div className="card-head">
        <div>
          <h2>Discounts</h2>
          <p className="muted small">Kasir bisa memakai diskon ini tanpa PIN manajer. Diskon lain tetap mengikuti batas di Settings.</p>
        </div>
        <button type="button" className="btn btn-primary btn-sm" onClick={() => setEditing("new")}>
          <Icon name="plus" size={16} /> Add discount
        </button>
      </div>
      {editing && (
        <PresetEditor
          key={editing === "new" ? "new" : editing.id}
          outletId={outletId}
          preset={editing === "new" ? null : editing}
          position={catalog.discountPresets.length}
          onDone={(saved) => {
            setEditing(null);
            if (!saved) return;
            showSuccess("Diskon tersimpan", "Kasir bisa memakainya setelah tablet sinkron.");
            reload();
          }}
        />
      )}
      {catalog.discountPresets.length === 0 && <Empty>Belum ada diskon.</Empty>}
      <ul className="list">
        {catalog.discountPresets.map((p) => (
          <li key={p.id}>
            <div className="grow">
              <div className="list-title">{p.name}</div>
              <div className="muted small">
                {presetValue(p)} · {p.scope === "order" ? "Seluruh pesanan" : "Satu item"}
              </div>
            </div>
            <button type="button" className="btn btn-sm" onClick={() => setEditing(p)}>
              Edit
            </button>
            <ConfirmButton label="Delete" onConfirm={() => remove(p)} />
          </li>
        ))}
      </ul>
    </section>
  );
}

const views = [
  { id: "items", label: "Items" },
  { id: "modifiers", label: "Tambahan" },
  { id: "discounts", label: "Discounts" },
] as const;
type View = (typeof views)[number]["id"];

function Menu({ outletId }: { outletId: string }) {
  const [view, setView] = useState<View>("items");
  const [catalog, setCatalog] = useState<Catalog | null>(null);
  const [editingItem, setEditingItem] = useState<Item | { newIn?: string } | null>(null);
  const [editingGroup, setEditingGroup] = useState<Group | "new" | null>(null);
  const [importing, setImporting] = useState(false);
  const [failed, setFailed] = useState(false);

  const reload = useCallback(() => {
    api.GET("/v1/backoffice/outlets/{outletId}/catalog", { params: { path: { outletId } } }).then(
      ({ data }) => {
        if (data) setCatalog(data);
        setFailed(!data);
      },
      () => setFailed(true),
    );
  }, [outletId]);
  useEffect(reload, [reload]);
  const imp = usePhotoImport(outletId, reload);

  if (!catalog) return failed ? <Empty mascot="laptop">Menu belum bisa dimuat. Cek internet, lalu muat ulang halaman ini.</Empty> : <Loading>Memuat menu…</Loading>;

  function openImport() {
    if (imp.run.stage === "done") imp.reset();
    setImporting(true);
  }
  function closeImport() {
    setImporting(false);
    if (imp.run.stage === "done") imp.reset();
  }

  async function removeGroup(g: Group) {
    await api.DELETE("/v1/backoffice/outlets/{outletId}/modifier-groups/{groupId}", {
      params: { path: { outletId, groupId: g.id }, ...header },
    });
    reload();
  }

  return (
    <div className="stack">
      <PageHeader
        title="Menu"
        sub="Perubahan tersimpan sebagai draf dan baru sampai ke tablet kasir setelah kamu pilih Publish. Tidak tersedia dan Discounts langsung berlaku."
        actions={
          view === "items" && (
            <>
              {catalog.photoImport && (
                <button type="button" className="btn" onClick={openImport}>
                  <Icon name="upload" size={18} /> {imp.busy ? "Reading photos…" : "Import from photo"}
                </button>
              )}
              <button type="button" className="btn btn-primary" onClick={() => setEditingItem({ newIn: catalog.categories[0]?.id })}>
                <Icon name="plus" size={18} /> Add item
              </button>
            </>
          )
        }
      />
      <DraftBar outletId={outletId} catalog={catalog} disabled={imp.busy} onChange={setCatalog} />
      {importing && <PhotoImportDialog imp={imp} onClose={closeImport} />}
      {!importing && (imp.run.stage === "done" || imp.run.stage === "error") && (
        <p className="note" role="status">
          {imp.run.stage === "error" ? imp.run.message : `Foto selesai dibaca. ${imp.run.result.itemCount} item masuk ke draf.`}{" "}
          <button type="button" className="btn btn-sm" onClick={() => setImporting(true)}>
            View
          </button>
        </p>
      )}
      <Tabs label="Bagian menu" tabs={views} value={view} onChange={setView} />

      {editingItem && (
        <ItemEditor
          key={"id" in editingItem ? editingItem.id : "new"}
          outletId={outletId}
          item={"id" in editingItem ? editingItem : null}
          newIn={"id" in editingItem ? undefined : editingItem.newIn}
          catalog={catalog}
          onDone={(saved) => {
            setEditingItem(null);
            if (!saved) return;
            showSuccess("Item tersimpan", "Masuk ke draf. Pilih Publish supaya sampai ke tablet kasir.");
            reload();
          }}
        />
      )}

      {view === "items" && (
        <ItemsView
          outletId={outletId}
          catalog={catalog}
          setCatalog={setCatalog}
          reload={reload}
          onImport={catalog.photoImport ? openImport : undefined}
          onEdit={setEditingItem}
          onAdd={(newIn) => setEditingItem({ newIn })}
        />
      )}

      {view === "modifiers" && <section className="card">
        <div className="card-head">
          <div>
            <h2>Tambahan</h2>
            <p className="muted small">Grup pilihan seperti level gula atau topping. Pasang ke item lewat Edit item.</p>
          </div>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setEditingGroup("new")}>
            <Icon name="plus" size={16} /> Add group
          </button>
        </div>
        {catalog.modifierGroups.length === 0 && <Empty>Belum ada grup Tambahan.</Empty>}
        {editingGroup && (
          <GroupEditor
            key={editingGroup === "new" ? "new" : editingGroup.id}
            outletId={outletId}
            group={editingGroup === "new" ? null : editingGroup}
            onDone={(saved) => {
              setEditingGroup(null);
              if (!saved) return;
              showSuccess("Grup Tambahan tersimpan", "Masuk ke draf. Pilih Publish supaya sampai ke tablet kasir.");
              reload();
            }}
          />
        )}
        <ul className="list">
          {catalog.modifierGroups.map((g) => (
            <li key={g.id}>
              <div className="grow">
                <div className="list-title">{g.name}</div>
                <div className="muted small">
                  {g.minSelect === 0 ? "Opsional" : `Wajib pilih ${g.minSelect}`} · maks {g.maxSelect} ·{" "}
                  {g.modifiers.map((m) => (m.price > 0 ? `${m.name} +${formatRupiah(m.price)}` : m.name)).join(", ")}
                </div>
              </div>
              <button type="button" className="btn btn-sm" onClick={() => setEditingGroup(g)}>
                Edit
              </button>
              <ConfirmButton label="Delete" onConfirm={() => removeGroup(g)} />
            </li>
          ))}
        </ul>
      </section>}

      {view === "discounts" && <Discounts outletId={outletId} catalog={catalog} reload={reload} />}
    </div>
  );
}

export default function MenuPage() {
  const { outlet } = useOutletSelection();
  if (!outlet) return <Empty mascot="laptop">Belum ada outlet.</Empty>;
  // remounted per outlet, so a draft or a running import never shows under another one
  return <Menu key={outlet.id} outletId={outlet.id} />;
}
