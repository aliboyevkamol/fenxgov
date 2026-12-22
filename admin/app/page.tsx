import React from "react";

export default function AdminDashboardPage() {
  return (
    <main className="min-h-screen bg-[#F4F8FF] text-[#101828] p-8 font-sans">
      <header className="flex items-center justify-between mb-8">
        <div>
          <h1 className="text-2xl font-bold text-[#1456C8]">PulDaftar 2.0 — Admin Panel</h1>
          <p className="text-sm text-[#667085]">Tizim boshqaruvi, foydalanuvchilar va audit jurnali</p>
        </div>
        <span className="px-3 py-1 rounded-full bg-[#EAF2FF] text-[#2475EA] text-xs font-semibold">
          Server-side RBAC
        </span>
      </header>

      <section className="grid grid-cols-1 md:grid-cols-4 gap-4 mb-8">
        {["Ro‘yxatdan o‘tganlar", "Faol bizneslar", "Filiallar", "API Holati"].map((label) => (
          <div key={label} className="bg-white border border-[#E1EAF7] rounded-2xl p-5">
            <p className="text-xs text-[#667085] mb-2">{label}</p>
            <p className="text-xl font-bold text-[#101828]">API ulanishi kutilmoqda</p>
          </div>
        ))}
      </section>

      <section className="bg-white border border-[#E1EAF7] rounded-2xl p-6">
        <h2 className="text-lg font-semibold mb-2">Xavfsizlik qoidalari</h2>
        <ul className="text-sm text-[#667085] space-y-1 list-disc pl-5">
          <li>Ochiq admin ro‘yxatdan o‘tish sahifasi mavjud emas.</li>
          <li>Barcha admin amallari o‘zgarmas audit jurnaliga yoziladi.</li>
          <li>Ma’lumotlar bazasi parollari brauzerga hech qachon uzatilmaydi.</li>
          <li>Backend manzilini <code>NEXT_PUBLIC_API_URL</code> orqali sozlang.</li>
        </ul>
      </section>
    </main>
  );
}
