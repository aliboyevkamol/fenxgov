package com.example.feature.operations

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
import com.example.core.database.PurchaseItemEntity
import com.example.core.designsystem.*
import com.example.core.domain.PurchaseLineInput
import com.example.feature.personalfinance.DetailRow
import com.example.feature.personalfinance.TransactionRowCard
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// 44. Operations Dashboard
@Composable
fun OperationsDashboardScreen(state: AppUiState, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Amallar va xaridlar", state.activeBusiness?.name)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(Icons.Outlined.TrendingUp, "Kirim", { onNavigate(Routes.BIZ_ADD_INCOME) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.TrendingDown, "Chiqim", { onNavigate(Routes.BIZ_ADD_EXPENSE) }, ErrorRed, ErrorSoft, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.AddShoppingCart, "Xarid", { onNavigate(Routes.PURCHASE_NEW) }, PrimaryBlue, SecondarySurface, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.Payments, "To‘lov", { onNavigate(Routes.SUPPLIER_PAYMENT) }, WarningAmber, WarningSoft, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricKpiCard("Xaridlar", "${state.purchases.size} ta", Icons.Outlined.ShoppingCart, PrimaryBlue, SecondarySurface, onClick = { onNavigate(Routes.PURCHASE_HISTORY) }, modifier = Modifier.weight(1f))
                    MetricKpiCard("Ta’minotchi qarz", MoneyFormatter.formatCompact(state.totalPayables), Icons.Outlined.LocalShipping, ErrorRed, ErrorSoft, onClick = { onNavigate(Routes.DEBTS_PAYABLE) }, modifier = Modifier.weight(1f))
                }
            }
            item { SectionHeader("Barcha biznes amallari", "Hammasi", { onNavigate(Routes.OPS_ALL) }) }
            if (state.businessTransactions.isEmpty()) {
                item { EmptyStateView("Amallar hali yo‘q", "Kirim, chiqim yoki xarid qo‘shing") }
            } else {
                items(state.businessTransactions.take(8)) { tx ->
                    TransactionRowCard(tx) { onNavigate(Routes.opsDetails(tx.id)) }
                }
            }
        }
    }
}

// 45. All Operations
@Composable
fun AllOperationsScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var filterType by remember { mutableStateOf("ALL") }
    val list = state.businessTransactions.filter { filterType == "ALL" || it.type == filterType }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Barcha amallar", "${list.size} ta yozuv", onBack)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("ALL" to "Barchasi", "INCOME" to "Kirim", "EXPENSE" to "Chiqim", "REFUND" to "Qaytarish")) { (k, l) ->
                FilterChip(selected = filterType == k, onClick = { filterType = k }, label = { Text(l) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { tx -> TransactionRowCard(tx) { onNavigate(Routes.opsDetails(tx.id)) } }
        }
    }
}

// 48. New Purchase
@Composable
fun NewPurchaseScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var selectedSupId by remember { mutableStateOf(state.suppliers.firstOrNull()?.id) }
    var supName by remember { mutableStateOf(state.suppliers.firstOrNull()?.name ?: "") }
    var selectedProdId by remember { mutableStateOf(state.products.firstOrNull()?.id ?: "") }
    var qtyText by remember { mutableStateOf("10") }
    var costText by remember { mutableStateOf(state.products.firstOrNull()?.purchasePrice?.toString() ?: "0") }
    var discountText by remember { mutableStateOf("0") }
    var paidText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf<List<PurchaseLineInput>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    val subtotal = lines.sumOf { it.lineTotal }
    val discount = MoneyFormatter.parseAmount(discountText) ?: 0L
    val total = (subtotal - discount).coerceAtLeast(0L)

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Yangi xarid", "Ombor va qarzga ulanadi", onBack)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                Text("Ta’minotchi", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                if (state.suppliers.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.suppliers) { s ->
                            FilterChip(selected = selectedSupId == s.id, onClick = { selectedSupId = s.id; supName = s.name }, label = { Text(s.name) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                PulDaftarTextField(supName, { supName = it }, "Ta’minotchi nomi")
            }

            PulDaftarCard {
                Text("Mahsulot qo‘shish", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.products) { p ->
                        FilterChip(selected = selectedProdId == p.id, onClick = { selectedProdId = p.id; costText = p.purchasePrice.toString() }, label = { Text(p.name) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(qtyText, { qtyText = it.filter { c -> c.isDigit() } }, "Miqdor", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    PulDaftarTextField(costText, { costText = it.filter { c -> c.isDigit() } }, "Tannarx", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton("+ Ro‘yxatga qo‘shish", onClick = {
                    val prod = state.products.firstOrNull { it.id == selectedProdId } ?: return@SecondaryButton
                    val q = MoneyFormatter.parseAmount(qtyText) ?: 0L
                    val c = MoneyFormatter.parseAmount(costText) ?: 0L
                    if (q > 0) lines = lines + PurchaseLineInput(prod, q, c)
                })
                if (lines.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    lines.forEach { ln ->
                        DetailRow("${ln.product.name} ×${ln.quantity}", MoneyFormatter.format(ln.lineTotal))
                    }
                }
            }

            PulDaftarCard {
                PulDaftarTextField(discountText, { discountText = it.filter { c -> c.isDigit() } }, "Chegirma (UZS)", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(10.dp))
                Text("Jami xarid: ${MoneyFormatter.format(total)}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(paidText, { paidText = it.filter { c -> c.isDigit() } }, "To‘langan summa (bo‘sh = nasiya)", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(notes, { notes = it }, "Izoh")
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Xaridni saqlash", onClick = {
                    val paid = MoneyFormatter.parseAmount(paidText) ?: 0L
                    vm.createPurchase(selectedSupId, supName, lines, discount, paid, notes) { ok, msg ->
                        if (ok) { vm.showToast("Xarid saqlandi va omborga qo‘shildi"); onBack() } else error = msg
                    }
                })
            }
        }
    }
}

// 49. Purchase History
@Composable
fun PurchaseHistoryScreen(state: AppUiState, onBack: () -> Unit, onOpenPurchase: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xaridlar tarixi", "${state.purchases.size} ta xarid", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.purchases.isEmpty()) {
                item { EmptyStateView("Xaridlar yo‘q", "Ta’minotchilardan birinchi xaridni yarating") }
            } else {
                items(state.purchases) { p ->
                    PulDaftarCard(onClick = { onOpenPurchase(p.id) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(p.supplierName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            StatusBadge(p.status, if (p.status == "PAID") BadgeTone.SUCCESS else if (p.status == "PARTIAL") BadgeTone.WARNING else BadgeTone.ERROR)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Jami: ${MoneyFormatter.format(p.totalAmount)} · To‘langan: ${MoneyFormatter.format(p.paidAmount)}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        Text(DateFormatter.formatDateTime(p.createdAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
            }
        }
    }
}

// 50. Purchase Details
@Composable
fun PurchaseDetailsScreen(purchaseId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val purchase = state.purchases.firstOrNull { it.id == purchaseId }
    var items by remember { mutableStateOf<List<PurchaseItemEntity>>(emptyList()) }
    LaunchedEffect(purchaseId) { items = vm.repo.getPurchaseItems(purchaseId) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xarid tafsilotlari", purchase?.supplierName ?: "", onBack)
        if (purchase != null) {
            Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PulDaftarCard {
                    StatusBadge(purchase.status, if (purchase.status == "PAID") BadgeTone.SUCCESS else BadgeTone.WARNING)
                    Spacer(Modifier.height(8.dp))
                    Text(MoneyFormatter.format(purchase.totalAmount), style = MaterialTheme.typography.displaySmall)
                    DetailRow("To‘langan", MoneyFormatter.format(purchase.paidAmount))
                    DetailRow("Qolgan qarz", MoneyFormatter.format(purchase.remainingPayable))
                    DetailRow("Sana", DateFormatter.formatDateTime(purchase.createdAt))
                }
                PulDaftarCard {
                    Text("Mahsulotlar", style = MaterialTheme.typography.titleMedium)
                    items.forEach { DetailRow("${it.productName} ×${it.quantity}", MoneyFormatter.format(it.lineTotal)) }
                }
            }
        }
    }
}

// 51. Supplier Payment
@Composable
fun SupplierPaymentScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val payables = state.debts.filter { it.debtType == "PAYABLE" && state.debtRemaining(it) > 0L }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Ta’minotchiga to‘lov", "${payables.size} ta ochiq qarz", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (payables.isEmpty()) {
                item { EmptyStateView("Qarzlar yo‘q", "Barcha ta’minotchilar bilan hisob-kitob qilingan") }
            } else {
                items(payables) { d ->
                    PulDaftarCard(onClick = { onNavigate(Routes.debtRepay(d.id)) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.partyName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text("Muddat: ${DateFormatter.formatDate(d.dueDate)}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            }
                            Text(MoneyFormatter.format(state.debtRemaining(d)), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = ErrorRed)
                        }
                    }
                }
            }
        }
    }
}
