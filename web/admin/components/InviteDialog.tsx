"use client";

import { useState } from "react";
import type { components } from "@tapumi-pos/api-client";
import { Dialog } from "@tapumi-pos/ui";
import { Icon } from "@tapumi-pos/ui/Icon";
import { useSession } from "@/lib/session";

// The admin sends this text themselves; the platform never messages owners.
export function InviteDialog({ merchant: m, onClose }: { merchant: components["schemas"]["AdminMerchant"]; onClose: () => void }) {
  const { backofficeUrl } = useSession();
  const [copied, setCopied] = useState(false);
  const text = `Halo ${m.owner.name}, akun kasir untuk ${m.name} sudah siap.

1. Buka ${backofficeUrl}
2. Pilih Sign in with Google dan masuk dengan ${m.owner.email}
3. Isi menu, tambah kasir, lalu pasang tablet di Cashiers & Devices

Kalau ada kendala, balas pesan ini.`;

  return (
    <Dialog title={`Invite ${m.owner.name}`} onClose={onClose}>
      <div className="form">
        <p className="muted">Kirim pesan ini ke owner. Sistem tidak mengirimnya otomatis.</p>
        <textarea readOnly rows={9} aria-label="Pesan undangan" value={text} />
        <div className="actions">
          <button
            type="button"
            className="btn btn-primary"
            onClick={() =>
              navigator.clipboard.writeText(text).then(
                () => setCopied(true),
                () => setCopied(false),
              )
            }
          >
            <Icon name="copy" size={18} /> {copied ? "Copied" : "Copy message"}
          </button>
          {m.owner.phone && (
            <a className="btn" href={`https://wa.me/${m.owner.phone.slice(1)}`} target="_blank" rel="noopener noreferrer">
              Open WhatsApp
            </a>
          )}
        </div>
      </div>
    </Dialog>
  );
}
