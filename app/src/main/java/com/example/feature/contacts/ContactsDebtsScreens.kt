package com.example.feature.contacts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.common.DateFormatter
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.*
import com.example.feature.personalfinance.DetailRow
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// 53 & 58. Customers / Suppliers Dashboard
@Composable
fun ContactsDashboardScreen(isCustomer: Boolean, state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val list = if (isCustomer) state.customers else state.suppliers
    val totalDebt = if (isCustomer) state.totalReceivables else state.totalPayables
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            if (isCustomer) "Mijozlar" else "Ta’minotchilar",
            "${list.size} ta kontakt",
            onBack,
            actions = {
                IconButton(onClick = { onNavigate(if (isCustomer) Routes.CUSTOMER_ADD else Routes.SUPPLIER_ADD) }) {
                    Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue)
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricKpiCard("Jami", "${list.size}", if (isCustomer) Icons.Outlined.People else Icons.Outlined.LocalShipping, PrimaryBlue, SecondarySurface, modifier = Modifier.weight(1f))
                    MetricKpiCard(if (isCustomer) "Olinadigan" else "Beriladigan", MoneyFormatter.formatCompact(totalDebt), Icons.Outlined.RequestQuote, if (isCustomer) SuccessGreen else ErrorRed, if (isCustomer) SuccessSoft else ErrorSoft, modifier = Modifier.weight(1f))
                }
            }
            item {
                SectionHeader("Ro‘yxat", "Barchasi", { onNavigate(if (isCustomer) Routes.CUSTOMER_LIST else Routes.SUPPLIER_LIST) })
            }
            if (list.isEmpty()) {
                item {
                    EmptyStateView(
                        if (isCustomer) "Mijozlar yo‘q" else "Ta’minotchilar yo‘q",
                        "Yangi kontakt qo‘shib qarz va tarixni yuriting",
                        actionText = "+ Qo‘shish",
                        onAction = { onNavigate(if (isCustomer) Routes.CUSTOMER_ADD else Routes.SUPPLIER_ADD) }
                    )
                }
            } else {
                items(list) { c ->
                    val debtSum = state.debts.filter { it.partyId == c.id }.sumOf { state.debtRemaining(it) }
                    PulDaftarCard(onClick = { onNavigate(if (isCustomer) Routes.customerProfile(c.id) else Routes.supplierProfile(c.id)) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(c.phone.ifBlank { c.email.ifBlank { "Telefon kiritilmagan" } }, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                            }
                            if (debtSum > 0) StatusBadge(MoneyFormatter.formatCompact(debtSum), if (isCustomer) BadgeTone.WARNING else BadgeTone.ERROR)
                        }
                    }
                }
            }
        }
    }
}

// 54 & 59. Contact List
@Composable
fun ContactListScreen(isCustomer: Boolean, state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val list = (if (isCustomer) state.customers else state.suppliers).filter {
        query.isBlank() || it.name.contains(query, true) || it.phone.contains(query, true)
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (isCustomer) "Mijozlar ro‘yxati" else "Ta’minotchilar ro‘yxati", "${list.size} ta", onBack)
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            PulDaftarTextField(query, { query = it }, "Ism yoki telefon...", leadingIcon = Icons.Outlined.Search)
        }
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { c ->
                PulDaftarCard(onClick = { onNavigate(if (isCustomer) Routes.customerProfile(c.id) else Routes.supplierProfile(c.id)) }, contentPadding = 12.dp) {
                    Text(c.name, style = MaterialTheme.typography.titleSmall)
                    Text(c.phone, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
            }
        }
    }
}

// 55 & 60. Add Contact
@Composable
fun AddContactScreen(isCustomer: Boolean, vm: MainViewModel, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("+998 ") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (isCustomer) "Yangi mijoz" else "Yangi ta’minotchi", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                PulDaftarTextField(name, { name = it }, "Ism / Kompaniya nomi", leadingIcon = Icons.Outlined.Person)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon", leadingIcon = Icons.Outlined.Phone, keyboardType = KeyboardType.Phone)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(email, { email = it }, "Email (ixtiyoriy)", leadingIcon = Icons.Outlined.Email, keyboardType = KeyboardType.Email)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(address, { address = it }, "Manzil", leadingIcon = Icons.Outlined.LocationOn)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(notes, { notes = it }, "Izoh", singleLine = false)
                if (error != null) Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Saqlash", onClick = {
                    vm.saveContact(if (isCustomer) "CUSTOMER" else "SUPPLIER", name, phone, email, address, notes) { ok, msg ->
                        if (ok) { vm.showToast("Saqlandi"); onBack() } else error = msg
                    }
                })
            }
        }
    }
}

// 56 & 61. Contact Profile
@Composable
fun ContactProfileScreen(contactId: String, isCustomer: Boolean, state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val c = state.contacts.firstOrNull { it.id == contactId }
    val partyDebts = state.debts.filter { it.partyId == contactId || (c != null && it.partyName == c.name) }
    val remDebt = partyDebts.sumOf { state.debtRemaining(it) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (isCustomer) "Mijoz profili" else "Ta’minotchi profili", c?.name ?: "", onBack)
        if (c != null) {
            LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    PulDaftarCard {
                        Text(c.name, style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(8.dp))
                        DetailRow("Telefon", c.phone.ifBlank { "—" })
                        DetailRow("Email", c.email.ifBlank { "—" })
                        DetailRow("Manzil", c.address.ifBlank { "—" })
                        DetailRow("Qoldiq qarz", MoneyFormatter.format(remDebt))
                        DetailRow("Izoh", c.notes.ifBlank { "—" })
                    }
                }
                if (isCustomer) {
                    item {
                        SecondaryButton("Xarid tarixini ko‘rish", icon = Icons.Outlined.ReceiptLong, onClick = { onNavigate(Routes.customerPurchases(c.id)) })
                    }
                }
                item { SectionHeader("Qarzlar (${partyDebts.size})") }
                items(partyDebts) { d ->
                    PulDaftarCard(onClick = { onNavigate(Routes.debtDetails(d.id)) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(d.description.ifBlank { d.debtType }, style = MaterialTheme.typography.titleSmall)
                            Text(MoneyFormatter.format(state.debtRemaining(d)), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = if (isCustomer) SuccessGreen else ErrorRed)
                        }
                    }
                }
            }
        }
    }
}

// 57. Customer Purchase History
@Composable
fun CustomerPurchasesScreen(contactId: String, state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val c = state.contacts.firstOrNull { it.id == contactId }
    val sales = state.sales.filter { it.customerId == contactId || (c != null && it.customerName == c.name) }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Mijoz xaridlari", c?.name ?: "", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (sales.isEmpty()) {
                item { EmptyStateView("Xaridlar yo‘q", "Bu mijoz bilan savdolar hali qayd etilmagan") }
            } else {
                items(sales) { sale ->
                    PulDaftarCard(onClick = { onNavigate(Routes.saleDetails(sale.id)) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(sale.receiptNo, style = MaterialTheme.typography.titleSmall)
                            Text(MoneyFormatter.format(sale.totalAmount), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                        }
                        Text(DateFormatter.formatDateTime(sale.createdAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
            }
        }
    }
}

// ==================== SECTION 08 — DEBTS & PAYMENTS (9 SCREENS) ====================

// 62. Debts Dashboard
@Composable
fun DebtsDashboardScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Qarzlar", "Olinadigan va beriladigan", onBack, actions = {
            IconButton(onClick = { onNavigate(Routes.DEBT_ADD) }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
        })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricKpiCard("Olinadigan", MoneyFormatter.formatCompact(state.totalReceivables), Icons.Outlined.CallReceived, SuccessGreen, SuccessSoft, onClick = { onNavigate(Routes.DEBTS_RECEIVABLE) }, modifier = Modifier.weight(1f))
                    MetricKpiCard("Beriladigan", MoneyFormatter.formatCompact(state.totalPayables), Icons.Outlined.CallMade, ErrorRed, ErrorSoft, onClick = { onNavigate(Routes.DEBTS_PAYABLE) }, modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("To‘lovlar tarixi", icon = Icons.Outlined.History, onClick = { onNavigate(Routes.REPAYMENT_HISTORY) }, modifier = Modifier.weight(1f))
                    SecondaryButton("Eslatmalar", icon = Icons.Outlined.Alarm, onClick = { onNavigate(Routes.DEBT_REMINDERS) }, modifier = Modifier.weight(1f))
                }
            }
            item { SectionHeader("Barcha qarzlar (${state.debts.size})") }
            if (state.debts.isEmpty()) {
                item { EmptyStateView("Qarzlar yo‘q", "Yangi qarz yozuvini qo‘shing", actionText = "+ Qarz yozish", onAction = { onNavigate(Routes.DEBT_ADD) }) }
            } else {
                items(state.debts) { d ->
                    val rem = state.debtRemaining(d)
                    PulDaftarCard(onClick = { onNavigate(Routes.debtDetails(d.id)) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.partyName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text("${if (d.debtType == "RECEIVABLE") "Olinadigan" else "Beriladigan"} · Muddat: ${DateFormatter.formatDate(d.dueDate)}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(MoneyFormatter.format(rem), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = if (d.debtType == "RECEIVABLE") SuccessGreen else ErrorRed)
                                StatusBadge(d.status, if (rem == 0L) BadgeTone.SUCCESS else BadgeTone.WARNING)
                            }
                        }
                    }
                }
            }
        }
    }
}

// 63 & 64. Receivable / Payable Lists
@Composable
fun DebtTypeListScreen(debtType: String, state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val list = state.debts.filter { it.debtType == debtType }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (debtType == "RECEIVABLE") "Olinadigan qarzlar" else "Beriladigan qarzlar", "${list.size} ta", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { d ->
                PulDaftarCard(onClick = { onNavigate(Routes.debtDetails(d.id)) }, contentPadding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(d.partyName, style = MaterialTheme.typography.titleSmall)
                        Text(MoneyFormatter.format(state.debtRemaining(d)), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    }
                    Text("Asl summa: ${MoneyFormatter.format(d.originalAmount)} · Muddat: ${DateFormatter.formatDate(d.dueDate)}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                }
            }
        }
    }
}

// 65. Add New Debt
@Composable
fun AddDebtScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var debtType by remember { mutableStateOf("RECEIVABLE") }
    var partyName by remember { mutableStateOf("") }
    var partyId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var daysDue by remember { mutableStateOf("14") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Yangi qarz", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = debtType == "RECEIVABLE", onClick = { debtType = "RECEIVABLE" }, label = { Text("Olinadigan (Mijoz)") })
                    FilterChip(selected = debtType == "PAYABLE", onClick = { debtType = "PAYABLE" }, label = { Text("Beriladigan (Ta’minotchi)") })
                }
                Spacer(Modifier.height(10.dp))
                val suggestions = if (debtType == "RECEIVABLE") state.customers else state.suppliers
                if (suggestions.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestions) { c ->
                            FilterChip(selected = partyId == c.id, onClick = { partyId = c.id; partyName = c.name }, label = { Text(c.name) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                PulDaftarTextField(partyName, { partyName = it }, "Shaxs yoki kompaniya")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(amount, { amount = it.filter { c -> c.isDigit() } }, "Summa (UZS)", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(daysDue, { daysDue = it.filter { c -> c.isDigit() } }, "Necha kundan keyin qaytariladi", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(description, { description = it }, "Izoh")
                if (error != null) Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Saqlash", onClick = {
                    val amt = MoneyFormatter.parseAmount(amount) ?: 0L
                    val due = System.currentTimeMillis() + (daysDue.toLongOrNull() ?: 14L) * 86_400_000L
                    vm.createDebt(if (debtType == "RECEIVABLE") "CUSTOMER" else "SUPPLIER", partyId, partyName, debtType, amt, description, due) { ok, msg ->
                        if (ok) { vm.showToast("Qarz saqlandi"); onBack() } else error = msg
                    }
                })
            }
        }
    }
}

// 66. Debt Details
@Composable
fun DebtDetailsScreen(debtId: String, state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val debt = state.debts.firstOrNull { it.id == debtId }
    val paid = debt?.let { state.debtPaid(it.id) } ?: 0L
    val rem = debt?.let { state.debtRemaining(it) } ?: 0L
    val reps = state.repayments.filter { it.debtId == debtId }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Qarz tafsilotlari", debt?.partyName ?: "", onBack)
        if (debt != null) {
            LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    PulDaftarCard {
                        StatusBadge(debt.status, if (rem == 0L) BadgeTone.SUCCESS else BadgeTone.WARNING)
                        Spacer(Modifier.height(8.dp))
                        Text("Qolgan: ${MoneyFormatter.format(rem)}", style = MaterialTheme.typography.headlineMedium, color = MainText)
                        Spacer(Modifier.height(10.dp))
                        DetailRow("Asl summa", MoneyFormatter.format(debt.originalAmount))
                        DetailRow("To‘langan", MoneyFormatter.format(paid))
                        DetailRow("Turi", debt.debtType)
                        DetailRow("Muddat", DateFormatter.formatDate(debt.dueDate))
                        DetailRow("Izoh", debt.description.ifBlank { "—" })
                    }
                }
                if (rem > 0L) {
                    item {
                        PrimaryGradientButton("To‘lov kiritish", icon = Icons.Filled.Payments, onClick = { onNavigate(Routes.debtRepay(debt.id)) })
                    }
                }
                item { SectionHeader("To‘lov tarixi (${reps.size})") }
                items(reps) { r ->
                    PulDaftarCard(onClick = { onNavigate(Routes.repaymentDetails(r.id)) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(r.paymentMethod, style = MaterialTheme.typography.titleSmall)
                            Text(MoneyFormatter.format(r.amount), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SuccessGreen)
                        }
                        Text(DateFormatter.formatDateTime(r.paidAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
            }
        }
    }
}

// 67. Record Repayment
@Composable
fun RecordRepaymentScreen(debtId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val debt = state.debts.firstOrNull { it.id == debtId }
    val rem = debt?.let { state.debtRemaining(it) } ?: 0L
    var amount by remember { mutableStateOf(rem.toString()) }
    var method by remember { mutableStateOf("CASH") }
    var walletId by remember { mutableStateOf(state.businessWallets.firstOrNull()?.id) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Qarz to‘lovi", debt?.partyName ?: "", onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                Text("Qoldiq: ${MoneyFormatter.format(rem)}", style = MaterialTheme.typography.titleMedium, color = PrimaryBlue)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(amount, { amount = it.filter { c -> c.isDigit() } }, "To‘lov summasi (UZS)", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("CASH", "CARD", "TRANSFER").forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.businessWallets) { w ->
                        FilterChip(selected = walletId == w.id, onClick = { walletId = w.id }, label = { Text(w.name) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(note, { note = it }, "Izoh")
                if (error != null) Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("To‘lovni tasdiqlash", onClick = {
                    val amt = MoneyFormatter.parseAmount(amount) ?: 0L
                    vm.recordRepayment(debtId, amt, walletId, method, note) { ok, msg ->
                        if (ok) { vm.showToast("To‘lov qayd etildi"); onBack() } else error = msg
                    }
                })
            }
        }
    }
}

// 68. Repayment History
@Composable
fun RepaymentHistoryScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("To‘lovlar tarixi", "${state.repayments.size} ta", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.repayments) { r ->
                val debt = state.debts.firstOrNull { it.id == r.debtId }
                PulDaftarCard(onClick = { onNavigate(Routes.repaymentDetails(r.id)) }, contentPadding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(debt?.partyName ?: "Qarz to‘lovi", style = MaterialTheme.typography.titleSmall)
                        Text(MoneyFormatter.format(r.amount), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SuccessGreen)
                    }
                    Text("${r.paymentMethod} · ${DateFormatter.formatDateTime(r.paidAt)}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                }
            }
        }
    }
}

// 69. Debt Reminders
@Composable
fun DebtRemindersScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val open = state.debts.filter { state.debtRemaining(it) > 0L }.sortedBy { it.dueDate }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Qarz eslatmalari", "Muddat bo‘yicha", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(open) { d ->
                val overdue = d.dueDate < System.currentTimeMillis()
                PulDaftarCard(onClick = { onNavigate(Routes.debtDetails(d.id)) }, contentPadding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(d.partyName, style = MaterialTheme.typography.titleSmall)
                        StatusBadge(if (overdue) "Muddati o‘tgan" else DateFormatter.formatDate(d.dueDate), if (overdue) BadgeTone.ERROR else BadgeTone.WARNING)
                    }
                    Text(MoneyFormatter.format(state.debtRemaining(d)), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

// 70. Repayment Details
@Composable
fun RepaymentDetailsScreen(repaymentId: String, state: AppUiState, onBack: () -> Unit) {
    val rep = state.repayments.firstOrNull { it.id == repaymentId }
    val debt = rep?.let { r -> state.debts.firstOrNull { it.id == r.debtId } }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("To‘lov tafsiloti", onBack = onBack)
        if (rep != null) {
            Column(modifier = Modifier.padding(20.dp)) {
                PulDaftarCard {
                    Text(MoneyFormatter.format(rep.amount), style = MaterialTheme.typography.displaySmall, color = SuccessGreen)
                    Spacer(Modifier.height(10.dp))
                    DetailRow("Qarzdor / Hamkor", debt?.partyName ?: "—")
                    DetailRow("Usul", rep.paymentMethod)
                    DetailRow("Sana", DateFormatter.formatDateTime(rep.paidAt))
                    DetailRow("Izoh", rep.note.ifBlank { "—" })
                }
            }
        }
    }
}
