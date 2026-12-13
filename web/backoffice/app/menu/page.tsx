"use client";

import { Suspense, useCallback, useEffect, useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { AppShell } from "@/components/AppShell";
import { api } from "@/lib/api";
import { formatRupiah, parseFieldErrors, parseRupiah } from "@/lib/format";
import { OutletPicker, useOutletSelection } from "@/lib/outlets";
import { webClient } from "@/lib/session";

type Catalog = components["schemas"]["Catalog"];
type Item = components["schemas"]["Item"];
type ItemInput = components["schemas"]["ItemInput"];
type Group = components["schemas"]["ModifierGroup"];
type GroupInput = components["schemas"]["ModifierGroupInput"];
type Category = components["schemas"]["Category"];

const header = { header: webClient };

function priceRange(item: Item): string {
  const prices = item.variants.map((v) => v.price);
  const lo = Math.min(...prices);
  const hi = Math.max(...prices);
  return lo === hi ? formatRupiah(lo) : `${formatRupiah(lo)} – ${formatRupiah(hi)}`;
}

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

function emptyItem(categoryId?: string): ItemInput {
  return {
    categoryId,
    name: "",
    description: "",
    sku: "",
    barcode: "",
    taxable: true,
    serviceApplies: true,
    position: 0,
    variants: [{ name: "", price: 0 }],
    modifierGroupIds: [],
  };
}

function ItemEditor({
  outletId,
  item,
  catalog,
  onDone,
}: {
  outletId: string;
  item: Item | null;
  catalog: Catalog;
  onDone: (saved?: Item) => void;
}) {
  const [form, setForm] = useState<ItemInput>(() =>
    item
      ? {
          categoryId: item.categoryId,
          name: item.name,
          description: item.description,
          sku: item.sku,
          barcode: item.barcode,
          taxable: item.taxable,
          serviceApplies: item.serviceApplies,
          position: item.position,
          variants: item.variants.map((v) => ({ id: v.id, name: v.name, price: v.price })),
          modifierGroupIds: item.modifierGroupIds,
        }
      : emptyItem(catalog.categories[0]?.id),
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
    <form className="panel editor stack" onSubmit={save}>
      <h2>{item ? "Edit item" : "New item"}</h2>
      <div className="row">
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
        <strong>Varian & harga</strong>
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
              className="ghost small"
              disabled={form.variants.length === 1}
              onClick={() => set("variants", form.variants.filter((_, j) => j !== i))}
            >
              Remove
            </button>
          </div>
        ))}
        <Err text={errors.variants} />
        {form.variants.length < 20 && (
          <button type="button" className="ghost small" onClick={() => set("variants", [...form.variants, { name: "", price: 0 }])}>
            Add Varian
          </button>
        )}
      </div>

      <div>
        <strong>Tambahan</strong>
        {catalog.modifierGroups.length === 0 ? (
          <p className="muted small">Belum ada grup Tambahan. Buat di bagian Tambahan di bawah.</p>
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
      <div className="row">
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
      <div className="actions">
        <button type="submit" disabled={saving}>
          {saving ? "Saving…" : "Save item"}
        </button>
        <button type="button" className="ghost" onClick={() => onDone()}>
          Cancel
        </button>
      </div>
    </form>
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
    <form className="panel editor stack" onSubmit={save}>
      <h2>{group ? "Edit Tambahan group" : "New Tambahan group"}</h2>
      <label className="field">
        <span>Name</span>
        <input value={form.name} maxLength={50} placeholder="Mis. Level gula, Topping" onChange={(e) => set("name", e.target.value)} required autoFocus />
        <Err text={errors.name} />
      </label>
      <div className="row">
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
        <strong>Pilihan</strong>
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
              className="ghost small"
              disabled={form.modifiers.length === 1}
              onClick={() => set("modifiers", form.modifiers.filter((_, j) => j !== i))}
            >
              Remove
            </button>
          </div>
        ))}
        <Err text={errors.modifiers} />
        {form.modifiers.length < 30 && (
          <button type="button" className="ghost small" onClick={() => set("modifiers", [...form.modifiers, { name: "", price: 0, available: true }])}>
            Add option
          </button>
        )}
      </div>
      <div className="actions">
        <button type="submit">Save group</button>
        <button type="button" className="ghost" onClick={() => onDone()}>
          Cancel
        </button>
      </div>
    </form>
  );
}

function ConfirmButton({ label, onConfirm }: { label: string; onConfirm: () => void }) {
  const [asking, setAsking] = useState(false);
  if (!asking)
    return (
      <button type="button" className="ghost small" onClick={() => setAsking(true)}>
        {label}
      </button>
    );
  return (
    <span className="actions">
      <button type="button" className="danger small" onClick={onConfirm}>
        Yes, {label.toLowerCase()}
      </button>
      <button type="button" className="ghost small" onClick={() => setAsking(false)}>
        Cancel
      </button>
    </span>
  );
}

function Categories({ outletId, catalog, reload }: { outletId: string; catalog: Catalog; reload: () => void }) {
  const [name, setName] = useState("");
  const [editing, setEditing] = useState<Category | null>(null);
  const [error, setError] = useState("");

  async function add(e: React.FormEvent) {
    e.preventDefault();
    const { error } = await api.POST("/v1/backoffice/outlets/{outletId}/categories", {
      params: { path: { outletId }, ...header },
      body: { name, position: catalog.categories.length },
    });
    if (error) setError(parseFieldErrors(error.detail).name ?? "Belum tersimpan.");
    else {
      setName("");
      setError("");
      reload();
    }
  }

  async function rename(c: Category) {
    await api.PUT("/v1/backoffice/outlets/{outletId}/categories/{categoryId}", {
      params: { path: { outletId, categoryId: c.id }, ...header },
      body: { name: c.name, position: c.position },
    });
    setEditing(null);
    reload();
  }

  async function move(c: Category, delta: number) {
    const list = [...catalog.categories];
    const i = list.findIndex((x) => x.id === c.id);
    const j = i + delta;
    if (j < 0 || j >= list.length) return;
    [list[i], list[j]] = [list[j], list[i]];
    await Promise.all(
      list.map((x, position) =>
        x.position === position
          ? null
          : api.PUT("/v1/backoffice/outlets/{outletId}/categories/{categoryId}", {
              params: { path: { outletId, categoryId: x.id }, ...header },
              body: { name: x.name, position },
            }),
      ),
    );
    reload();
  }

  async function remove(c: Category) {
    await api.DELETE("/v1/backoffice/outlets/{outletId}/categories/{categoryId}", { params: { path: { outletId, categoryId: c.id }, ...header } });
    reload();
  }

  return (
    <section className="panel">
      <h2>Categories</h2>
      <ul className="list">
        {catalog.categories.map((c, i) => (
          <li key={c.id}>
            {editing?.id === c.id ? (
              <>
                <input className="grow" value={editing.name} maxLength={50} onChange={(e) => setEditing({ ...editing, name: e.target.value })} />
                <button type="button" className="small" onClick={() => rename(editing)}>
                  Save
                </button>
              </>
            ) : (
              <>
                <span className="grow">{c.name}</span>
                <button type="button" className="ghost small" aria-label="Move up" disabled={i === 0} onClick={() => move(c, -1)}>
                  ↑
                </button>
                <button type="button" className="ghost small" aria-label="Move down" disabled={i === catalog.categories.length - 1} onClick={() => move(c, 1)}>
                  ↓
                </button>
                <button type="button" className="ghost small" onClick={() => setEditing(c)}>
                  Rename
                </button>
                <ConfirmButton label="Delete" onConfirm={() => remove(c)} />
              </>
            )}
          </li>
        ))}
      </ul>
      <form className="actions" onSubmit={add} style={{ marginTop: 12 }}>
        <input placeholder="Kategori baru, mis. Kopi" value={name} maxLength={50} onChange={(e) => setName(e.target.value)} required />
        <button type="submit" className="small">
          Add category
        </button>
      </form>
      {error && <p className="error small">{error}</p>}
      <p className="muted small">Menghapus kategori tidak menghapus item di dalamnya.</p>
    </section>
  );
}

function Menu() {
  const { outlets, outlet, select } = useOutletSelection();
  const [catalog, setCatalog] = useState<Catalog | null>(null);
  const [editingItem, setEditingItem] = useState<Item | "new" | null>(null);
  const [editingGroup, setEditingGroup] = useState<Group | "new" | null>(null);
  const outletId = outlet?.id;

  const reload = useCallback(() => {
    if (!outletId) return;
    api.GET("/v1/backoffice/outlets/{outletId}/catalog", { params: { path: { outletId } } }).then(({ data }) => setCatalog(data ?? null));
  }, [outletId]);
  useEffect(reload, [reload]);

  if (outlets === null || (outlet && catalog === null)) return <p className="muted">Memuat menu…</p>;
  if (!outlet || !catalog) return <p className="muted">Belum ada outlet.</p>;

  async function toggle(item: Item) {
    await api.PUT("/v1/backoffice/outlets/{outletId}/items/{itemId}/availability", {
      params: { path: { outletId: outlet!.id, itemId: item.id }, ...header },
      body: { available: !item.available },
    });
    reload();
  }
  async function removeItem(item: Item) {
    await api.DELETE("/v1/backoffice/outlets/{outletId}/items/{itemId}", { params: { path: { outletId: outlet!.id, itemId: item.id }, ...header } });
    reload();
  }
  async function removeGroup(g: Group) {
    await api.DELETE("/v1/backoffice/outlets/{outletId}/modifier-groups/{groupId}", {
      params: { path: { outletId: outlet!.id, groupId: g.id }, ...header },
    });
    reload();
  }

  const groupName = new Map(catalog.modifierGroups.map((g) => [g.id, g.name]));
  const sections = [
    ...catalog.categories.map((c) => ({ id: c.id, name: c.name, items: catalog.items.filter((i) => i.categoryId === c.id) })),
    { id: "none", name: "Tanpa kategori", items: catalog.items.filter((i) => !i.categoryId) },
  ].filter((s) => s.id !== "none" || s.items.length > 0);

  return (
    <div className="stack">
      <div className="toolbar">
        <h1 style={{ margin: 0 }}>Menu</h1>
        <button type="button" onClick={() => setEditingItem("new")}>
          Add item
        </button>
      </div>
      <OutletPicker outlets={outlets} outlet={outlet} select={select} />
      <p className="muted small">Perubahan menu sampai ke tablet kasir saat sinkron berikutnya. Pesanan yang sudah dibuat tidak ikut berubah.</p>

      {editingItem && (
        <ItemEditor
          key={editingItem === "new" ? "new" : editingItem.id}
          outletId={outlet.id}
          item={editingItem === "new" ? null : editingItem}
          catalog={catalog}
          onDone={(saved) => {
            setEditingItem(null);
            if (saved) reload();
          }}
        />
      )}

      {catalog.items.length === 0 && !editingItem && (
        <section className="panel">
          <p className="muted">Menu masih kosong. Mulai dengan menambah kategori, lalu item pertama kamu.</p>
        </section>
      )}

      {sections.map((s) => (
        <section key={s.id} className="panel">
          <h2>{s.name}</h2>
          {s.items.length === 0 ? (
            <p className="muted small">Belum ada item.</p>
          ) : (
            <ul className="list">
              {s.items.map((item) => (
                <li key={item.id}>
                  <div className="grow">
                    <strong>{item.name}</strong>
                    <div className="muted small">
                      {priceRange(item)}
                      {item.variants.length > 1 && ` · ${item.variants.map((v) => v.name).join(", ")}`}
                    </div>
                    <div>
                      {!item.available && <span className="tag warn">Tidak tersedia</span>}
                      {item.modifierGroupIds.map((g) => (
                        <span key={g} className="tag">
                          {groupName.get(g)}
                        </span>
                      ))}
                    </div>
                  </div>
                  <button type="button" className="ghost small" onClick={() => toggle(item)}>
                    {item.available ? "Mark unavailable" : "Mark available"}
                  </button>
                  <button type="button" className="ghost small" onClick={() => setEditingItem(item)}>
                    Edit
                  </button>
                  <ConfirmButton label="Delete" onConfirm={() => removeItem(item)} />
                </li>
              ))}
            </ul>
          )}
        </section>
      ))}

      <Categories outletId={outlet.id} catalog={catalog} reload={reload} />

      <section className="panel">
        <h2>
          Tambahan
          <button type="button" className="small" onClick={() => setEditingGroup("new")}>
            Add group
          </button>
        </h2>
        <p className="muted small">Grup pilihan seperti level gula atau topping. Pasang ke item lewat Edit item.</p>
        {editingGroup && (
          <GroupEditor
            key={editingGroup === "new" ? "new" : editingGroup.id}
            outletId={outlet.id}
            group={editingGroup === "new" ? null : editingGroup}
            onDone={(saved) => {
              setEditingGroup(null);
              if (saved) reload();
            }}
          />
        )}
        <ul className="list">
          {catalog.modifierGroups.map((g) => (
            <li key={g.id}>
              <div className="grow">
                <strong>{g.name}</strong>
                <div className="muted small">
                  {g.minSelect === 0 ? "Opsional" : `Wajib pilih ${g.minSelect}`} · maks {g.maxSelect} ·{" "}
                  {g.modifiers.map((m) => (m.price > 0 ? `${m.name} +${formatRupiah(m.price)}` : m.name)).join(", ")}
                </div>
              </div>
              <button type="button" className="ghost small" onClick={() => setEditingGroup(g)}>
                Edit
              </button>
              <ConfirmButton label="Delete" onConfirm={() => removeGroup(g)} />
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}

export default function MenuPage() {
  return (
    <AppShell>
      <Suspense>
        <Menu />
      </Suspense>
    </AppShell>
  );
}
