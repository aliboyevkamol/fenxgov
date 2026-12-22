# PulDaftar 2.0 — ROLE & PERMISSION MATRIX

All permissions are defined in `PermissionCatalog.kt` with friendly Uzbek titles, descriptions, and grouping. Raw codes are NEVER shown to ordinary users.

| Group | Uzbek Label | Owner | Admin | Manager | Accountant | Cashier | Seller | Warehouse | Custom Default |
|---|---|---|---|---|---|---|---|---|---|
| Boshqaruv | Boshqaruv paneli, xulosa, faoliyat | Full | Full | Full | View | Dashboard | Dashboard | Dashboard | None (opt-in) |
| Savdo va Kassa | Sotuvlar, chek, chegirma, qaytarish | Full | Full | Full | View | Create/View | Create/View | - | None |
| Mahsulot va Ombor | Tovarlar, kirim, chiqim, FEFO | Full | Full | Full | - | View | View | Full | None |
| Xaridlar | Xarid yaratish, ta’minotchi to‘lovi | Full | Full | Full | View | - | - | Create/View | None |
| Moliya | Kirim, chiqim, hamyon, o‘tkazma | Full | Full | View/Create | Full | - | - | - | None |
| Mijoz va Ta’minotchi | Kontaktlar CRUD | Full | Full | Full | View | View/Create | View/Create | Suppliers | None |
| Qarzlar | Olinadigan/beriladigan, to‘lovlar | Full | Full | Full | Full | View/Repay | View | - | None |
| Xodimlar | Ro‘yxat, taklif, tahrir, rol | Full | Full | View | - | - | - | - | None |
| Rollar va Ruxsatlar | Rol yaratish, tahrirlash | Full | View | - | - | - | - | - | None |
| Filiallar | Filial ko‘rish, yaratish, sozlash | Full | Full | View/Switch | View | Assigned only | Assigned only | Assigned only | Assigned only |
| Hisobotlar | Moliya, savdo, P&L, eksport | Full | Full | View | Full/Export | Own shift | - | - | None |
| Sozlamalar | Biznes profili, audit jurnali | Full | Manage | - | - | - | - | - | None |

**Security Rules:**
- Business employees NEVER receive access to the owner's Personal Finance (`scope = "PERSONAL"`).
- Branch-scoped roles (`ASSIGNED` / `SINGLE`) cannot query another branch's records on the backend.
- Custom roles start empty (least-privilege principle).
