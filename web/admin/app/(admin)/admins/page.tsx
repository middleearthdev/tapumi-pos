"use client";

import { useState } from "react";
import { ConfirmButton, Empty, Initials, Loading, PageHeader } from "@tapumi-pos/ui";
import { Icon } from "@tapumi-pos/ui/Icon";
import { showSuccess } from "@tapumi-pos/ui/success";
import { FormDialog } from "@/components/form";
import { api, header, saveErrors } from "@/lib/api";
import { useSession } from "@/lib/session";
import { useLoad } from "@/lib/useLoad";

export default function AdminsPage() {
  const me = useSession();
  const { data, setData, failed } = useLoad(() => api.GET("/v1/admin/admins"));
  const [adding, setAdding] = useState(false);
  const [error, setError] = useState("");

  async function setActive(adminId: string, active: boolean) {
    const r = await api.PUT("/v1/admin/admins/{adminId}", { params: { path: { adminId }, ...header }, body: { active } }).catch(() => null);
    setError(r?.data ? "" : (r?.error?.detail ?? "Belum tersimpan. Coba lagi."));
    if (r?.data) {
      setData(r.data);
      showSuccess(active ? "Admin diaktifkan" : "Admin dinonaktifkan");
    }
  }

  return (
    <>
      <PageHeader
        title="Admins"
        sub="Tim Tapumi yang bisa membuka admin platform. Semua admin punya izin yang sama."
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setAdding(true)}>
            <Icon name="plus" size={18} /> Add admin
          </button>
        }
      />
      {adding && (
        <FormDialog
          title="Add admin"
          note="Admin bisa mengubah semua merchant. Tambahkan hanya anggota tim Tapumi."
          save="Add admin"
          fields={[
            { name: "name", label: "Name", max: 60 },
            { name: "email", label: "Google email", type: "email" },
          ]}
          onClose={() => setAdding(false)}
          onSave={async (v) => {
            const r = await api.POST("/v1/admin/admins", { params: header, body: { name: v.name, email: v.email } });
            if (!r.data) return saveErrors(r.error, "email");
            setData(r.data);
            setAdding(false);
            showSuccess("Admin ditambahkan", `${v.name} bisa masuk dengan akun Google-nya.`);
            return null;
          }}
        />
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {failed ? (
        <Empty>Admin tidak bisa dimuat. Muat ulang halaman.</Empty>
      ) : !data ? (
        <Loading>Memuat admin…</Loading>
      ) : (
        <section className="card">
          <ul className="list">
            {data.items.map((a) => (
              <li key={a.id}>
                <Initials name={a.name} />
                <div className="grow">
                  <div className="list-title">
                    {a.name} {a.id === me.id && <span className="muted">(kamu)</span>}
                  </div>
                  <div className="list-sub">{a.email}</div>
                </div>
                {!a.active && <span className="pill badge-grey">Nonaktif</span>}
                {a.id !== me.id &&
                  (a.active ? (
                    <ConfirmButton label="Deactivate" onConfirm={() => void setActive(a.id, false)} />
                  ) : (
                    <button type="button" className="btn btn-sm" onClick={() => void setActive(a.id, true)}>
                      Activate
                    </button>
                  ))}
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}
