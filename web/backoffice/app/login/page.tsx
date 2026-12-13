"use client";

import { Suspense, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";

const errors: Record<string, string> = {
  login_failed: "Akun Google ini tidak terdaftar sebagai owner. Pakai email yang didaftarkan tim Tapumi.",
  login_expired: "Waktu masuk habis. Coba lagi.",
  sso_unavailable: "Masuk dengan Google sedang tidak bisa dipakai. Coba lagi sebentar lagi.",
  sso_not_configured: "Masuk dengan Google belum diatur di server ini.",
};

function DevLogin() {
  const router = useRouter();
  const [email, setEmail] = useState("owner@kopisenja.test");
  const [error, setError] = useState("");

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    // dev-login sits outside the OpenAPI contract because it only sets a cookie
    const res = await fetch("/v1/auth/dev-login", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email }),
    });
    if (res.ok) router.replace("/");
    else setError("Email ini tidak terdaftar sebagai owner.");
  }

  return (
    <form onSubmit={submit} className="dev-login">
      <label htmlFor="dev-email">Dev sign-in (hanya development)</label>
      <input id="dev-email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
      <button type="submit" className="secondary">
        Sign in
      </button>
      {error && <p className="error">{error}</p>}
    </form>
  );
}

function Login() {
  const code = useSearchParams().get("error");
  return (
    <main className="login">
      <h1>Sign in</h1>
      <p className="muted">Masuk ke backoffice Tapumi POS dengan akun Google yang didaftarkan sebagai owner.</p>
      {code && <p className="error">{errors[code] ?? "Gagal masuk. Coba lagi."}</p>}
      <a className="button" href="/v1/auth/google/login">
        Sign in with Google
      </a>
      {process.env.NODE_ENV === "development" && <DevLogin />}
    </main>
  );
}

export default function LoginPage() {
  return (
    <Suspense>
      <Login />
    </Suspense>
  );
}
