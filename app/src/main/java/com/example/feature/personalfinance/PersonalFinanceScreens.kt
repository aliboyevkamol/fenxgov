package com.example.feature.personalfinance

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.common.DateFormatter
import com.example.core.common.LocalAppStrings
import com.example.core.common.MoneyFormatter
import com.example.core.common.PeriodFilter
import com.example.core.database.TransactionEntity
import com.example.core.database.WalletEntity
import com.example.core.designsystem.*
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.FilterState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// 10. Personal Finance Dashboard
@Composable
fun PersonalHomeScreen(
    state: AppUiState,
    vm: MainViewModel,
    onNavigate: (String) -> Unit
) {
    val s = LocalAppStrings.current
    val netFlow = state.personalIncome - state.personalExpense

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
                Column {
                    Text(
                        text = state.currentUser?.fullName ?: s.personalMode,
                        style = MaterialTheme.typography.titleLarge,
                        color = MainText
                    )
                    Text(s.personalMode, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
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
        item {
            SegmentedModeToggle(
                leftLabel = s.personalMode,
                rightLabel = if (state.hasBusiness) s.businessMode else "+ Biznes",
                isLeftSelected = true,
                onSelectLeft = { vm.setMode("PERSONAL") },
                onSelectRight = {
                    if (state.hasBusiness) {
                        vm.setMode("BUSINESS")
                        onNavigate(if (state.businesses.size > 1) Routes.BIZ_SWITCHER else Routes.BIZ_DASHBOARD)
                    } else {
                        onNavigate(Routes.BIZ_CREATE)
                    }
                }
            )
        }
        // Period Filter Chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PeriodFilter.entries) { period ->
                    FilterChip(
                        selected = state.personalPeriod == period,
                        onClick = { vm.setPersonalPeriod(period) },
                        label = { Text(period.labelUz, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }
        // Hero Balance Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(PrimaryBlue, DarkBlue)))
                    .padding(20.dp)
            ) {
                Column {
                    Text(s.totalBalance, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = MoneyFormatter.format(state.personalTotalBalance),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.income, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                            Text(MoneyFormatter.format(state.personalIncome), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFF86EFAC))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.expense, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                            Text(MoneyFormatter.format(state.personalExpense), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFFFCA5A5))
                        }
                    }
                }
            }
        }
        // Net Flow + Quick Actions
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickActionTile(Icons.Filled.AddCircle, s.income, { onNavigate(Routes.PERSONAL_ADD_INCOME) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
                QuickActionTile(Icons.Filled.RemoveCircle, s.expense, { onNavigate(Routes.PERSONAL_ADD_EXPENSE) }, ErrorRed, ErrorSoft, Modifier.weight(1f))
                QuickActionTile(Icons.Filled.SwapHoriz, "O‘tkazma", { onNavigate(Routes.PERSONAL_WALLETS) }, PrimaryBlue, SecondarySurface, Modifier.weight(1f))
                QuickActionTile(Icons.Filled.PieChart, "Tahlil", { onNavigate(Routes.PERSONAL_ANALYTICS) }, DarkBlue, SecondarySurface, Modifier.weight(1f))
            }
        }
        item {
            MetricKpiCard(
                label = "${s.netCashFlow} (${state.personalPeriod.labelUz})",
                value = MoneyFormatter.format(netFlow, showSign = true),
                icon = Icons.Outlined.TrendingUp,
                tint = if (netFlow >= 0) SuccessGreen else ErrorRed,
                tintBg = if (netFlow >= 0) SuccessSoft else ErrorSoft,
                subtitle = "${state.personalWallets.size} ta hamyon · Jamg‘arma: ${MoneyFormatter.formatCompact(state.totalSavingsBalance)} so‘m"
            )
        }
        // Personal Finance Planning Hub
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricKpiCard(
                    label = "Byudjetlar",
                    value = "${state.budgets.size} ta",
                    icon = Icons.Outlined.TrackChanges,
                    tint = PrimaryBlue,
                    tintBg = SecondarySurface,
                    subtitle = "Oylik limit",
                    onClick = { onNavigate(Routes.PERSONAL_BUDGETS) },
                    modifier = Modifier.weight(1f)
                )
                MetricKpiCard(
                    label = "Jamg‘arma",
                    value = MoneyFormatter.formatCompact(state.totalSavingsBalance),
                    icon = Icons.Outlined.Savings,
                    tint = SuccessGreen,
                    tintBg = SuccessSoft,
                    subtitle = "${state.savingsGoals.size} ta maqsad",
                    onClick = { onNavigate(Routes.PERSONAL_SAVINGS) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricKpiCard(
                    label = "Takroriy amallar",
                    value = "${state.recurringTransactions.size} ta",
                    icon = Icons.Outlined.Repeat,
                    tint = WarningAmber,
                    tintBg = WarningSoft,
                    subtitle = "Avtomatik reja",
                    onClick = { onNavigate(Routes.PERSONAL_RECURRING) },
                    modifier = Modifier.weight(1f)
                )
                MetricKpiCard(
                    label = "Kategoriyalar",
                    value = "${state.customCategories.size} ta",
                    icon = Icons.Outlined.Category,
                    tint = DarkBlue,
                    tintBg = SecondarySurface,
                    subtitle = "Shaxsiy toifalar",
                    onClick = { onNavigate(Routes.PERSONAL_CATEGORIES) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (!state.hasBusiness) {
            item {
                PulDaftarCard(
                    containerColor = InfoBlueSoft,
                    borderColor = PrimaryBlue.copy(alpha = 0.25f),
                    onClick = { onNavigate(Routes.BIZ_CREATE) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Storefront, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(28.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biznesingiz bormi? (ixtiyoriy)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MainText)
                            Text("Oddiy hisob, kassa (POS) yoki xizmatlar boshqaruvini alohida oching.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = PrimaryBlue)
                    }
                }
            }
        }
        item {
            SectionHeader("Hamyonlar", "Barchasi", { onNavigate(Routes.PERSONAL_WALLETS) })
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.personalWallets) { wallet ->
                    PulDaftarCard(
                        modifier = Modifier.width(176.dp),
                        onClick = { onNavigate(Routes.PERSONAL_WALLETS) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (wallet.type == "CARD") Icons.Outlined.CreditCard else Icons.Outlined.AccountBalanceWallet,
                                contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(20.dp)
                            )
                            Text(wallet.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            MoneyFormatter.format(state.walletBalance(wallet), wallet.currency),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MainText
                        )
                    }
                }
            }
        }
        item {
            SectionHeader(s.recentTransactions, s.all, { onNavigate(Routes.PERSONAL_TRANSACTIONS) })
        }
        if (state.personalPeriodTransactions.isEmpty()) {
            item {
                PulDaftarCard {
                    EmptyStateView(
                        title = "Amallar hali yo‘q",
                        subtitle = "${state.personalPeriod.labelUz} davrida yozuv topilmadi",
                        actionText = "+ Kirim qo‘shish",
                        onAction = { onNavigate(Routes.PERSONAL_ADD_INCOME) }
                    )
                }
            }
        } else {
            items(state.personalPeriodTransactions.take(6)) { tx ->
                TransactionRowCard(tx = tx, onClick = { onNavigate(Routes.opDetails(tx.id)) })
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun TransactionRowCard(
    tx: TransactionEntity,
    onClick: () -> Unit
) {
    val isIncome = tx.type == "INCOME" || tx.type == "OPENING_BALANCE"
    val isTransfer = tx.type == "TRANSFER"
    val color = when {
        isTransfer -> PrimaryBlue
        isIncome -> SuccessGreen
        else -> ErrorRed
    }
    val bg = when {
        isTransfer -> SecondarySurface
        isIncome -> SuccessSoft
        else -> ErrorSoft
    }
    val icon = when {
        isTransfer -> Icons.Filled.SwapHoriz
        isIncome -> Icons.Filled.ArrowDownward
        else -> Icons.Filled.ArrowUpward
    }
    PulDaftarCard(onClick = onClick, contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier.size(42.dp).clip(CircleShape).background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(tx.category, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MainText, maxLines = 1)
                Text(
                    tx.description.ifBlank { DateFormatter.formatDateTime(tx.occurredAt) },
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                    maxLines = 1
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = (if (isIncome) "+" else if (isTransfer) "" else "-") + MoneyFormatter.format(tx.amount),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = color
                )
                Text(DateFormatter.formatShortDate(tx.occurredAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
            }
        }
    }
}

// 11 & 12 & Combined Transactions List with Filter
@Composable
fun PersonalTransactionListScreen(
    title: String,
    scopeType: String?, // "INCOME", "EXPENSE", or null for all
    state: AppUiState,
    filter: FilterState,
    onBack: (() -> Unit)?,
    onOpenFilters: () -> Unit,
    onAddClick: () -> Unit,
    onOpenDetails: (String) -> Unit
) {
    val list = state.personalTransactions.filter { tx ->
        (scopeType == null || tx.type == scopeType) &&
            (filter.type == "ALL" || tx.type == filter.type) &&
            (filter.walletId == null || tx.walletId == filter.walletId) &&
            (filter.query.isBlank() || tx.category.contains(filter.query, true) || tx.description.contains(filter.query, true))
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = title,
            subtitle = "${list.size} ta yozuv",
            onBack = onBack,
            actions = {
                IconButton(onClick = onOpenFilters) { Icon(Icons.Outlined.FilterList, contentDescription = "Filtr") }
                IconButton(onClick = onAddClick) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
            }
        )
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (list.isEmpty()) {
                item {
                    PulDaftarCard {
                        EmptyStateView("Amallar topilmadi", "Yangi yozuv qo‘shing yoki filtrni o‘zgartiring", actionText = "+ Qo‘shish", onAction = onAddClick)
                    }
                }
            } else {
                items(list) { tx -> TransactionRowCard(tx) { onOpenDetails(tx.id) } }
            }
        }
    }
}

// 13 & 14 (also reused for Business Add Income/Expense 46 & 47)
@Composable
fun AddTransactionScreen(
    title: String,
    scope: String, // PERSONAL / BUSINESS
    type: String,  // INCOME / EXPENSE
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val wallets = if (scope == "PERSONAL") state.personalWallets else state.businessWallets
    val baseCategories = if (type == "INCOME") {
        if (scope == "PERSONAL") listOf("Oylik maosh", "Freelance", "Bonus", "Sovg‘a", "Boshqa kirim")
        else listOf("Savdo tushumi", "Xizmat to‘lovi", "Qarz qaytarish", "Boshqa kirim")
    } else {
        if (scope == "PERSONAL") listOf("Oziq-ovqat", "Transport", "Kommunal", "Sog‘liq", "Ta’lim", "Kiyim", "Boshqa chiqim")
        else listOf("Ijara", "Oylik maosh", "Kommunal", "Transport", "Reklama", "Soliq", "Boshqa chiqim")
    }
    val customCats = if (scope == "PERSONAL") state.customCategories.filter { it.type == type }.map { it.name } else emptyList()
    val categories = (baseCategories + customCats).distinct()
    var amountText by remember { mutableStateOf("") }
    var selectedWallet by remember { mutableStateOf(wallets.firstOrNull()?.id ?: "") }
    var selectedCategory by remember { mutableStateOf(categories.first()) }
    var description by remember { mutableStateOf("") }
    var party by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = title, subtitle = if (scope == "PERSONAL") "Shaxsiy moliya" else "Biznes moliya", onBack = onBack)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PulDaftarCard {
                PulDaftarTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() } },
                    label = "Summa (UZS)",
                    leadingIcon = Icons.Outlined.Payments,
                    keyboardType = KeyboardType.Number,
                    testTag = "tx_amount_input"
                )
                Spacer(Modifier.height(14.dp))
                Text("Kategoriya", style = MaterialTheme.typography.labelLarge, color = MainText)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Hamyon", style = MaterialTheme.typography.labelLarge, color = MainText)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(wallets) { w ->
                        FilterChip(
                            selected = selectedWallet == w.id,
                            onClick = { selectedWallet = w.id },
                            label = { Text(w.name) }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(description, { description = it }, "Izoh (ixtiyoriy)", leadingIcon = Icons.Outlined.Notes)
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(party, { party = it }, "Kontragent / Shaxs (ixtiyoriy)", leadingIcon = Icons.Outlined.Person)
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(18.dp))
                PrimaryGradientButton(
                    text = "Saqlash",
                    icon = Icons.Filled.Check,
                    onClick = {
                        val amt = MoneyFormatter.parseAmount(amountText)
                        if (amt == null || amt <= 0L) error = "To‘g‘ri summa kiriting"
                        else if (selectedWallet.isBlank()) error = "Hamyonni tanlang"
                        else vm.addTransaction(scope, selectedWallet, selectedCategory, type, amt, description, null, party.ifBlank { null }) { ok, msg ->
                            if (ok) { vm.showToast("Amal saqlandi"); onBack() } else error = msg
                        }
                    },
                    testTag = "tx_save_btn"
                )
            }
        }
    }
}

// 15 & 52. Operation Details
@Composable
fun OperationDetailsScreen(
    txId: String,
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val tx = state.transactions.firstOrNull { it.id == txId }
    val wallet = state.wallets.firstOrNull { it.id == tx?.walletId }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Amal tafsilotlari", onBack = onBack)
        if (tx == null) {
            EmptyStateView("Amal topilmadi", "Ehtimol bekor qilingan")
        } else {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PulDaftarCard {
                    StatusBadge(tx.type, if (tx.type == "INCOME") BadgeTone.SUCCESS else if (tx.type == "TRANSFER") BadgeTone.INFO else BadgeTone.ERROR)
                    Spacer(Modifier.height(10.dp))
                    Text(MoneyFormatter.format(tx.amount, tx.currency), style = MaterialTheme.typography.displaySmall, color = MainText)
                    Spacer(Modifier.height(12.dp))
                    DetailRow("Kategoriya", tx.category)
                    DetailRow("Hamyon", wallet?.name ?: "-")
                    DetailRow("Sana", DateFormatter.formatDateTime(tx.occurredAt))
                    DetailRow("Izoh", tx.description.ifBlank { "—" })
                    DetailRow("Shaxs / Mijoz", tx.partyName ?: "—")
                    DetailRow("Holat", tx.status)
                    DetailRow("Sinxron", tx.syncState)
                }
                OutlinedButton(
                    onClick = { vm.voidTransaction(tx.id); onBack() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Bekor qilish (audit tarixi saqlanadi)")
                }
            }
        }
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MainText)
    }
    HorizontalDivider(color = BorderBlue.copy(alpha = 0.6f))
}

// 16. Personal Analytics
@Composable
fun PersonalAnalyticsScreen(state: AppUiState, onBack: () -> Unit) {
    val expensesByCat = state.personalTransactions
        .filter { it.type == "EXPENSE" }
        .groupBy { it.category }
        .mapValues { it.value.sumOf { t -> t.amount } }
        .entries.sortedByDescending { it.value }
    val slices = expensesByCat.mapIndexed { idx, e -> DonutSlice(e.key, e.value, ChartPalette[idx % ChartPalette.size]) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Shaxsiy tahlil", subtitle = "Kirim va chiqim statistikasi", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricKpiCard("Jami kirim", MoneyFormatter.formatCompact(state.personalIncome), Icons.Outlined.TrendingUp, SuccessGreen, SuccessSoft, modifier = Modifier.weight(1f))
                    MetricKpiCard("Jami chiqim", MoneyFormatter.formatCompact(state.personalExpense), Icons.Outlined.TrendingDown, ErrorRed, ErrorSoft, modifier = Modifier.weight(1f))
                }
            }
            item {
                PulDaftarCard {
                    Text("Kategoriyalar bo‘yicha chiqim", style = MaterialTheme.typography.titleMedium, color = MainText)
                    Spacer(Modifier.height(14.dp))
                    CategoryDonutChart(slices, MoneyFormatter.formatCompact(state.personalExpense))
                }
            }
            item {
                PulDaftarCard {
                    Text("Hamyonlar kesimi", style = MaterialTheme.typography.titleMedium, color = MainText)
                    Spacer(Modifier.height(12.dp))
                    state.personalWallets.forEach { w ->
                        DetailRow(w.name, MoneyFormatter.format(state.walletBalance(w), w.currency))
                    }
                }
            }
        }
    }
}

// 17. Filters
@Composable
fun FiltersScreen(filter: FilterState, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var query by remember { mutableStateOf(filter.query) }
    var type by remember { mutableStateOf(filter.type) }
    var walletId by remember { mutableStateOf(filter.walletId) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Filtrlar", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                PulDaftarTextField(query, { query = it }, "Qidiruv so‘zi", leadingIcon = Icons.Outlined.Search)
                Spacer(Modifier.height(14.dp))
                Text("Amal turi", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL" to "Barchasi", "INCOME" to "Kirim", "EXPENSE" to "Chiqim", "TRANSFER" to "O‘tkazma")) { (k, lbl) ->
                        FilterChip(selected = type == k, onClick = { type = k }, label = { Text(lbl) })
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Hamyon", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = walletId == null, onClick = { walletId = null }, label = { Text("Barchasi") }) }
                    items(state.personalWallets) { w ->
                        FilterChip(selected = walletId == w.id, onClick = { walletId = w.id }, label = { Text(w.name) })
                    }
                }
                Spacer(Modifier.height(18.dp))
                PrimaryGradientButton("Qo‘llash", onClick = {
                    vm.updateFilter { it.copy(query = query, type = type, walletId = walletId) }
                    onBack()
                })
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Tozalash", onClick = {
                    vm.updateFilter { FilterState() }
                    onBack()
                })
            }
        }
    }
}

// Personal Wallets & Transfers (Nav Tab)
@Composable
fun PersonalWalletsScreen(state: AppUiState, vm: MainViewModel) {
    var editingWallet by remember { mutableStateOf<WalletEntity?>(null) }
    var showAddWallet by remember { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = "Hamyonlar",
            subtitle = MoneyFormatter.format(state.personalTotalBalance),
            actions = {
                IconButton(onClick = { showTransfer = true }) { Icon(Icons.Filled.SwapHoriz, contentDescription = "O‘tkazma", tint = PrimaryBlue) }
                IconButton(onClick = { editingWallet = null; showAddWallet = true }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
            }
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.personalWallets) { wallet ->
                PulDaftarCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(SecondarySurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(if (wallet.type == "CARD") Icons.Outlined.CreditCard else Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = PrimaryBlue)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wallet.name, style = MaterialTheme.typography.titleMedium, color = MainText)
                            Text(
                                buildString {
                                    append(wallet.type)
                                    if (wallet.description.isNotBlank()) append(" · ${wallet.description}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText,
                                maxLines = 1
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(MoneyFormatter.format(state.walletBalance(wallet), wallet.currency), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MainText)
                            Row {
                                IconButton(onClick = { editingWallet = wallet; showAddWallet = true }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Tahrirlash", tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                }
                                if (state.personalWallets.size > 1) {
                                    IconButton(onClick = { vm.archiveWallet(wallet.id) }) {
                                        Icon(Icons.Outlined.Archive, contentDescription = "Arxivlash", tint = ErrorRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                SecondaryButton("Hamyonlar o‘rtasida o‘tkazma", icon = Icons.Filled.SwapHoriz, onClick = { showTransfer = true })
            }
        }
    }

    if (showAddWallet) {
        val current = editingWallet
        var name by remember(current) { mutableStateOf(current?.name ?: "") }
        var type by remember(current) { mutableStateOf(current?.type ?: "CASH") }
        var opening by remember(current) { mutableStateOf((current?.openingBalance ?: 0L).toString()) }
        var desc by remember(current) { mutableStateOf(current?.description ?: "") }
        AlertDialog(
            onDismissRequest = { showAddWallet = false; editingWallet = null },
            title = { Text(if (current == null) "Yangi hamyon" else "Hamyonni tahrirlash") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(name, { name = it }, "Nomi")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("CASH", "CARD", "BANK").forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                        }
                    }
                    PulDaftarTextField(opening, { opening = it.filter { c -> c.isDigit() } }, "Boshlang‘ich balans", keyboardType = KeyboardType.Number)
                    PulDaftarTextField(desc, { desc = it }, "Izoh (ixtiyoriy)")
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addOrEditWallet(current, "PERSONAL", name, type, current?.currency ?: "UZS", MoneyFormatter.parseAmount(opening) ?: 0L, desc) { ok, msg ->
                        if (ok) { showAddWallet = false; editingWallet = null } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("Saqlash") }
            },
            dismissButton = { TextButton(onClick = { showAddWallet = false; editingWallet = null }) { Text("Bekor") } }
        )
    }

    if (showTransfer) {
        var fromId by remember { mutableStateOf(state.personalWallets.firstOrNull()?.id ?: "") }
        var toId by remember { mutableStateOf(state.personalWallets.getOrNull(1)?.id ?: "") }
        var amount by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTransfer = false },
            title = { Text("O‘tkazma (kirim/chiqimga qo‘shilmaydi)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Dan:", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.personalWallets) { w ->
                            FilterChip(selected = fromId == w.id, onClick = { fromId = w.id }, label = { Text(w.name) })
                        }
                    }
                    Text("Ga:", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.personalWallets) { w ->
                            FilterChip(selected = toId == w.id, onClick = { toId = w.id }, label = { Text(w.name) })
                        }
                    }
                    PulDaftarTextField(amount, { amount = it.filter { c -> c.isDigit() } }, "Summa (UZS)", keyboardType = KeyboardType.Number)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = MoneyFormatter.parseAmount(amount) ?: 0L
                    vm.addTransaction("PERSONAL", fromId, "Hamyon o‘tkazmasi", "TRANSFER", amt, "O‘tkazma", targetWalletId = toId) { ok, msg ->
                        if (ok) { showTransfer = false; vm.showToast("O‘tkazma bajarildi") } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("O‘tkazish") }
            },
            dismissButton = { TextButton(onClick = { showTransfer = false }) { Text("Bekor") } }
        )
    }
}
