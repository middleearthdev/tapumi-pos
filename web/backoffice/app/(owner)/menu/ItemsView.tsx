"use client";

import { useEffect, useRef, useState, type DragEvent, type FormEvent } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Icon } from "@tapumi-pos/ui/Icon";
import { MoreMenu } from "@tapumi-pos/ui/MoreMenu";
import { Badge, Dialog, Empty } from "@tapumi-pos/ui";
import { showSuccess } from "@tapumi-pos/ui/success";
import { api } from "@/lib/api";
import { formatRupiah, parseFieldErrors } from "@tapumi-pos/ui/format";
import { webClient } from "@/lib/session";

type Catalog = components["schemas"]["Catalog"];
type Item = components["schemas"]["Item"];
type ItemInput = components["schemas"]["ItemInput"];

const header = { header: webClient };
// Key of the section for items without a category; it always stays last.
const NONE = "none";

type Section = { id: string; name: string; items: Item[] };
type Drag = { kind: "item" | "category"; id: string };
type Ask = { kind: "newCategory" } | { kind: "rename"; id: string; name: string } | { kind: "deleteCategory"; id: string; name: string } | { kind: "deleteItem"; item: Item };

export function itemInput(item: Item): ItemInput {
  return {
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
  };
}

function priceRange(item: Item): string {
  const prices = item.variants.map((v) => v.price);
  const lo = Math.min(...prices);
  const hi = Math.max(...prices);
  return lo === hi ? formatRupiah(lo) : `${formatRupiah(lo)} – ${formatRupiah(hi)}`;
}

function CategoryForm({ initial, onSave, onClose }: { initial: string; onSave: (name: string) => Promise<string | null>; onClose: () => void }) {
  const [name, setName] = useState(initial);
  const [error, setError] = useState("");
  async function submit(e: FormEvent) {
    e.preventDefault();
    const problem = await onSave(name).catch(() => "Belum tersimpan. Coba lagi.");
    if (problem) setError(problem);
    else onClose();
  }
  return (
    <form className="form" onSubmit={submit}>
      <label className="field">
        <span>Name</span>
        <input value={name} maxLength={50} placeholder="Mis. Kopi" onChange={(e) => setName(e.target.value)} required />
        {error && <small className="error">{error}</small>}
      </label>
      <div className="actions">
        <button type="submit" className="btn btn-primary">
          Save category
        </button>
        <button type="button" className="btn" onClick={onClose}>
          Cancel
        </button>
      </div>
    </form>
  );
}

export function ItemsView({
  outletId,
  catalog,
  setCatalog,
  reload,
  onEdit,
  onAdd,
  onImport,
}: {
  outletId: string;
  catalog: Catalog;
  setCatalog: (c: Catalog) => void;
  reload: () => void;
  onEdit: (item: Item) => void;
  onAdd: (categoryId?: string) => void;
  onImport?: () => void;
}) {
  const [query, setQuery] = useState("");
  const [onlyUnavailable, setOnlyUnavailable] = useState(false);
  const [collapsed, setCollapsed] = useState<string[]>([]);
  const [current, setCurrent] = useState<string>();
  const [ask, setAsk] = useState<Ask | null>(null);
  const [error, setError] = useState("");
  const [drag, setDrag] = useState<Drag | null>(null);
  const [over, setOver] = useState<{ id: string; after: boolean } | null>(null);
  const refs = useRef(new Map<string, HTMLElement>());

  const sections: Section[] = [
    ...catalog.categories.map((c) => ({ id: c.id, name: c.name, items: catalog.items.filter((i) => i.categoryId === c.id) })),
    { id: NONE, name: "Tanpa kategori", items: catalog.items.filter((i) => !i.categoryId) },
  ].filter((s) => s.id !== NONE || s.items.length > 0);
  const text = query.trim().toLowerCase();
  const filtering = text !== "" || onlyUnavailable;
  const matches = (i: Item) => (!onlyUnavailable || !i.available) && [i.name, i.description, i.sku, i.barcode].some((v) => v.toLowerCase().includes(text));
  const unavailable = catalog.items.filter((i) => !i.available).length;
  const sectionIds = sections.map((s) => s.id).join(",");
  const active = current && sections.some((s) => s.id === current) ? current : sections[0]?.id;

  // the rail follows the section at the top of the window; the last one counts once the page is at its end
  useEffect(() => {
    const ids = sectionIds.split(",");
    const onScroll = () => {
      const passed = ids.filter((id) => (refs.current.get(id)?.getBoundingClientRect().top ?? Infinity) < 120);
      const atEnd = window.scrollY > 0 && window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 2;
      setCurrent(atEnd ? ids.at(-1) : (passed.at(-1) ?? ids[0]));
    };
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, [sectionIds]);

  // Shows a change at once, saves it, then reads the server's version back even when saving failed.
  async function save(next: Catalog, requests: () => Promise<{ error?: unknown }>[]) {
    setError("");
    setCatalog(next);
    const results = await Promise.allSettled(requests());
    if (results.some((r) => r.status === "rejected" || r.value.error)) setError("Perubahan belum tersimpan. Coba lagi.");
    reload();
  }

  function putItem(item: Item) {
    return api.PUT("/v1/backoffice/outlets/{outletId}/items/{itemId}", { params: { path: { outletId, itemId: item.id }, ...header }, body: itemInput(item) });
  }
  function putCategory(c: { id: string; name: string; position: number }) {
    return api.PUT("/v1/backoffice/outlets/{outletId}/categories/{categoryId}", {
      params: { path: { outletId, categoryId: c.id }, ...header },
      body: { name: c.name, position: c.position },
    });
  }

  // index counts positions in the target section without the moved item
  function placeItem(id: string, sectionId: string, index: number) {
    const item = catalog.items.find((i) => i.id === id);
    if (!item) return;
    const target = catalog.items.filter((i) => (i.categoryId ?? NONE) === sectionId && i.id !== id);
    target.splice(index, 0, { ...item, categoryId: sectionId === NONE ? undefined : sectionId });
    const placed = target.map((i, position) => ({ ...i, position }));
    const before = new Map(catalog.items.map((i) => [i.id, i]));
    const changed = placed.filter((i) => i.position !== before.get(i.id)?.position || i.categoryId !== before.get(i.id)?.categoryId);
    if (changed.length === 0) return;
    const ids = new Set(placed.map((i) => i.id));
    void save({ ...catalog, items: [...catalog.items.filter((i) => !ids.has(i.id)), ...placed] }, () => changed.map(putItem));
  }

  function placeCategory(id: string, index: number) {
    const moved = catalog.categories.find((c) => c.id === id);
    if (!moved) return;
    const rest = catalog.categories.filter((c) => c.id !== id);
    rest.splice(index, 0, moved);
    const categories = rest.map((c, position) => ({ ...c, position }));
    const before = new Map(catalog.categories.map((c) => [c.id, c.position]));
    const changed = categories.filter((c) => c.position !== before.get(c.id));
    if (changed.length > 0) void save({ ...catalog, categories }, () => changed.map(putCategory));
  }

  function toggleAvailable(item: Item) {
    const available = !item.available;
    void save({ ...catalog, items: catalog.items.map((i) => (i.id === item.id ? { ...i, available } : i)) }, () => [
      api.PUT("/v1/backoffice/outlets/{outletId}/items/{itemId}/availability", { params: { path: { outletId, itemId: item.id }, ...header }, body: { available } }),
    ]);
  }

  function remove(a: Extract<Ask, { kind: "deleteItem" | "deleteCategory" }>) {
    setAsk(null);
    if (a.kind === "deleteItem") {
      void save({ ...catalog, items: catalog.items.filter((i) => i.id !== a.item.id) }, () => [
        api.DELETE("/v1/backoffice/outlets/{outletId}/items/{itemId}", { params: { path: { outletId, itemId: a.item.id }, ...header } }),
      ]);
    } else {
      void save(catalog, () => [api.DELETE("/v1/backoffice/outlets/{outletId}/categories/{categoryId}", { params: { path: { outletId, categoryId: a.id }, ...header } })]);
    }
  }

  async function saveCategory(a: Extract<Ask, { kind: "newCategory" | "rename" }>, name: string): Promise<string | null> {
    const { error } =
      a.kind === "newCategory"
        ? await api.POST("/v1/backoffice/outlets/{outletId}/categories", { params: { path: { outletId }, ...header }, body: { name, position: catalog.categories.length } })
        : await putCategory({ id: a.id, name, position: catalog.categories.find((c) => c.id === a.id)?.position ?? 0 });
    if (error) return parseFieldErrors(error.detail).name ?? "Belum tersimpan. Coba lagi.";
    showSuccess("Kategori tersimpan", "Masuk ke draf. Pilih Publish supaya sampai ke tablet kasir.");
    reload();
    return null;
  }

  function jumpTo(id: string) {
    setCollapsed((list) => list.filter((x) => x !== id));
    requestAnimationFrame(() => refs.current.get(id)?.scrollIntoView({ behavior: "smooth", block: "start" }));
  }

  function endDrag() {
    setDrag(null);
    setOver(null);
  }

  const dragProps = (kind: Drag["kind"], id: string, onDrop: (dragged: string, after: boolean) => void) => ({
    draggable: !filtering && id !== NONE,
    "data-dragging": drag?.id === id || undefined,
    "data-drop": drag?.kind === kind && over?.id === id && drag.id !== id ? (over.after ? "after" : "before") : undefined,
    onDragStart: (e: DragEvent) => {
      e.dataTransfer.effectAllowed = "move";
      e.dataTransfer.setData("text/plain", id);
      setDrag({ kind, id });
    },
    onDragEnd: endDrag,
    onDragOver: (e: DragEvent) => {
      if (drag?.kind !== kind) return;
      e.preventDefault();
      e.stopPropagation();
      const r = e.currentTarget.getBoundingClientRect();
      const after = e.clientY > r.top + r.height / 2;
      if (over?.id !== id || over.after !== after) setOver({ id, after });
    },
    onDrop: (e: DragEvent) => {
      if (drag?.kind !== kind) return;
      e.preventDefault();
      e.stopPropagation();
      if (drag.id !== id) onDrop(drag.id, over?.id === id && over.after);
      endDrag();
    },
  });

  // dropping an item on a category name, in the list or in the rail, appends it there
  const dropInto = (sectionId: string) => ({
    onDragOver: (e: DragEvent) => {
      if (drag?.kind !== "item") return;
      e.preventDefault();
      if (over?.id !== sectionId) setOver({ id: sectionId, after: true });
    },
    onDrop: (e: DragEvent) => {
      if (drag?.kind !== "item") return;
      e.preventDefault();
      placeItem(drag.id, sectionId, Infinity);
      endDrag();
    },
  });
  const into = (sectionId: string) => (drag?.kind === "item" && over?.id === sectionId) || undefined;

  const indexAfterDrop = (ids: string[], dragged: string, target: string, after: boolean) => ids.filter((x) => x !== dragged).indexOf(target) + (after ? 1 : 0);
  const visible = sections.map((s) => ({ ...s, shown: s.items.filter(matches) })).filter((s) => !filtering || s.shown.length > 0);

  return (
    <div className="menu-layout">
      <nav className="menu-rail" aria-label="Category">
        <span className="menu-rail-title">Category</span>
        {sections.map((s) => {
          const own = dragProps("category", s.id, (dragged, after) =>
            placeCategory(dragged, s.id === NONE ? Infinity : indexAfterDrop(catalog.categories.map((c) => c.id), dragged, s.id, after)),
          );
          const drop = dropInto(s.id);
          return (
            <button
              key={s.id}
              type="button"
              className="menu-rail-item"
              aria-current={active === s.id || undefined}
              data-into={into(s.id)}
              onClick={() => jumpTo(s.id)}
              {...own}
              onDragOver={drag?.kind === "item" ? drop.onDragOver : own.onDragOver}
              onDrop={drag?.kind === "item" ? drop.onDrop : own.onDrop}
            >
              <span className="grow">{s.name}</span>
              <span className="menu-count">{s.items.length}</span>
            </button>
          );
        })}
        <button type="button" className="menu-rail-item menu-rail-add" onClick={() => setAsk({ kind: "newCategory" })}>
          <Icon name="plus" size={16} /> Category
        </button>
      </nav>

      <div className="stack menu-main">
        <div className="menu-filter">
          <label className="search">
            <Icon name="search" size={18} />
            <span className="sr">Cari item</span>
            <input type="search" value={query} placeholder={`Cari di ${catalog.items.length} item…`} onChange={(e) => setQuery(e.target.value)} />
          </label>
          {(unavailable > 0 || onlyUnavailable) && (
            <button type="button" className="chip-btn" aria-pressed={onlyUnavailable} onClick={() => setOnlyUnavailable(!onlyUnavailable)}>
              Tidak tersedia <span className="menu-count">{unavailable}</span>
            </button>
          )}
        </div>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        {sections.length === 0 && (
          <section className="card">
            <Empty mascot="boba">
              {onImport ? "Menu masih kosong. Tambah kategori pertama, atau isi otomatis dari foto menu kamu." : "Menu masih kosong. Mulai dengan menambah kategori, lalu item pertama kamu."}
            </Empty>
            {onImport && (
              <div className="actions import-cta">
                <button type="button" className="btn btn-primary" onClick={onImport}>
                  <Icon name="upload" size={18} /> Import from photo
                </button>
              </div>
            )}
          </section>
        )}
        {filtering && visible.length === 0 && (
          <section className="card">
            <Empty>Tidak ada item yang cocok.</Empty>
          </section>
        )}
        {visible.map((s) => {
          const open = filtering || !collapsed.includes(s.id);
          const at = catalog.categories.findIndex((c) => c.id === s.id);
          return (
            <section
              key={s.id}
              ref={(el) => {
                if (el) refs.current.set(s.id, el);
                else refs.current.delete(s.id);
              }}
              className="card menu-cat"
              data-into={into(s.id)}
              {...dropInto(s.id)}
            >
              <div className="menu-cat-head">
                <button
                  type="button"
                  className="menu-cat-toggle"
                  aria-expanded={open}
                  disabled={filtering}
                  onClick={() => setCollapsed((list) => (list.includes(s.id) ? list.filter((x) => x !== s.id) : [...list, s.id]))}
                >
                  <span className="menu-cat-chevron" data-open={open}>
                    <Icon name="chevron" size={16} />
                  </span>
                  <h2>{s.name}</h2>
                  <span className="muted small">{filtering ? `${s.shown.length} dari ${s.items.length} item` : `${s.items.length} item`}</span>
                </button>
                {s.id !== NONE && (
                  <MoreMenu
                    label={`Aksi kategori ${s.name}`}
                    actions={[
                      { label: "Add item", onSelect: () => onAdd(s.id) },
                      { label: "Rename", onSelect: () => setAsk({ kind: "rename", id: s.id, name: s.name }) },
                      { label: "Move up", disabled: at === 0, onSelect: () => placeCategory(s.id, at - 1) },
                      { label: "Move down", disabled: at === catalog.categories.length - 1, onSelect: () => placeCategory(s.id, at + 1) },
                      { label: "Delete category", danger: true, onSelect: () => setAsk({ kind: "deleteCategory", id: s.id, name: s.name }) },
                    ]}
                  />
                )}
              </div>
              {open && s.items.length === 0 && <p className="muted small menu-cat-empty">Belum ada item. Tarik item ke sini atau tambah baru.</p>}
              {open && (
                <ul className="menu-rows">
                  {s.shown.map((item) => {
                    const i = s.items.indexOf(item);
                    return (
                      <li
                        key={item.id}
                        className="menu-row"
                        {...dragProps("item", item.id, (dragged, after) => placeItem(dragged, s.id, indexAfterDrop(s.items.map((x) => x.id), dragged, item.id, after)))}
                      >
                        <span className="menu-grip" data-hidden={filtering} aria-hidden="true">
                          <Icon name="grip" size={16} />
                        </span>
                        <button type="button" className="menu-row-open" onClick={() => onEdit(item)}>
                          <span className="menu-row-text">
                            <span className="menu-row-name">
                              {item.name}
                              {catalog.changes.addedItems.includes(item.id) && <Badge tone="blue">Baru</Badge>}
                              {catalog.changes.updatedItems.includes(item.id) && <Badge tone="orange">Diubah</Badge>}
                              {!item.available && <Badge tone="red">Tidak tersedia</Badge>}
                            </span>
                            {item.description && <span className="menu-row-desc">{item.description}</span>}
                          </span>
                          <span className="menu-row-meta">
                            {item.variants.length > 1 && <span className="menu-row-variants">{item.variants.length} Varian</span>}
                            <span className="menu-row-price">{priceRange(item)}</span>
                          </span>
                        </button>
                        <MoreMenu
                          label={`Aksi ${item.name}`}
                          actions={[
                            { label: "Edit", onSelect: () => onEdit(item) },
                            { label: item.available ? "Mark unavailable" : "Mark available", onSelect: () => toggleAvailable(item) },
                            { label: "Move up", disabled: filtering || i === 0, onSelect: () => placeItem(item.id, s.id, i - 1) },
                            { label: "Move down", disabled: filtering || i === s.items.length - 1, onSelect: () => placeItem(item.id, s.id, i + 1) },
                            { label: "Delete", danger: true, onSelect: () => setAsk({ kind: "deleteItem", item }) },
                          ]}
                        />
                      </li>
                    );
                  })}
                </ul>
              )}
              {open && !filtering && s.id !== NONE && (
                <button type="button" className="menu-add-item" onClick={() => onAdd(s.id)}>
                  <Icon name="plus" size={16} /> Add item
                </button>
              )}
            </section>
          );
        })}
      </div>

      {ask && (ask.kind === "newCategory" || ask.kind === "rename") && (
        <Dialog title={ask.kind === "newCategory" ? "New category" : "Rename category"} onClose={() => setAsk(null)}>
          <CategoryForm initial={ask.kind === "rename" ? ask.name : ""} onSave={(name) => saveCategory(ask, name)} onClose={() => setAsk(null)} />
        </Dialog>
      )}
      {ask && (ask.kind === "deleteItem" || ask.kind === "deleteCategory") && (
        <Dialog title={ask.kind === "deleteItem" ? `Delete ${ask.item.name}?` : `Delete ${ask.name}?`} onClose={() => setAsk(null)}>
          <div className="form">
            <p>
              {ask.kind === "deleteItem"
                ? "Item hilang dari tablet kasir setelah kamu Publish. Transaksi lama tidak berubah."
                : "Item di dalamnya tidak ikut terhapus dan pindah ke Tanpa kategori."}
            </p>
            <div className="actions">
              <button type="button" className="btn btn-danger" onClick={() => remove(ask)}>
                Yes, delete
              </button>
              <button type="button" className="btn" onClick={() => setAsk(null)}>
                Cancel
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  );
}
