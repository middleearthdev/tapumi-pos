"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Empty, Loading, PageHeader } from "@tapumi-pos/ui";
import { Icon } from "@tapumi-pos/ui/Icon";
import { FormDialog, type Zone } from "@/components/form";
import { api, header, saveErrors } from "@/lib/api";
import { useLoad } from "@/lib/useLoad";

export default function MerchantsPage() {
  const router = useRouter();
  const { data, failed } = useLoad(() => api.GET("/v1/admin/merchants"));
  const [adding, setAdding] = useState(false);
  const [query, setQuery] = useState("");

  const all = data?.items ?? [];
  const q = query.trim().toLowerCase();
  const shown = all.filter((m) => [m.name, m.ownerName, m.ownerEmail].some((v) => v.toLowerCase().includes(q)));

  return (
    <>
      <PageHeader
        title="Merchants"
        sub="Daftarkan merchant baru dan pantau yang sudah berjalan."
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setAdding(true)}>
            <Icon name="plus" size={18} /> Add merchant
          </button>
        }
      />
      {adding && (
        <FormDialog
          title="Add merchant"
          note="Owner bisa langsung masuk ke backoffice dengan akun Google ini, lalu mengisi menu, pajak, dan memasang tablet."
          save="Add merchant"
          fields={[
            { name: "name", label: "Business name", max: 100 },
            { name: "ownerName", label: "Owner name", max: 60 },
            { name: "ownerEmail", label: "Owner Google email", type: "email" },
            { name: "ownerPhone", label: "Owner WhatsApp", type: "tel", help: "Hanya untuk dihubungi tim Tapumi, bukan untuk masuk." },
            { name: "outletName", label: "First outlet name", max: 100 },
            { name: "timezone", label: "Outlet time zone", type: "timezone" },
          ]}
          onClose={() => setAdding(false)}
          onSave={async (v) => {
            const { data: saved, error } = await api.POST("/v1/admin/merchants", {
              params: header,
              body: { name: v.name, ownerName: v.ownerName, ownerEmail: v.ownerEmail, ownerPhone: v.ownerPhone, outletName: v.outletName, timezone: v.timezone as Zone },
            });
            if (!saved) return saveErrors(error, "ownerEmail");
            router.push(`/merchants/detail/?id=${saved.id}&invite=1`);
            return null;
          }}
        />
      )}
      {failed ? (
        <Empty>Merchant tidak bisa dimuat. Muat ulang halaman.</Empty>
      ) : !data ? (
        <Loading>Memuat merchant…</Loading>
      ) : (
        <>
          <section className="card">
            <div className="search">
              <Icon name="search" size={18} />
              <input type="search" placeholder="Cari merchant atau owner" aria-label="Cari merchant atau owner" value={query} onChange={(e) => setQuery(e.target.value)} />
            </div>
            {shown.length === 0 ? (
              <Empty>{all.length === 0 ? "Belum ada merchant. Pilih Add merchant untuk mendaftarkan yang pertama." : "Tidak ada merchant yang cocok."}</Empty>
            ) : (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th scope="col">Merchant</th>
                      <th scope="col">Owner</th>
                      <th scope="col" className="num">
                        Outlet
                      </th>
                      <th scope="col" className="num">
                        Tablet
                      </th>
                      <th scope="col">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {shown.map((m) => (
                      <tr key={m.id}>
                        <td>
                          <Link href={`/merchants/detail/?id=${m.id}`}>
                            <strong>{m.name}</strong>
                          </Link>
                        </td>
                        <td>
                          {m.ownerName}
                          <div className="list-sub">{m.ownerEmail}</div>
                        </td>
                        <td className="num">{m.outlets}</td>
                        <td className="num">{m.devices}</td>
                        <td>
                          <span className="badges">
                            <span className={`pill ${m.active ? "badge-green" : "badge-grey"}`}>{m.active ? "Aktif" : "Nonaktif"}</span>
                            {m.active && m.deviceIssues > 0 && <span className="pill badge-orange">{m.deviceIssues} tablet perlu dicek</span>}
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}
    </>
  );
}
