"use client";

import React, { useCallback, useEffect, useState } from "react";

const API_BASE = (process.env.NEXT_PUBLIC_API_BASE_URL || "http://localhost:8080/api/v1").replace(/\/$/, "");
const PAGE_SIZE = 25;

type TabKey = "overview" | "users" | "businesses" | "branches" | "conflicts" | "audit";

interface AdminSession {
  accessToken: string;
  fullName: string;
  expiresAt: string;
}

interface OverviewData {
  totalUsers: number;
  activeUsers: number;
  totalBusinesses: number;
  activeBusinesses: number;
  totalBranches: number;
  openConflicts: number;
  privacyBoundary: string;
  generatedAt: string;
}

interface UserRow {
  id: string;
  fullName: string;
  phone: string;
  email: string;
  status: string;
  businessCount: number;
  createdAt: string;
}

interface BusinessRow {
  id: string;
  name: string;
  operatingMode: string;
  currency: string;
  status: string;
  branchCount: number;
  createdAt: string;
}

interface BranchRow {
  id: string;
  businessId: string;
  businessName: string;
  name: string;
  address: string;
  isMain: boolean;
  isActive: boolean;
  createdAt: string;
}

interface SyncConflictRow {
  id: string;
  idempotencyKey: string;
  businessId?: string;
  entityType: string;
  entityId: string;
  resolutionStatus: string;
  reason: string;
  createdAt: string;
  resolvedAt?: string;
}

interface AuditRow {
  id: string;
  actorType: string;
  action: string;
  entityType: string;
  entityId: string;
  summary: string;
  ipAddress: string;
  createdAt: string;
}

interface Envelope<T> {
  success: boolean;
  data?: T;
  error?: { code: string; message: string };
}

export default function AdminDashboardPage() {
  // Security: Bearer token is stored strictly in React memory — NEVER in localStorage or sessionStorage.
  const [session, setSession] = useState<AdminSession | null>(null);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [authLoading, setAuthLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [noticeMsg, setNoticeMsg] = useState<string | null>(null);

  const [activeTab, setActiveTab] = useState<TabKey>("overview");
  const [loadingData, setLoadingData] = useState(false);
  const [search, setSearch] = useState("");
  const [conflictStatus, setConflictStatus] = useState("OPEN");
  const [page, setPage] = useState(0);
  const [busyId, setBusyId] = useState<string | null>(null);

  const [overview, setOverview] = useState<OverviewData | null>(null);
  const [users, setUsers] = useState<UserRow[]>([]);
  const [businesses, setBusinesses] = useState<BusinessRow[]>([]);
  const [branches, setBranches] = useState<BranchRow[]>([]);
  const [conflicts, setConflicts] = useState<SyncConflictRow[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditRow[]>([]);

  const apiFetch = useCallback(
    async <T,>(path: string, init: RequestInit = {}): Promise<T> => {
      const headers = new Headers(init.headers);
      headers.set("Content-Type", "application/json");
      if (session?.accessToken) {
        headers.set("Authorization", `Bearer ${session.accessToken}`);
      }
      const res = await fetch(`${API_BASE}${path}`, { ...init, headers, cache: "no-store" });
      const body = (await res.json().catch(() => ({}))) as Envelope<T>;
      if (!res.ok || !body.success || body.data === undefined) {
        if (res.status === 401 && session) {
          setSession(null);
          throw new Error("Sessiya muddati tugadi. Qaytadan kiring.");
        }
        throw new Error(body.error?.message || `So'rov xatosi (${res.status})`);
      }
      return body.data;
    },
    [session]
  );

  const loadTab = useCallback(
    async (tab: TabKey, query: string, pageIndex: number, statusFilter: string) => {
      if (!session) return;
      setLoadingData(true);
      setErrorMsg(null);
      const offset = pageIndex * PAGE_SIZE;
      try {
        const q = encodeURIComponent(query.trim());
        if (tab === "overview") {
          setOverview(await apiFetch<OverviewData>("/admin/overview"));
        } else if (tab === "users") {
          setUsers(await apiFetch<UserRow[]>(`/admin/users?q=${q}&limit=${PAGE_SIZE}&offset=${offset}`));
        } else if (tab === "businesses") {
          setBusinesses(await apiFetch<BusinessRow[]>(`/admin/businesses?q=${q}&limit=${PAGE_SIZE}&offset=${offset}`));
        } else if (tab === "branches") {
          setBranches(await apiFetch<BranchRow[]>(`/admin/branches?q=${q}&limit=${PAGE_SIZE}&offset=${offset}`));
        } else if (tab === "conflicts") {
          const st = encodeURIComponent(statusFilter);
          setConflicts(
            await apiFetch<SyncConflictRow[]>(
              `/admin/sync-conflicts?status=${st}&limit=${PAGE_SIZE}&offset=${offset}`
            )
          );
        } else {
          setAuditLogs(
            await apiFetch<AuditRow[]>(`/admin/audit-logs?action=${q}&limit=${PAGE_SIZE}&offset=${offset}`)
          );
        }
      } catch (err) {
        setErrorMsg(err instanceof Error ? err.message : "Ma'lumot yuklab bo'lmadi");
      } finally {
        setLoadingData(false);
      }
    },
    [apiFetch, session]
  );

  useEffect(() => {
    if (session) {
      void loadTab(activeTab, search, page, conflictStatus);
    }
  }, [session, activeTab, page, conflictStatus]); // eslint-disable-line react-hooks/exhaustive-deps

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthLoading(true);
    setErrorMsg(null);
    setNoticeMsg(null);
    try {
      const res = await fetch(`${API_BASE}/admin/auth/login`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: email.trim(), password }),
      });
      const body = (await res.json().catch(() => ({}))) as Envelope<AdminSession>;
      if (!res.ok || !body.success || !body.data) {
        throw new Error(body.error?.message || "Kirish rad etildi");
      }
      setSession(body.data);
      setPassword("");
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : "Serverga ulanib bo'lmadi");
    } finally {
      setAuthLoading(false);
    }
  };

  const handleLogout = async () => {
    if (session) {
      try {
        await apiFetch<{ loggedOut: boolean }>("/admin/auth/logout", { method: "POST" });
      } catch {
        // Session cleared client-side regardless of network failure
      }
    }
    setSession(null);
    setOverview(null);
    setUsers([]);
    setBusinesses([]);
    setBranches([]);
    setConflicts([]);
    setAuditLogs([]);
    setNoticeMsg(null);
    setErrorMsg(null);
  };

  const handleToggleUserStatus = async (user: UserRow) => {
    const nextStatus = user.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE";
    setBusyId(user.id);
    setErrorMsg(null);
    setNoticeMsg(null);
    try {
      await apiFetch<{ updated: boolean }>(`/admin/users/${encodeURIComponent(user.id)}/status`, {
        method: "PATCH",
        body: JSON.stringify({ status: nextStatus }),
      });
      setNoticeMsg(`${user.fullName} holati ${nextStatus} ga o'zgartirildi.`);
      await loadTab("users", search, page, conflictStatus);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : "Holatni o'zgartirib bo'lmadi");
    } finally {
      setBusyId(null);
    }
  };

  const handleResolveConflict = async (
    conflict: SyncConflictRow,
    resolution: "KEEP_SERVER" | "KEEP_CLIENT" | "MERGED"
  ) => {
    setBusyId(conflict.id);
    setErrorMsg(null);
    setNoticeMsg(null);
    try {
      await apiFetch<{ resolved: boolean }>(
        `/admin/sync-conflicts/${encodeURIComponent(conflict.id)}/resolve`,
        {
          method: "POST",
          body: JSON.stringify({ resolution }),
        }
      );
      setNoticeMsg(`Ziddiyat #${conflict.id.slice(0, 8)} (${resolution}) sifatida yopildi.`);
      await loadTab("conflicts", search, page, conflictStatus);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : "Ziddiyatni hal qilib bo'lmadi");
    } finally {
      setBusyId(null);
    }
  };

  const currentRowCount =
    activeTab === "users"
      ? users.length
      : activeTab === "businesses"
      ? businesses.length
      : activeTab === "branches"
      ? branches.length
      : activeTab === "conflicts"
      ? conflicts.length
      : activeTab === "audit"
      ? auditLogs.length
      : 0;

  if (!session) {
    return (
      <main className="mx-auto flex min-h-screen max-w-md flex-col justify-center bg-[#F4F8FF] px-6 py-12">
        <div className="rounded-2xl border border-blue-100 bg-white p-8 shadow-sm">
          <div className="mb-6">
            <span className="inline-flex rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-[#1456C8]">
              PulDaftar 2.0 • Admin
            </span>
            <h1 className="mt-3 text-2xl font-bold tracking-tight text-slate-900">Administrator kirishi</h1>
            <p className="mt-1 text-sm text-slate-600">
              Faqat platforma boshqaruvi uchun. Foydalanuvchilarning shaxsiy moliya balansi va xarajatlari bu panelga chiqarilmaydi.
            </p>
          </div>

          {errorMsg && (
            <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
              {errorMsg}
            </div>
          )}

          <form onSubmit={handleLogin} className="space-y-4">
            <div>
              <label className="mb-1 block text-sm font-medium text-slate-700" htmlFor="admin-email">
                Email
              </label>
              <input
                id="admin-email"
                type="email"
                required
                autoComplete="username"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="admin@puldaftar.uz"
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2.5 text-sm outline-none focus:border-[#2475EA] focus:ring-2 focus:ring-blue-100"
              />
            </div>

            <div>
              <label className="mb-1 block text-sm font-medium text-slate-700" htmlFor="admin-password">
                Parol
              </label>
              <input
                id="admin-password"
                type="password"
                required
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2.5 text-sm outline-none focus:border-[#2475EA] focus:ring-2 focus:ring-blue-100"
              />
            </div>

            <button
              type="submit"
              disabled={authLoading}
              className="w-full rounded-xl bg-[#2475EA] px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-[#1456C8] disabled:opacity-60"
            >
              {authLoading ? "Tekshirilmoqda..." : "Tizimga kirish"}
            </button>
          </form>

          <p className="mt-5 text-xs text-slate-500">
            API manzili: <code className="rounded bg-slate-100 px-1.5 py-0.5">{API_BASE}</code>
          </p>
        </div>
      </main>
    );
  }

  return (
    <div className="min-h-screen bg-[#F4F8FF]">
      <header className="border-b border-blue-100 bg-white">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-6 py-4">
          <div>
            <h1 className="text-lg font-bold text-slate-900">PulDaftar 2.0 Admin Paneli</h1>
            <p className="text-xs font-medium text-[#1456C8]">
              Maxfiylik chegarasi: shaxsiy hamyonlar, balanslar va tranzaksiyalar SQL va API darajasida bloklangan
            </p>
          </div>
          <div className="flex items-center gap-3">
            <span className="text-sm text-slate-600">{session.fullName}</span>
            <button
              type="button"
              onClick={handleLogout}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100"
            >
              Chiqish
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-6">
        <nav className="mb-6 flex flex-wrap gap-2">
          {(
            [
              ["overview", "Umumiy ko'rsatkichlar"],
              ["users", "Foydalanuvchilar"],
              ["businesses", "Bizneslar"],
              ["branches", "Filiallar"],
              ["conflicts", "Sinxron ziddiyatlari"],
              ["audit", "Audit jurnali"],
            ] as [TabKey, string][]
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => {
                setActiveTab(key);
                setPage(0);
                setNoticeMsg(null);
              }}
              className={`rounded-xl px-4 py-2 text-sm font-medium transition ${
                activeTab === key
                  ? "bg-[#2475EA] text-white shadow-sm"
                  : "border border-blue-100 bg-white text-slate-700 hover:bg-blue-50"
              }`}
            >
              {label}
            </button>
          ))}
        </nav>

        {errorMsg && (
          <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
            <strong>Xatolik:</strong> {errorMsg}
          </div>
        )}

        {noticeMsg && (
          <div className="mb-4 rounded-xl border border-blue-200 bg-blue-50 px-4 py-3 text-sm text-[#1456C8]">
            {noticeMsg}
          </div>
        )}

        {activeTab !== "overview" && (
          <form
            className="mb-4 flex flex-wrap items-center gap-2"
            onSubmit={(e) => {
              e.preventDefault();
              setPage(0);
              void loadTab(activeTab, search, 0, conflictStatus);
            }}
          >
            {activeTab === "conflicts" ? (
              <select
                value={conflictStatus}
                onChange={(e) => {
                  setConflictStatus(e.target.value);
                  setPage(0);
                }}
                className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm outline-none focus:border-[#2475EA]"
              >
                <option value="OPEN">Ochiq (OPEN)</option>
                <option value="KEEP_SERVER">Server saqlangan</option>
                <option value="KEEP_CLIENT">Mijoz saqlangan</option>
                <option value="MERGED">Birlashtirilgan</option>
                <option value="">Barchasi</option>
              </select>
            ) : (
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Qidirish..."
                className="w-full max-w-sm rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm outline-none focus:border-[#2475EA]"
              />
            )}
            <button
              type="submit"
              className="rounded-xl bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-800"
            >
              Yangilash
            </button>
          </form>
        )}

        {loadingData ? (
          <div className="rounded-2xl border border-blue-100 bg-white p-8 text-center text-sm text-slate-500">
            Yuklanmoqda...
          </div>
        ) : activeTab === "overview" && overview ? (
          <div className="space-y-4">
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <MetricCard label="Jami foydalanuvchilar" value={overview.totalUsers} />
              <MetricCard label="Faol foydalanuvchilar" value={overview.activeUsers} />
              <MetricCard label="Jami bizneslar" value={overview.totalBusinesses} />
              <MetricCard label="Faol bizneslar" value={overview.activeBusinesses} />
              <MetricCard label="Jami filiallar" value={overview.totalBranches} />
              <MetricCard label="Ochiq sinxronlash ziddiyatlari" value={overview.openConflicts} />
            </div>
            <p className="text-xs text-slate-500">
              Chegara: <code>{overview.privacyBoundary}</code> · Yangilangan: {overview.generatedAt}
            </p>
          </div>
        ) : activeTab === "users" ? (
          <DataTable headers={["Ism", "Aloqa", "Bizneslar", "Holat", "Amal"]}>
            {users.map((u) => (
              <tr key={u.id} className="border-t border-slate-100">
                <td className="px-4 py-3 font-medium text-slate-900">{u.fullName}</td>
                <td className="px-4 py-3 text-slate-600">{u.phone || u.email || "—"}</td>
                <td className="px-4 py-3 text-slate-600">{u.businessCount}</td>
                <td className="px-4 py-3">
                  <StatusBadge status={u.status} />
                </td>
                <td className="px-4 py-3">
                  <button
                    type="button"
                    disabled={busyId === u.id}
                    onClick={() => void handleToggleUserStatus(u)}
                    className="rounded-lg border border-slate-300 px-3 py-1 text-xs font-medium text-slate-700 hover:bg-slate-100 disabled:opacity-50"
                  >
                    {u.status === "ACTIVE" ? "Bloklash" : "Faollashtirish"}
                  </button>
                </td>
              </tr>
            ))}
            {users.length === 0 && <EmptyRow colSpan={5} text="Foydalanuvchilar topilmadi" />}
          </DataTable>
        ) : activeTab === "businesses" ? (
          <DataTable headers={["Biznes nomi", "Ish rejimi", "Valyuta", "Filiallar", "Holat"]}>
            {businesses.map((b) => (
              <tr key={b.id} className="border-t border-slate-100">
                <td className="px-4 py-3 font-medium text-slate-900">{b.name}</td>
                <td className="px-4 py-3 text-slate-600">{b.operatingMode}</td>
                <td className="px-4 py-3 text-slate-600">{b.currency}</td>
                <td className="px-4 py-3 text-slate-600">{b.branchCount}</td>
                <td className="px-4 py-3">
                  <StatusBadge status={b.status} />
                </td>
              </tr>
            ))}
            {businesses.length === 0 && <EmptyRow colSpan={5} text="Bizneslar topilmadi" />}
          </DataTable>
        ) : activeTab === "branches" ? (
          <DataTable headers={["Filial", "Biznes", "Manzil", "Asosiy", "Holat"]}>
            {branches.map((br) => (
              <tr key={br.id} className="border-t border-slate-100">
                <td className="px-4 py-3 font-medium text-slate-900">{br.name}</td>
                <td className="px-4 py-3 text-slate-600">{br.businessName}</td>
                <td className="px-4 py-3 text-slate-600">{br.address || "—"}</td>
                <td className="px-4 py-3 text-slate-600">{br.isMain ? "Ha" : "Yo'q"}</td>
                <td className="px-4 py-3">
                  <StatusBadge status={br.isActive ? "ACTIVE" : "SUSPENDED"} />
                </td>
              </tr>
            ))}
            {branches.length === 0 && <EmptyRow colSpan={5} text="Filiallar topilmadi" />}
          </DataTable>
        ) : activeTab === "conflicts" ? (
          <DataTable headers={["Obyekt", "Biznes ID", "Sabab", "Holat", "Amal"]}>
            {conflicts.map((c) => (
              <tr key={c.id} className="border-t border-slate-100">
                <td className="px-4 py-3">
                  <div className="font-mono text-xs font-semibold text-slate-900">{c.entityType}</div>
                  <div className="font-mono text-[11px] text-slate-500">{c.entityId}</div>
                </td>
                <td className="px-4 py-3 font-mono text-xs text-slate-600">{c.businessId || "—"}</td>
                <td className="px-4 py-3 text-xs text-slate-600">{c.reason || "Versiya ziddiyati"}</td>
                <td className="px-4 py-3">
                  <ConflictBadge status={c.resolutionStatus} />
                </td>
                <td className="px-4 py-3">
                  {c.resolutionStatus === "OPEN" ? (
                    <div className="flex flex-wrap gap-1.5">
                      <button
                        type="button"
                        disabled={busyId === c.id}
                        onClick={() => void handleResolveConflict(c, "KEEP_SERVER")}
                        className="rounded-lg border border-blue-200 bg-blue-50 px-2.5 py-1 text-xs font-medium text-[#1456C8] hover:bg-blue-100 disabled:opacity-50"
                      >
                        Server
                      </button>
                      <button
                        type="button"
                        disabled={busyId === c.id}
                        onClick={() => void handleResolveConflict(c, "KEEP_CLIENT")}
                        className="rounded-lg border border-slate-300 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-100 disabled:opacity-50"
                      >
                        Mijoz
                      </button>
                      <button
                        type="button"
                        disabled={busyId === c.id}
                        onClick={() => void handleResolveConflict(c, "MERGED")}
                        className="rounded-lg border border-emerald-200 bg-emerald-50 px-2.5 py-1 text-xs font-medium text-emerald-700 hover:bg-emerald-100 disabled:opacity-50"
                      >
                        Birlashtirish
                      </button>
                    </div>
                  ) : (
                    <span className="text-xs text-slate-400">Yopilgan</span>
                  )}
                </td>
              </tr>
            ))}
            {conflicts.length === 0 && (
              <EmptyRow colSpan={5} text="Ushbu holat bo'yicha biznes sinxron ziddiyatlari yo'q" />
            )}
          </DataTable>
        ) : (
          <DataTable headers={["Amal", "Aktyor", "Obyekt", "Tavsif", "IP"]}>
            {auditLogs.map((a) => (
              <tr key={a.id} className="border-t border-slate-100">
                <td className="px-4 py-3 font-mono text-xs text-slate-900">{a.action}</td>
                <td className="px-4 py-3 text-slate-600">{a.actorType}</td>
                <td className="px-4 py-3 text-slate-600">{a.entityType}</td>
                <td className="px-4 py-3 text-slate-600">{a.summary}</td>
                <td className="px-4 py-3 text-xs text-slate-500">{a.ipAddress || "—"}</td>
              </tr>
            ))}
            {auditLogs.length === 0 && <EmptyRow colSpan={5} text="Audit yozuvlari topilmadi" />}
          </DataTable>
        )}

        {activeTab !== "overview" && !loadingData && (
          <div className="mt-4 flex items-center justify-between text-sm text-slate-600">
            <span>Sahifa {page + 1}</span>
            <div className="flex gap-2">
              <button
                type="button"
                disabled={page === 0}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium hover:bg-slate-100 disabled:opacity-40"
              >
                Oldingi
              </button>
              <button
                type="button"
                disabled={currentRowCount < PAGE_SIZE}
                onClick={() => setPage((p) => p + 1)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium hover:bg-slate-100 disabled:opacity-40"
              >
                Keyingi
              </button>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}

function MetricCard({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-2xl border border-blue-100 bg-white p-5 shadow-sm">
      <p className="text-xs font-medium text-slate-500">{label}</p>
      <p className="mt-2 text-3xl font-bold text-slate-900">{value}</p>
    </div>
  );
}

function StatusBadge({ status }: { status: string }) {
  const active = status === "ACTIVE";
  return (
    <span
      className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold ${
        active ? "bg-emerald-50 text-emerald-700" : "bg-rose-50 text-rose-700"
      }`}
    >
      {active ? "Faol" : "To'xtatilgan"}
    </span>
  );
}

function ConflictBadge({ status }: { status: string }) {
  const open = status === "OPEN";
  return (
    <span
      className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold ${
        open ? "bg-amber-50 text-amber-700" : "bg-blue-50 text-[#1456C8]"
      }`}
    >
      {status}
    </span>
  );
}

function EmptyRow({ colSpan, text }: { colSpan: number; text: string }) {
  return (
    <tr>
      <td colSpan={colSpan} className="px-4 py-8 text-center text-sm text-slate-500">
        {text}
      </td>
    </tr>
  );
}

function DataTable({ headers, children }: { headers: string[]; children: React.ReactNode }) {
  return (
    <div className="overflow-x-auto rounded-2xl border border-blue-100 bg-white shadow-sm">
      <table className="w-full text-left text-sm">
        <thead className="bg-blue-50/50 text-xs font-semibold uppercase text-slate-600">
          <tr>
            {headers.map((h) => (
              <th key={h} className="px-4 py-3">
                {h}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  );
}
