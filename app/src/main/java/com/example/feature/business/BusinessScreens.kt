package com.example.feature.business

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.DateFormatter
import com.example.core.common.LocalAppStrings
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.*
import com.example.feature.personalfinance.TransactionRowCard
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// 18. Business Dashboard
@Composable
fun BusinessDashboardScreen(
    state: AppUiState,
    vm: MainViewModel,
    onNavigate: (String) -> Unit
) {
    val s = LocalAppStrings.current
    val dayTotals = remember(state.businessTransactions) {
        (4 downTo 0).map { d ->
            val start = DateFormatter.startOfDaysAgo(d)
            val end = start + 86_400_000L
            val inc = state.businessTransactions.filter { it.type == "INCOME" && it.occurredAt in start until end }.sumOf { it.amount }
            val exp = state.businessTransactions.filter { it.type == "EXPENSE" && it.occurredAt in start until end }.sumOf { it.amount }
            ChartBarEntry(DateFormatter.formatShortDate(start).take(5), inc, exp)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BackgroundTint),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.statusBarsPadding())
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.activeBusiness?.name ?: "PulDaftar Biznes", style = MaterialTheme.typography.titleLarge, color = MainText, maxLines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(
                            onClick = { onNavigate(Routes.BIZ_SWITCHER) },
                            label = { Text(if (state.businesses.size > 1) "${state.businesses.size} biznes" else "Bizneslar", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = { Icon(Icons.Outlined.Business, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        AssistChip(
                            onClick = { onNavigate(Routes.BRANCH_SWITCHER) },
                            label = { Text(state.activeBranch?.name ?: "Asosiy", style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            leadingIcon = { Icon(Icons.Outlined.Store, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Row {
                    IconButton(onClick = { vm.runManualSync() }) {
                        Icon(
                            if (state.pendingSyncCount > 0) Icons.Outlined.CloudUpload else Icons.Outlined.CloudDone,
                            contentDescription = "Sinxronlash",
                            tint = if (state.pendingSyncCount > 0) WarningAmber else SuccessGreen
                        )
                    }
                    IconButton(onClick = { onNavigate(Routes.NOTIFICATIONS) }) {
                        BadgedBox(badge = {
                            if (state.unreadNotificationsCount > 0) Badge { Text("${state.unreadNotificationsCount}") }
                        }) {
                            Icon(Icons.Outlined.Notifications, contentDescription = "Bildirishnomalar", tint = MainText)
                        }
                    }
                }
            }
        }
        item {
            SegmentedModeToggle(
                leftLabel = s.personalMode,
                rightLabel = s.businessMode,
                isLeftSelected = false,
                onSelectLeft = {
                    vm.setMode("PERSONAL")
                    onNavigate(Routes.PERSONAL_HOME)
                },
                onSelectRight = { vm.setMode("BUSINESS") }
            )
        }
        // Hero Business KPI Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(PrimaryBlue, DarkBlue)))
                    .padding(20.dp)
            ) {
                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Kassa va hisoblar balansi", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                        StatusBadge(
                            if (state.pendingSyncCount > 0) "${state.pendingSyncCount} oflayn" else s.synced,
                            if (state.pendingSyncCount > 0) BadgeTone.WARNING else BadgeTone.SUCCESS
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(MoneyFormatter.format(state.businessCashBalance), style = MaterialTheme.typography.displaySmall, color = Color.White)
                    Spacer(Modifier.height(14.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Jami tushum", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                            Text(MoneyFormatter.formatCompact(state.businessTotalIncome) + " so‘m", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFF86EFAC))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Xarajatlar", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                            Text(MoneyFormatter.formatCompact(state.businessTotalExpense) + " so‘m", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFFFCA5A5))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.grossProfit, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                            Text(MoneyFormatter.formatCompact(state.grossProfit) + " so‘m", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                        }
                    }
                }
            }
        }
        // Quick Actions Grid (adaptive to Business operating mode)
        item {
            val biz = state.activeBusiness
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (biz?.posEnabled != false) {
                    QuickActionTile(Icons.Filled.PointOfSale, "Kassa", { onNavigate(Routes.POS_MAIN) }, PrimaryBlue, SecondarySurface, Modifier.weight(1f))
                } else if (biz.servicesEnabled) {
                    QuickActionTile(Icons.Filled.DesignServices, "Xizmatlar", { onNavigate(Routes.SERVICES_LIST) }, PrimaryBlue, SecondarySurface, Modifier.weight(1f))
                } else {
                    QuickActionTile(Icons.Filled.AddCircle, "Kirim", { onNavigate(Routes.BIZ_ADD_INCOME) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
                }
                if (biz?.inventoryEnabled != false) {
                    QuickActionTile(Icons.Filled.AddShoppingCart, "Xarid", { onNavigate(Routes.PURCHASE_NEW) }, DarkBlue, SecondarySurface, Modifier.weight(1f))
                } else {
                    QuickActionTile(Icons.Filled.Assessment, "Hisobot", { onNavigate(Routes.REPORTS_DASHBOARD) }, DarkBlue, SecondarySurface, Modifier.weight(1f))
                }
                QuickActionTile(Icons.Filled.RemoveCircle, "Chiqim", { onNavigate(Routes.BIZ_ADD_EXPENSE) }, ErrorRed, ErrorSoft, Modifier.weight(1f))
                QuickActionTile(Icons.Filled.GridView, "Barchasi", { onNavigate(Routes.BIZ_QUICK_ACTIONS) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
            }
        }
        // Receivables / Payables / Low stock KPI row
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricKpiCard(s.receivables, MoneyFormatter.formatCompact(state.totalReceivables), Icons.Outlined.CallReceived, SuccessGreen, SuccessSoft, onClick = { onNavigate(Routes.DEBTS_RECEIVABLE) }, modifier = Modifier.weight(1f))
                MetricKpiCard(s.payables, MoneyFormatter.formatCompact(state.totalPayables), Icons.Outlined.CallMade, ErrorRed, ErrorSoft, onClick = { onNavigate(Routes.DEBTS_PAYABLE) }, modifier = Modifier.weight(1f))
            }
        }
        if (state.lowStockProducts.isNotEmpty()) {
            item {
                PulDaftarCard(
                    containerColor = WarningSoft,
                    borderColor = WarningAmber.copy(alpha = 0.4f),
                    onClick = { onNavigate(Routes.INV_DASHBOARD) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = WarningAmber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${state.lowStockProducts.size} ta mahsulot kam qoldi", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MainText)
                            Text(state.lowStockProducts.take(2).joinToString { it.name }, style = MaterialTheme.typography.bodySmall, color = SecondaryText, maxLines = 1)
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = WarningAmber)
                    }
                }
            }
        }
        // 5-day chart
        item {
            PulDaftarCard(onClick = { onNavigate(Routes.BIZ_ANALYTICS) }) {
                SectionHeader("Kirim / Chiqim dinamikasi", "Tahlil", { onNavigate(Routes.BIZ_SALES_DYNAMICS) })
                Spacer(Modifier.height(6.dp))
                DualBarChart(dayTotals)
            }
        }
        // Recent business transactions
        item {
            SectionHeader(s.recentTransactions, s.all, { onNavigate(Routes.OPS_ALL) })
        }
        if (state.businessTransactions.isEmpty() && state.products.isEmpty()) {
            item {
                PulDaftarCard {
                    EmptyStateView(
                        title = "Do‘koningiz tayyor!",
                        subtitle = "Mahsulot qo‘shing yoki sinash uchun aniq belgilangan namuna ma’lumotlarni yuklang.",
                        actionText = "Namuna ma’lumotlarni yuklash",
                        onAction = { vm.loadSampleData() }
                    )
                }
            }
        } else {
            items(state.businessTransactions.take(5)) { tx ->
                TransactionRowCard(tx) { onNavigate(Routes.opsDetails(tx.id)) }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

// 19. Financial Analytics
@Composable
fun BusinessAnalyticsScreen(state: AppUiState, onBack: () -> Unit) {
    val expCats = state.businessTransactions.filter { it.type == "EXPENSE" }
        .groupBy { it.category }.mapValues { it.value.sumOf { t -> t.amount } }
        .entries.sortedByDescending { it.value }
    val slices = expCats.mapIndexed { i, e -> DonutSlice(e.key, e.value, ChartPalette[i % ChartPalette.size]) }
    val operatingExp = state.businessTransactions.filter { it.type == "EXPENSE" && it.refType != "PURCHASE" }.sumOf { it.amount }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Moliyaviy tahlil", state.activeBusiness?.name, onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricKpiCard("Savdo hajmi", MoneyFormatter.formatCompact(state.totalSalesAmount), Icons.Outlined.ShoppingBag, PrimaryBlue, SecondarySurface, modifier = Modifier.weight(1f))
                    MetricKpiCard("Yalpi foyda*", MoneyFormatter.formatCompact(state.grossProfit), Icons.Outlined.TrendingUp, SuccessGreen, SuccessSoft, modifier = Modifier.weight(1f))
                }
            }
            item {
                PulDaftarCard {
                    Text("Natija xulosasi", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    com.example.feature.personalfinance.DetailRow("Jami savdo", MoneyFormatter.format(state.totalSalesAmount))
                    com.example.feature.personalfinance.DetailRow("Tannarx (COGS)", MoneyFormatter.format(state.totalCogs))
                    com.example.feature.personalfinance.DetailRow("Yalpi foyda", MoneyFormatter.format(state.grossProfit))
                    com.example.feature.personalfinance.DetailRow("Operatsion xarajatlar", MoneyFormatter.format(operatingExp))
                    com.example.feature.personalfinance.DetailRow("Sof natija (hisoblangan)", MoneyFormatter.format(state.grossProfit - operatingExp))
                    Spacer(Modifier.height(6.dp))
                    Text("*Eslatma: bu ko‘rsatkichlar kiritilgan xarajat va tannarx ma’lumotlariga asoslangan, audit xulosasi emas.", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                }
            }
            item {
                PulDaftarCard {
                    Text("Xarajatlar tarkibi", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    CategoryDonutChart(slices, MoneyFormatter.formatCompact(state.businessTotalExpense))
                }
            }
        }
    }
}

// 20. Sales Dynamics
@Composable
fun SalesDynamicsScreen(state: AppUiState, onBack: () -> Unit) {
    val points = (6 downTo 0).map { d ->
        val start = DateFormatter.startOfDaysAgo(d)
        val end = start + 86_400_000L
        DateFormatter.formatShortDate(start).take(5) to
            state.sales.filter { it.status == "COMPLETED" && it.createdAt in start until end }.sumOf { it.totalAmount }
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Savdo dinamikasi", "Oxirgi 7 kun", onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                Text("Kunlik savdo grafigi", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                TrendLineChart(points.map { it.second }, points.map { it.first })
            }
            PulDaftarCard {
                Text("Cheklar soni", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("${state.sales.count { it.status == "COMPLETED" }} ta muvaffaqiyatli savdo", style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
            }
        }
    }
}

// 21. Business Activity (Audit Log)
@Composable
fun BusinessActivityScreen(state: AppUiState, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Biznes faoliyati", "Audit jurnali (${state.auditLogs.size})", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.auditLogs.isEmpty()) {
                item { EmptyStateView("Hozircha yozuv yo‘q", "Barcha muhim amallar shu yerda qayd etiladi") }
            } else {
                items(state.auditLogs) { log ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            StatusBadge(log.action, BadgeTone.INFO)
                            Text(DateFormatter.formatDateTime(log.createdAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(log.summary, style = MaterialTheme.typography.bodyMedium, color = MainText)
                        Text(log.actorName, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
            }
        }
    }
}

// 22. Quick Actions Hub
@Composable
fun QuickActionsScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val actions = listOf(
        Triple("POS Kassa", Routes.POS_MAIN, Icons.Outlined.PointOfSale),
        Triple("Yangi mahsulot", Routes.PRODUCT_ADD, Icons.Outlined.AddBox),
        Triple("Ombor kirim", Routes.STOCK_IN, Icons.Outlined.Input),
        Triple("Yangi xarid", Routes.PURCHASE_NEW, Icons.Outlined.AddShoppingCart),
        Triple("Biznes kirim", Routes.BIZ_ADD_INCOME, Icons.Outlined.TrendingUp),
        Triple("Biznes chiqim", Routes.BIZ_ADD_EXPENSE, Icons.Outlined.TrendingDown),
        Triple("Mijoz qo‘shish", Routes.CUSTOMER_ADD, Icons.Outlined.PersonAdd),
        Triple("Qarz yozish", Routes.DEBT_ADD, Icons.Outlined.RequestQuote),
        Triple("Xodim taklif", Routes.EMP_INVITE, Icons.Outlined.GroupAdd),
        Triple("Hisobotlar", Routes.REPORTS_DASHBOARD, Icons.Outlined.Assessment)
    )
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Tezkor amallar", "Barcha modullarga o‘tish", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(actions.chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, route, icon) ->
                        QuickActionTile(icon, label, { onNavigate(route) }, modifier = Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

// 23. Reminders
@Composable
fun RemindersScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val soonDue = state.debts.filter { state.debtRemaining(it) > 0L }
    val now = System.currentTimeMillis()
    val expiringBatches = state.batches.filter { it.expiryDate != null && it.qtyRemaining > 0 && it.expiryDate!! < now + 30L * 86_400_000L }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Eslatmalar", "Qarz, zaxira va muddatlar", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SectionHeader("Kam qolgan mahsulotlar (${state.lowStockProducts.size})", "Ombor", { onNavigate(Routes.INV_DASHBOARD) }) }
            items(state.lowStockProducts) { p ->
                PulDaftarCard(contentPadding = 12.dp) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall)
                    Text("Qoldiq: ${state.productStock(p.id)} / Min: ${p.minStock}", style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                }
            }
            item { SectionHeader("Muddatli partiyalar (${expiringBatches.size})") }
            items(expiringBatches) { b ->
                val prod = state.products.firstOrNull { it.id == b.productId }
                PulDaftarCard(contentPadding = 12.dp) {
                    Text(prod?.name ?: b.batchCode, style = MaterialTheme.typography.titleSmall)
                    Text("Yaroqlilik muddati: ${b.expiryDate?.let { DateFormatter.formatDate(it) }}", style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                }
            }
            item { SectionHeader("To‘lov muddati (${soonDue.size})", "Qarzlar", { onNavigate(Routes.DEBTS_DASHBOARD) }) }
            items(soonDue) { d ->
                PulDaftarCard(contentPadding = 12.dp, onClick = { onNavigate(Routes.debtDetails(d.id)) }) {
                    Text(d.partyName, style = MaterialTheme.typography.titleSmall)
                    Text("${MoneyFormatter.format(state.debtRemaining(d))} · Muddat: ${DateFormatter.formatDate(d.dueDate)}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
            }
        }
    }
}

// 24. Branch Status
@Composable
fun BranchStatusScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Filiallar holati", "${state.branches.size} ta filial", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.branches) { br ->
                val brSales = state.sales.filter { it.branchId == br.id && it.status == "COMPLETED" }.sumOf { it.totalAmount }
                val brEmp = state.employees.count { it.branchId == br.id }
                PulDaftarCard(onClick = { onNavigate(Routes.branchDetails(br.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(br.name, style = MaterialTheme.typography.titleMedium)
                        StatusBadge(if (br.isActive) "Faol" else "Nofaol", if (br.isActive) BadgeTone.SUCCESS else BadgeTone.NEUTRAL)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Savdo: ${MoneyFormatter.format(brSales)} · Xodimlar: $brEmp", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
            }
        }
    }
}

// 25. Notifications
@Composable
fun NotificationsScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = "Bildirishnomalar",
            subtitle = "${state.unreadNotificationsCount} ta o‘qilmagan",
            onBack = onBack,
            actions = {
                TextButton(onClick = { vm.markAllNotificationsRead() }) { Text("Barchasi o‘qildi", color = PrimaryBlue) }
            }
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.notifications.isEmpty()) {
                item { EmptyStateView("Bildirishnomalar yo‘q", "Kam qolgan tovarlar va qarz eslatmalari shu yerda ko‘rinadi") }
            } else {
                items(state.notifications) { n ->
                    PulDaftarCard(
                        containerColor = if (n.isRead) SurfaceWhite else InfoBlueSoft,
                        onClick = { vm.markNotificationRead(n.id) }
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(if (n.type == "LOW_STOCK") WarningSoft else SecondarySurface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (n.type == "LOW_STOCK") Icons.Outlined.Inventory2 else Icons.Outlined.Notifications,
                                    contentDescription = null,
                                    tint = if (n.type == "LOW_STOCK") WarningAmber else PrimaryBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(n.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MainText)
                                Text(n.body, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                                Text(DateFormatter.formatDateTime(n.createdAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            }
                        }
                    }
                }
            }
        }
    }
}

// Business More Hub (Bottom Nav Tab 5)
@Composable
fun BusinessMoreScreen(state: AppUiState, onNavigate: (String) -> Unit) {
    val biz = state.activeBusiness
    val itemsList = buildList {
        if (biz?.servicesEnabled == true) {
            add(Triple("Xizmatlar katalogi", "${state.services.size} ta xizmat", Routes.SERVICES_LIST to Icons.Outlined.DesignServices))
        }
        add(Triple("Biznesni almashtirish", "${state.businesses.size} ta biznes", Routes.BIZ_SWITCHER to Icons.Outlined.SwapHoriz))
        add(Triple("Yangi biznes yaratish", "Oddiy, savdo yoki xizmat", Routes.BIZ_CREATE to Icons.Outlined.AddBusiness))
        add(Triple("Mijozlar", "Baza va xarid tarixi", Routes.CUSTOMERS_DASHBOARD to Icons.Outlined.People))
        add(Triple("Ta’minotchilar", "Hamkorlar va to‘lovlar", Routes.SUPPLIERS_DASHBOARD to Icons.Outlined.LocalShipping))
        if (biz?.debtsEnabled != false) {
            add(Triple("Qarzlar", "Olinadigan va beriladigan", Routes.DEBTS_DASHBOARD to Icons.Outlined.RequestQuote))
        }
        if (biz?.employeesEnabled != false) {
            add(Triple("Xodimlar va rollar", "Do‘stona ruxsat boshqaruvi", Routes.EMP_DASHBOARD to Icons.Outlined.Badge))
        }
        add(Triple("Filiallar va biznes", state.activeBranch?.name ?: "Filiallar", Routes.BRANCHES_DASHBOARD to Icons.Outlined.Store))
        add(Triple("Hisobotlar va eksport", "Moliyaviy, P&L, CSV", Routes.REPORTS_DASHBOARD to Icons.Outlined.Assessment))
        if (biz?.posEnabled != false) {
            add(Triple("Savdo tarixi", "${state.sales.size} ta chek", Routes.SALES_HISTORY to Icons.Outlined.ReceiptLong))
        }
        add(Triple("Profil va sozlamalar", "Til, xavfsizlik, sinxron", Routes.PROFILE to Icons.Outlined.Settings))
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Barcha bo‘limlar", subtitle = state.activeBusiness?.name)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(itemsList) { (title, sub, routeIcon) ->
                PulDaftarCard(onClick = { onNavigate(routeIcon.first) }, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(SecondarySurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(routeIcon.second, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(22.dp))
                        }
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
