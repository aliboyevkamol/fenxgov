"use client";

import React, { useEffect, useState } from "react";

type HealthData = {
  status?: string;
  service?: string;
  version?: string;
  database?: string;
  authSigning?: string;
  smsProvider?: string;
  privacyMode?: string;
};

const API_BASE = process.env.NEXT_PUBLIC_API_URL || "";

export default function AdminDashboardPage() {
  const [tab, setTab] = useState<"overview" | "users" | "businesses" | "audit">("overview");
  const [health, setHealth] = useState<HealthData | null>(null);
  const [healthError, setHealthError] = useState<string | null>(null);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [authNotice, setAuthNotice] = useState<string | null>(null);

  useEffect(() => {
    if (!API_BASE) {
      setHealthError("NEXT_PUBLIC_API_URL sozlanmagan.");
      return;
    }
    fetch(`${API_BASE}/health`)
      .then((r) => r.json())
      .then((json) => {
        if (json?.success && json?.data) {
          setHealth(json.data as HealthData);
        } else {
          setHealthError("API sog‘lomlik javobi noto‘g‘ri.");
        }
      })
      .catch(() => setHealthError("Backend API bilan aloqa o‘rnatib bo‘lmadi."));
  }, []);

  const handleLoginSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setAuthNotice(
      "Admin kirishi faqat server tomonida tekshirilgan PLATFORM_ADMIN JWT va ulangan PostgreSQL bazasi orqali ishlaydi. Soxta lokal kirish o‘chirilgan."
    );
  };

  return (
    <main className="min-h-screen bg-[#F4F8FF] text-[#101828] p-6 md:p-10 font-sans">
      <header className="flex flex-col md:flex-row md:items-center md:justify-between gap-4 mb-8">
        <div>
          <h1 className="text-2xl font-bold text-[#1456C8]">PulDaftar 2.0 — Platforma Admin Paneli</h1>
          <p className="text-sm text-[#667085]">
            Tizim salomatligi, bizneslar nazorati va o‘zgarmas audit jurnali
          </p>
        </div>
        <div className="flex gap-2">
          <span className="px-3 py-1 rounded-full bg-[#EAF2FF] text-[#2475EA] text-xs font-semibold">
            Server-side RBAC
          </span>
          <span className="px-3 py-1 rounded-full bg-[#ECFDF3] text-[#027A48] text-xs font-semibold">
            Shaxsiy moliya maxfiy
          </span>
        </div>
      </header>

      <nav className="flex flex-wrap gap-2 mb-6">
        {(
          [
            ["overview", "Umumiy holat"],
            ["users", "Foydalanuvchilar"],
            ["businesses", "Bizneslar"],
            ["audit", "Audit jurnali"],
          ] as const
        ).map(([key, label]) => (
          <button
            key={key}
            onClick={() => setTab(key)}
            className={`px-4 py-2 rounded-xl text-sm font-semibold border transition ${
              tab === key
                ? "bg-[#2475EA] text-white border-[#2475EA]"
                : "bg-white text-[#344054] border-[#E1EAF7] hover:bg-[#EAF2FF]"
            }`}
          >
            {label}
          </button>
        ))}
      </nav>

      {tab === "overview" && (
        <section className="grid grid-cols-1 md:grid-cols-4 gap-4 mb-8">
          <div className="bg-white border border-[#E1EAF7] rounded-2xl p-5">
            <p className="text-xs text-[#667085] mb-1">API Holati</p>
            <p className="text-lg font-bold text-[#101828]">
              {health ? `${health.status?.toUpperCase()} (${health.version})` : "Ulanmagan"}
            </p>
            {healthError && <p className="text-xs text-[#D92D20] mt-1">{healthError}</p>}
          </div>
          <div className="bg-white border border-[#E1EAF7] rounded-2xl p-5">
            <p className="text-xs text-[#667085] mb-1">Ma’lumotlar bazasi</p>
            <p className="text-lg font-bold text-[#101828]">{health?.database || "unconfigured"}</p>
          </div>
          <div className="bg-white border border-[#E1EAF7] rounded-2xl p-5">
            <p className="text-xs text-[#667085] mb-1">SMS Provayder</p>
            <p className="text-lg font-bold text-[#101828]">{health?.smsProvider || "unconfigured"}</p>
          </div>
          <div className="bg-white border border-[#E1EAF7] rounded-2xl p-5">
            <p className="text-xs text-[#667085] mb-1">Shaxsiy moliya maxfiyligi</p>
            <p className="text-lg font-bold text-[#027A48]">Himoyalangan</p>
          </div>
        </section>
      )}

      {tab !== "overview" && (
        <section className="bg-white border border-[#E1EAF7] rounded-2xl p-6 mb-8">
          <h2 className="text-lg font-semibold mb-2">Autentifikatsiya talab qilinadi</h2>
          <p className="text-sm text-[#667085] mb-4">
            Ushbu bo‘lim ma’lumotlari faqat tasdiqlangan platforma administratori sessiyasi va ulangan PostgreSQL bazasi mavjud bo‘lganda yuklanadi.
          </p>
          <p className="text-xs text-[#027A48] font-medium">
            Muhim: Shaxsiy moliya yozuvlari (shaxsiy hamyonlar, byudjetlar, jamg‘armalar va shaxsiy xarajatlar) platforma adminlariga hech qachon ko‘rsatilmaydi.
          </p>
        </section>
      )}

      <section className="grid grid-cols-1 md:grid-cols-2 gap-6">
        <form onSubmit={handleLoginSubmit} className="bg-white border border-[#E1EAF7] rounded-2xl p-6 space-y-4">
          <h2 className="text-lg font-semibold">Admin kirish</h2>
          <div>
            <label className="block text-xs font-medium text-[#344054] mb-1">Email</label>
            <input
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="w-full px-3 py-2 rounded-xl border border-[#D0D5DD] text-sm"
              placeholder="admin@puldaftar.uz"
              required
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-[#344054] mb-1">Parol</label>
            <input
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="w-full px-3 py-2 rounded-xl border border-[#D0D5DD] text-sm"
              placeholder="••••••••"
              required
            />
          </div>
          <button
            type="submit"
            className="w-full py-2.5 rounded-xl bg-[#2475EA] text-white font-semibold text-sm hover:bg-[#1456C8]"
          >
            Kirish
          </button>
          {authNotice && (
            <p className="text-xs text-[#B54708] bg-[#FFFAEB] border border-[#FEDF89] rounded-xl p-3">
              {authNotice}
            </p>
          )}
        </form>

        <div className="bg-white border border-[#E1EAF7] rounded-2xl p-6">
          <h2 className="text-lg font-semibold mb-3">Xavfsizlik va maxfiylik chegaralari</h2>
          <ul className="text-sm text-[#667085] space-y-2 list-disc pl-5">
            <li>Ochiq admin ro‘yxatdan o‘tish sahifasi mavjud emas.</li>
            <li>Soxta statistika yoki namuna foydalanuvchilar ko‘rsatilmaydi.</li>
            <li>Barcha admin amallari o‘zgarmas audit jurnaliga yoziladi.</li>
            <li>Shaxsiy moliya ma’lumotlari admin API orqali hech qachon uzatilmaydi.</li>
            <li>Backend manzilini <code>NEXT_PUBLIC_API_URL</code> orqali sozlang.</li>
          </ul>
        </div>
      </section>
    </main>
  );
}
