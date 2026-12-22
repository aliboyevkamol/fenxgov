import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "PulDaftar 2.0 — Platforma Admin Paneli",
  description: "Bizneslar, foydalanuvchilar va audit jurnallarini xavfsiz boshqarish paneli. Shaxsiy moliya ma'lumotlari mutlaqo yashirin.",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="uz">
      <body className="min-h-screen bg-slate-50 text-slate-900 antialiased">{children}</body>
    </html>
  );
}
