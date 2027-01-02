"use client";

import Link from "next/link";
import { Suspense, useState } from "react";
import { BrandLogo } from "@tapumi-pos/ui";
import { useRouter, useSearchParams } from "next/navigation";

const errors: Record<string, string> = {
  login_failed: "Akun Google ini tidak terdaftar sebagai owner. Pakai email yang didaftarkan tim Tapumi.",
  login_expired: "Waktu masuk habis. Coba lagi.",
  sso_unavailable: "Masuk dengan Google sedang tidak bisa dipakai. Coba lagi sebentar lagi.",
  sso_not_configured: "Masuk dengan Google belum diatur di server ini.",
};

function DevLogin() {
  const router = useRouter();
  const [email, setEmail] = useState("owner@rawabelong.test");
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
    <form onSubmit={submit} className="form">
      <label htmlFor="dev-email" className="login-divider">
        Dev sign-in (hanya development)
      </label>
      <input id="dev-email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
      <button type="submit" className="btn">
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
      <section className="card">
        <BrandLogo height={44} />
        <div>
          <h1 className="sr">Sign in</h1>
          <p className="muted">Masuk ke backoffice Tapumi POS dengan akun Google yang didaftarkan sebagai owner.</p>
        </div>
        {code && (
          <p className="error" role="alert">
            {errors[code] ?? "Gagal masuk. Coba lagi."}
          </p>
        )}
        <a className="btn btn-primary" href="/v1/auth/google/login">
          Sign in with Google
        </a>
        {process.env.NODE_ENV === "development" && <DevLogin />}
        <Link href="/help/" className="small">
          Lihat cara pakai
        </Link>
      </section>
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
