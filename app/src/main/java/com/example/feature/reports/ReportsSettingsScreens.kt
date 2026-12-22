package com.example.feature.reports

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.common.AppLanguage
import com.example.core.common.DateFormatter
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.*
import com.example.feature.personalfinance.DetailRow
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// ==================== SECTION 11 — REPORTS & ANALYTICS (9 SCREENS) ====================

// 89. Reports Dashboard
@Composable
fun ReportsDashboardScreen(state: AppUiState, onBack: (() -> Unit)?, onNavigate: (String) -> Unit) {
    val reports = listOf(
        Triple("Moliyaviy hisobot", "Umumiy balans va oqim", Routes.REPORT_FINANCIAL to Icons.Outlined.AccountBalance),
        Triple("Savdo hisoboti", "${state.sales.size} ta chek", Routes.REPORT_SALES to Icons.Outlined.PointOfSale),
        Triple("Mahsulotlar samaradorligi", "${state.products.size} xil tovar", Routes.REPORT_PRODUCTS to Icons.Outlined.Inventory2),
        Triple("Foyda va zarar (P&L)", "Yalpi va sof natija", Routes.REPORT_PNL to Icons.Outlined.TrendingUp),
        Triple("Xarajatlar hisoboti", "Kategoriyalar bo‘yicha", Routes.REPORT_EXPENSE to Icons.Outlined.Receipt),
        Triple("Qarzlar hisoboti", "Olinadigan va beriladigan", Routes.REPORT_DEBT to Icons.Outlined.RequestQuote),
        Triple("Filiallar kesimi", "${state.branches.size} ta filial", Routes.REPORT_BRANCH to Icons.Outlined.Store),
        Triple("Eksport va ulashish", "CSV / Matnli hisobot", Routes.REPORT_EXPORT to Icons.Outlined.IosShare)
    )
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Hisobotlar va tahlil", state.activeBusiness?.name, onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(reports) { (title, sub, ri) ->
                PulDaftarCard(onClick = { onNavigate(ri.first) }, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(ri.second, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(26.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, color = MainText)
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SecondaryText)
                    }
                }
            }
        }
    }
}

// 90. Financial Report
@Composable
fun FinancialReportScreen(state: AppUiState, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Moliyaviy hisobot", "Haqiqiy ledger yozuvlari", onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                DetailRow("Shaxsiy balans", MoneyFormatter.format(state.personalTotalBalance))
                DetailRow("Biznes kassa balansi", MoneyFormatter.format(state.businessCashBalance))
                DetailRow("Jami biznes kirim", MoneyFormatter.format(state.businessTotalIncome))
                DetailRow("Jami biznes chiqim", MoneyFormatter.format(state.businessTotalExpense))
                DetailRow("Olinadigan qarzlar", MoneyFormatter.format(state.totalReceivables))
                DetailRow("Beriladigan qarzlar", MoneyFormatter.format(state.totalPayables))
            }
        }
    }
}

// 91. Sales Report
@Composable
fun SalesReportScreen(state: AppUiState, onBack: () -> Unit) {
    val completed = state.sales.filter { it.status == "COMPLETED" }
    val refunded = state.sales.filter { it.status == "REFUNDED" }
    val dayBars = (4 downTo 0).map { d ->
        val start = DateFormatter.startOfDaysAgo(d)
        val end = start + 86_400_000L
        ChartBarEntry(
            DateFormatter.formatShortDate(start).take(5),
            completed.filter { it.createdAt in start until end }.sumOf { it.totalAmount }
        )
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Savdo hisoboti", "${completed.size} ta muvaffaqiyatli", onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                DualBarChart(dayBars, primaryLabel = "Savdo")
            }
            PulDaftarCard {
                DetailRow("Jami savdo", MoneyFormatter.format(state.totalSalesAmount))
                DetailRow("Cheklar soni", "${completed.size}")
                DetailRow("Qaytarilganlar", "${refunded.size}")
                DetailRow("O‘rtacha chek", MoneyFormatter.format(if (completed.isNotEmpty()) state.totalSalesAmount / completed.size else 0L))
            }
        }
    }
}

// 92. Product Performance Report
@Composable
fun ProductPerformanceReportScreen(state: AppUiState, onBack: () -> Unit) {
    val byProduct = state.saleItems.groupBy { it.productName }
        .mapValues { e -> e.value.sumOf { it.quantity } to e.value.sumOf { it.lineTotal } }
        .entries.sortedByDescending { it.value.second }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Mahsulotlar samaradorligi", "Sotilgan hajm bo‘yicha", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (byProduct.isEmpty()) {
                item { EmptyStateView("Savdo ma’lumoti yo‘q", "Savdolar amalga oshirilgach statistika paydo bo‘ladi") }
            } else {
                items(byProduct) { (name, pair) ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, style = MaterialTheme.typography.titleSmall)
                            Text(MoneyFormatter.format(pair.second), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                        }
                        Text("Sotildi: ${pair.first} dona", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
            }
        }
    }
}

// 93. Profit and Loss (P&L)
@Composable
fun PnlReportScreen(state: AppUiState, onBack: () -> Unit) {
    val opEx = state.businessTransactions.filter { it.type == "EXPENSE" && it.refType != "PURCHASE" }.sumOf { it.amount }
    val net = state.grossProfit - opEx
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Foyda va zarar (P&L)", "Hisoblangan ko‘rsatkichlar", onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                DetailRow("Savdo tushumi", MoneyFormatter.format(state.totalSalesAmount))
                DetailRow("Tannarx (COGS)", MoneyFormatter.format(state.totalCogs))
                DetailRow("Yalpi foyda", MoneyFormatter.format(state.grossProfit))
                DetailRow("Operatsion xarajatlar", MoneyFormatter.format(opEx))
                Spacer(Modifier.height(8.dp))
                Text(
                    "Sof natija: ${MoneyFormatter.format(net, showSign = true)}",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (net >= 0) SuccessGreen else ErrorRed
                )
                Spacer(Modifier.height(6.dp))
                Text("Bu natija kiritilgan narx va xarajatlarga asoslanadi, rasmiy soliq hisoboti o‘rnini bosmaydi.", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
            }
        }
    }
}

// 94. Expense Report
@Composable
fun ExpenseReportScreen(state: AppUiState, onBack: () -> Unit) {
    val cats = state.businessTransactions.filter { it.type == "EXPENSE" }
        .groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }
    val slices = cats.mapIndexed { i, e -> DonutSlice(e.key, e.value, ChartPalette[i % ChartPalette.size]) }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xarajatlar hisoboti", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard { CategoryDonutChart(slices, MoneyFormatter.formatCompact(state.businessTotalExpense)) }
            PulDaftarCard {
                cats.forEach { (cat, sum) -> DetailRow(cat, MoneyFormatter.format(sum)) }
            }
        }
    }
}

// 95. Debt Report
@Composable
fun DebtReportScreen(state: AppUiState, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Qarzlar hisoboti", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricKpiCard("Olinadigan", MoneyFormatter.formatCompact(state.totalReceivables), Icons.Outlined.CallReceived, SuccessGreen, SuccessSoft, modifier = Modifier.weight(1f))
                MetricKpiCard("Beriladigan", MoneyFormatter.formatCompact(state.totalPayables), Icons.Outlined.CallMade, ErrorRed, ErrorSoft, modifier = Modifier.weight(1f))
            }
            PulDaftarCard {
                state.debts.forEach { d ->
                    DetailRow("${d.partyName} (${d.debtType.take(3)})", MoneyFormatter.format(state.debtRemaining(d)))
                }
            }
        }
    }
}

// 96. Branch Performance Report
@Composable
fun BranchPerformanceReportScreen(state: AppUiState, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Filiallar samaradorligi", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.branches) { b ->
                val brSales = state.sales.filter { it.branchId == b.id && it.status == "COMPLETED" }.sumOf { it.totalAmount }
                val brExp = state.businessTransactions.filter { it.branchId == b.id && it.type == "EXPENSE" }.sumOf { it.amount }
                PulDaftarCard {
                    Text(b.name, style = MaterialTheme.typography.titleMedium)
                    DetailRow("Savdo", MoneyFormatter.format(brSales))
                    DetailRow("Xarajatlar", MoneyFormatter.format(brExp))
                }
            }
        }
    }
}

// 97. Report Export and Sharing
@Composable
fun ReportExportScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val csv = remember(state.transactions) { vm.repo.buildTransactionsCsv(state.transactions) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Hisobot eksporti", "CSV va ulashish", onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                Text("Tayyor CSV ma’lumot", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("${state.transactions.size} ta moliyaviy amal qatori tayyorlandi.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("CSV ulashish / saqlash", icon = Icons.Outlined.Share, onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_SUBJECT, "PulDaftar Hisobot")
                        putExtra(Intent.EXTRA_TEXT, csv)
                    }
                    context.startActivity(Intent.createChooser(intent, "Hisobotni ulashish"))
                })
            }
        }
    }
}

// ==================== SECTION 12 — PROFILE & GENERAL SETTINGS (10 SCREENS) ====================

// 98. User Profile
@Composable
fun ProfileScreen(state: AppUiState, vm: MainViewModel, onBack: (() -> Unit)?, onNavigate: (String) -> Unit, onLoggedOut: () -> Unit) {
    val menu = listOf(
        Triple("Shaxsiy ma’lumotlar", Icons.Outlined.Person, Routes.PERSONAL_INFO),
        Triple("Xavfsizlik va parol", Icons.Outlined.Security, Routes.SECURITY_SETTINGS),
        Triple("Til sozlamalari (${state.prefs.language.nativeName})", Icons.Outlined.Language, Routes.LANGUAGE_SETTINGS),
        Triple("Bildirishnomalar", Icons.Outlined.Notifications, Routes.NOTIF_SETTINGS),
        Triple("Zaxira va sinxronizatsiya", Icons.Outlined.CloudSync, Routes.BACKUP_RESTORE),
        Triple("Ma’lumotlarni boshqarish", Icons.Outlined.Storage, Routes.DATA_MANAGE),
        Triple("Ilova sozlamalari", Icons.Outlined.Tune, Routes.APP_PREFS),
        Triple("Yordam va qo‘llab-quvvatlash", Icons.Outlined.HelpOutline, Routes.HELP_SUPPORT),
        Triple("PulDaftar haqida", Icons.Outlined.Info, Routes.ABOUT)
    )
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Profil va sozlamalar", state.currentUser?.phone?.ifBlank { state.currentUser?.email }, onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PulDaftarCard {
                    Text(state.currentUser?.fullName ?: "Foydalanuvchi", style = MaterialTheme.typography.headlineMedium)
                    Text(state.activeBusiness?.name ?: "", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
            }
            items(menu) { (label, icon, route) ->
                PulDaftarCard(onClick = { onNavigate(route) }, contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(icon, contentDescription = null, tint = PrimaryBlue)
                        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SecondaryText)
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { vm.logout(); onLoggedOut() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
                ) {
                    Icon(Icons.Outlined.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Chiqish")
                }
            }
        }
    }
}

// 99. Personal Information
@Composable
fun PersonalInfoScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val u = state.currentUser
    var name by remember(u) { mutableStateOf(u?.fullName ?: "") }
    var phone by remember(u) { mutableStateOf(u?.phone ?: "") }
    var email by remember(u) { mutableStateOf(u?.email ?: "") }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Shaxsiy ma’lumotlar", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp)) {
            PulDaftarCard {
                PulDaftarTextField(name, { name = it }, "Ism va familiya")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(email, { email = it }, "Email")
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Saqlash", onClick = {
                    vm.updateProfile(name, phone, email) { ok, msg ->
                        if (ok) { vm.showToast("Profil yangilandi"); onBack() } else vm.showToast(msg ?: "Xato")
                    }
                })
            }
        }
    }
}

// 100. Security Settings
@Composable
fun SecuritySettingsScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var oldP by remember { mutableStateOf("") }
    var newP by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xavfsizlik sozlamalari", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("PIN-kod himoyasi")
                    Switch(checked = state.prefs.pinEnabled, onCheckedChange = { vm.setSecurityPrefs(state.prefs.biometricEnabled, it) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Biometrik kirish")
                    Switch(checked = state.prefs.biometricEnabled, onCheckedChange = { vm.setSecurityPrefs(it, state.prefs.pinEnabled) })
                }
            }
            PulDaftarCard {
                Text("Parolni o‘zgartirish", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(oldP, { oldP = it }, "Joriy parol", visualTransformation = PasswordVisualTransformation())
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(newP, { newP = it }, "Yangi parol", visualTransformation = PasswordVisualTransformation())
                Spacer(Modifier.height(12.dp))
                PrimaryGradientButton("Parolni yangilash", onClick = {
                    vm.changePassword(oldP, newP) { ok, msg ->
                        if (ok) { vm.showToast("Parol yangilandi"); oldP = ""; newP = "" } else vm.showToast(msg ?: "Xato")
                    }
                })
            }
        }
    }
}

// 101. Language Settings
@Composable
fun LanguageSettingsScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Til sozlamalari", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppLanguage.entries.forEach { lang ->
                val selected = state.prefs.language == lang
                PulDaftarCard(onClick = { vm.setLanguage(lang) }, borderColor = if (selected) PrimaryBlue else BorderBlue) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(lang.nativeName, style = MaterialTheme.typography.titleMedium)
                            Text(lang.label, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = PrimaryBlue)
                    }
                }
            }
        }
    }
}

// 102. Notification Settings
@Composable
fun NotificationSettingsScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Bildirishnoma sozlamalari", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp)) {
            PulDaftarCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Kam qolgan mahsulotlar")
                    Switch(checked = state.prefs.notificationsLowStock, onCheckedChange = { vm.setNotificationPrefs(it, state.prefs.notificationsExpiry, state.prefs.notificationsDebtDue) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Yaroqlilik muddati")
                    Switch(checked = state.prefs.notificationsExpiry, onCheckedChange = { vm.setNotificationPrefs(state.prefs.notificationsLowStock, it, state.prefs.notificationsDebtDue) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Qarz muddati eslatmalari")
                    Switch(checked = state.prefs.notificationsDebtDue, onCheckedChange = { vm.setNotificationPrefs(state.prefs.notificationsLowStock, state.prefs.notificationsExpiry, it) })
                }
            }
        }
    }
}

// 103. Backup & Restore / Offline Sync Queue
@Composable
fun BackupRestoreScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var apiUrl by remember { mutableStateOf(state.prefs.backendBaseUrl) }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Zaxira va sinxronizatsiya", "${state.pendingSyncCount} ta kutilmoqda", onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                StatusBadge(
                    if (state.pendingSyncCount > 0) "Lokal navbatda ${state.pendingSyncCount} ta amal — server tasdig‘ini kutmoqda"
                    else "Barcha amallar lokal saqlangan",
                    if (state.pendingSyncCount > 0) BadgeTone.WARNING else BadgeTone.INFO
                )
                Spacer(Modifier.height(10.dp))
                DetailRow("Jami sinxron yozuvlar", "${state.syncQueue.size}")
                DetailRow("Kutilayotgan (PENDING)", "${state.pendingSyncCount}")
                Spacer(Modifier.height(10.dp))
                Text(
                    "Server haqiqiy tasdiq (ACK) qaytarmaguncha hech bir yozuv sinxronlangan deb belgilanmaydi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(apiUrl, { apiUrl = it }, "Backend API manzili (/api/v1/)")
                Spacer(Modifier.height(10.dp))
                SecondaryButton("URL saqlash", onClick = { vm.setBackendUrl(apiUrl) })
                Spacer(Modifier.height(8.dp))
                PrimaryGradientButton("Hozir sinxronlash", icon = Icons.Outlined.CloudSync, onClick = { vm.runManualSync() })
            }
        }
    }
}

// 104. Data Management
@Composable
fun DataManagementScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Ma’lumotlarni boshqarish", "Lokal SQLite (Room)", onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                DetailRow("Mahsulotlar", "${state.products.size}")
                DetailRow("Tranzaksiyalar", "${state.transactions.size}")
                DetailRow("Savdolar", "${state.sales.size}")
                DetailRow("Xaridlar", "${state.purchases.size}")
                DetailRow("Qarzlar", "${state.debts.size}")
                DetailRow("Audit yozuvlari", "${state.auditLogs.size}")
            }
            SecondaryButton("Namuna do‘kon ma’lumotlarini yuklash", onClick = { vm.loadSampleData() })
        }
    }
}

// 105. Application Preferences
@Composable
fun AppPrefsScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Ilova sozlamalari", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp)) {
            PulDaftarCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Qorong‘i rejim (Dark Mode)", style = MaterialTheme.typography.titleSmall)
                        Text("Tungi foydalanish uchun", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                    Switch(checked = state.prefs.darkTheme, onCheckedChange = { vm.setDarkTheme(it) })
                }
            }
        }
    }
}

// 106. Help and Support
@Composable
fun HelpSupportScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Yordam va qo‘llab-quvvatlash", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                Text("Tez-tez so‘raladigan savollar", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("• PulDaftar internetsiz ishlaydimi?\nHa, barcha amallar lokal Room bazasida saqlanadi va ulanish bo‘lganda navbat orqali sinxronlanadi.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(8.dp))
                Text("• Pul hisoblari qanday aniqlikda?\nBarcha summalar butun sonlarda (Long) saqlanadi, Float/Double ishlatilmaydi.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(8.dp))
                Text("• Aloqa: support@puldaftar.uz", style = MaterialTheme.typography.bodySmall, color = PrimaryBlue)
            }
        }
    }
}

// 107. About PulDaftar
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("PulDaftar 2.0 haqida", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                Text("PulDaftar 2.0", style = MaterialTheme.typography.headlineMedium, color = PrimaryBlue)
                Text("Versiya 2.0.0 · O‘zbekiston bozori uchun", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(10.dp))
                DetailRow("Arxitektura", "Offline-first Room + Go REST /api/v1")
                DetailRow("Valyuta", "UZS (butun sonli aniq hisob)")
                DetailRow("Shifrlash", "PBKDF2-HMAC-SHA256")
                DetailRow("Ekranlar", "107 ta marshrut / 12 modul")
            }
        }
    }
}
