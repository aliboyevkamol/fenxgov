package com.example.feature.inventory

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
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// 35. Inventory Dashboard
@Composable
fun InventoryDashboardScreen(state: AppUiState, onNavigate: (String) -> Unit) {
    val totalStockValue = state.products.sumOf { p -> state.productStock(p.id, state.activeBranch?.id) * p.purchasePrice }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = "Ombor",
            subtitle = state.activeBranch?.name ?: "Asosiy filial",
            actions = {
                IconButton(onClick = { onNavigate(Routes.INV_SCANNER) }) { Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Skaner") }
                IconButton(onClick = { onNavigate(Routes.PRODUCT_ADD) }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
            }
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricKpiCard("Mahsulotlar", "${state.products.size} xil", Icons.Outlined.Inventory2, PrimaryBlue, SecondarySurface, modifier = Modifier.weight(1f))
                    MetricKpiCard("Ombor qiymati", MoneyFormatter.formatCompact(totalStockValue), Icons.Outlined.Savings, SuccessGreen, SuccessSoft, modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(Icons.Outlined.AddBox, "Mahsulot", { onNavigate(Routes.PRODUCT_ADD) }, PrimaryBlue, SecondarySurface, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.Input, "Kirim", { onNavigate(Routes.STOCK_IN) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.Output, "Chiqim", { onNavigate(Routes.STOCK_OUT) }, ErrorRed, ErrorSoft, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.History, "Harakat", { onNavigate(Routes.STOCK_MOVEMENTS) }, DarkBlue, SecondarySurface, Modifier.weight(1f))
                }
            }
            item { SectionHeader("Mahsulotlar katalogi", "Barchasi", { onNavigate(Routes.PRODUCT_LIST) }) }
            if (state.products.isEmpty()) {
                item {
                    PulDaftarCard {
                        EmptyStateView("Mahsulotlar yo‘q", "Birinchi mahsulotingizni katalogga qo‘shing", actionText = "+ Mahsulot qo‘shish", onAction = { onNavigate(Routes.PRODUCT_ADD) })
                    }
                }
            } else {
                items(state.products.take(10)) { p ->
                    val qty = state.productStock(p.id, state.activeBranch?.id)
                    PulDaftarCard(onClick = { onNavigate(Routes.productDetails(p.id)) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text("${p.category} · ${MoneyFormatter.format(p.sellingPrice)}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                            }
                            StatusBadge("$qty ${p.unit}", if (qty <= p.minStock) BadgeTone.WARNING else BadgeTone.SUCCESS)
                        }
                    }
                }
            }
        }
    }
}

// 36. Product List
@Composable
fun ProductListScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = state.products.filter { query.isBlank() || it.name.contains(query, true) || it.sku.contains(query, true) }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Mahsulotlar ro‘yxati", "${filtered.size} xil", onBack, actions = {
            IconButton(onClick = { onNavigate(Routes.PRODUCT_ADD) }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
        })
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            PulDaftarTextField(query, { query = it }, "Qidirish...", leadingIcon = Icons.Outlined.Search)
        }
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtered) { p ->
                val qty = state.productStock(p.id, state.activeBranch?.id)
                PulDaftarCard(onClick = { onNavigate(Routes.productDetails(p.id)) }, contentPadding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                            Text("Sotish: ${MoneyFormatter.format(p.sellingPrice)} · Tannarx: ${MoneyFormatter.format(p.purchasePrice)}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                        }
                        StatusBadge("$qty ${p.unit}", if (qty <= p.minStock) BadgeTone.WARNING else BadgeTone.INFO)
                    }
                }
            }
        }
    }
}

// 37 & 39. Add / Edit Product
@Composable
fun ProductFormScreen(
    existingId: String?,
    prefilledBarcode: String = "",
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val existing = existingId?.let { id -> state.products.firstOrNull { it.id == id } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var sku by remember { mutableStateOf(existing?.sku ?: "") }
    var barcode by remember { mutableStateOf(existing?.barcode ?: prefilledBarcode) }
    var category by remember { mutableStateOf(existing?.category ?: "Oziq-ovqat") }
    var desc by remember { mutableStateOf(existing?.description ?: "") }
    var buyPrice by remember { mutableStateOf(existing?.purchasePrice?.toString() ?: "") }
    var sellPrice by remember { mutableStateOf(existing?.sellingPrice?.toString() ?: "") }
    var unit by remember { mutableStateOf(existing?.unit ?: "dona") }
    var minStock by remember { mutableStateOf(existing?.minStock?.toString() ?: "5") }
    var initialStock by remember { mutableStateOf("0") }
    var trackExpiry by remember { mutableStateOf(existing?.trackExpiry ?: false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (existing == null) "Yangi mahsulot" else "Mahsulotni tahrirlash", onBack = onBack)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                PulDaftarTextField(name, { name = it }, "Mahsulot nomi", leadingIcon = Icons.Outlined.Inventory2, testTag = "product_name_input")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(sku, { sku = it }, "SKU", modifier = Modifier.weight(1f))
                    PulDaftarTextField(barcode, { barcode = it }, "Shtrix-kod", modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(category, { category = it }, "Kategoriya")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(buyPrice, { buyPrice = it.filter { c -> c.isDigit() } }, "Tannarx (UZS)", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    PulDaftarTextField(sellPrice, { sellPrice = it.filter { c -> c.isDigit() } }, "Sotish (UZS)", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f), testTag = "product_price_input")
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(unit, { unit = it }, "O‘lchov birligi", modifier = Modifier.weight(1f))
                    PulDaftarTextField(minStock, { minStock = it.filter { c -> c.isDigit() } }, "Min. qoldiq", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
                if (existing == null) {
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(initialStock, { initialStock = it.filter { c -> c.isDigit() } }, "Boshlang‘ich qoldiq", keyboardType = KeyboardType.Number)
                }
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(desc, { desc = it }, "Tavsif (ixtiyoriy)", singleLine = false)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Yaroqlilik muddatini kuzatish (FEFO)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = trackExpiry, onCheckedChange = { trackExpiry = it })
                }
                if (error != null) {
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Saqlash", onClick = {
                    vm.saveProduct(
                        existingId = existingId, name = name, sku = sku, barcode = barcode,
                        category = category, description = desc,
                        purchasePrice = MoneyFormatter.parseAmount(buyPrice) ?: 0L,
                        sellingPrice = MoneyFormatter.parseAmount(sellPrice) ?: 0L,
                        unit = unit, minStock = MoneyFormatter.parseAmount(minStock) ?: 5L,
                        trackExpiry = trackExpiry,
                        initialStock = MoneyFormatter.parseAmount(initialStock) ?: 0L
                    ) { ok, msg ->
                        if (ok) { vm.showToast("Saqlandi"); onBack() } else error = msg
                    }
                }, testTag = "product_save_btn")
            }
        }
    }
}

// 38. Product Details
@Composable
fun ProductDetailsScreen(productId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val p = state.products.firstOrNull { it.id == productId }
    val qty = p?.let { state.productStock(it.id, state.activeBranch?.id) } ?: 0L
    val batches = state.batches.filter { it.productId == productId && it.qtyRemaining > 0 }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Mahsulot ma’lumoti", p?.category ?: "", onBack, actions = {
            if (p != null) {
                IconButton(onClick = { onNavigate(Routes.productEdit(p.id)) }) { Icon(Icons.Outlined.Edit, contentDescription = "Tahrirlash") }
            }
        })
        if (p != null) {
            LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    PulDaftarCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                            StatusBadge("$qty ${p.unit}", if (qty <= p.minStock) BadgeTone.WARNING else BadgeTone.SUCCESS)
                        }
                        Spacer(Modifier.height(10.dp))
                        com.example.feature.personalfinance.DetailRow("Sotish narxi", MoneyFormatter.format(p.sellingPrice))
                        com.example.feature.personalfinance.DetailRow("Tannarx", MoneyFormatter.format(p.purchasePrice))
                        com.example.feature.personalfinance.DetailRow("SKU", p.sku.ifBlank { "—" })
                        com.example.feature.personalfinance.DetailRow("Shtrix-kod", p.barcode.ifBlank { "—" })
                        com.example.feature.personalfinance.DetailRow("Min. qoldiq", "${p.minStock} ${p.unit}")
                        com.example.feature.personalfinance.DetailRow("FEFO kuzatuv", if (p.trackExpiry) "Yoqilgan" else "O‘chirilgan")
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryButton("Kirim", icon = Icons.Outlined.Input, onClick = { onNavigate(Routes.STOCK_IN) }, modifier = Modifier.weight(1f))
                        SecondaryButton("Chiqim", icon = Icons.Outlined.Output, onClick = { onNavigate(Routes.STOCK_OUT) }, modifier = Modifier.weight(1f))
                    }
                }
                item { SectionHeader("Faol partiyalar (FEFO tartibi)") }
                items(batches) { b ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(b.batchCode, style = MaterialTheme.typography.titleSmall)
                            Text("${b.qtyRemaining} / ${b.qtyInitial}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                        }
                        Text("Muddati: ${b.expiryDate?.let { DateFormatter.formatDate(it) } ?: "Belgilanmagan"}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
                item {
                    TextButton(onClick = { vm.archiveProduct(p.id); onBack() }) {
                        Text("Mahsulotni arxivlash", color = ErrorRed)
                    }
                }
            }
        }
    }
}

// 41 & 42. Stock In / Stock Out (FEFO)
@Composable
fun StockMovementFormScreen(isIn: Boolean, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var selectedProdId by remember { mutableStateOf(state.products.firstOrNull()?.id ?: "") }
    val selectedProd = state.products.firstOrNull { it.id == selectedProdId }
    var qty by remember { mutableStateOf("1") }
    var unitCost by remember { mutableStateOf(selectedProd?.purchasePrice?.toString() ?: "0") }
    var daysExpiry by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (isIn) "Ombor kirim" else "Ombor chiqim (FEFO)", state.activeBranch?.name, onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                Text("Mahsulotni tanlang", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.products) { p ->
                        FilterChip(selected = selectedProdId == p.id, onClick = { selectedProdId = p.id; unitCost = p.purchasePrice.toString() }, label = { Text(p.name) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(qty, { qty = it.filter { c -> c.isDigit() } }, "Miqdor", keyboardType = KeyboardType.Number)
                if (isIn) {
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(unitCost, { unitCost = it.filter { c -> c.isDigit() } }, "Birlik tannarxi (UZS)", keyboardType = KeyboardType.Number)
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(daysExpiry, { daysExpiry = it.filter { c -> c.isDigit() } }, "Yaroqlilik muddati (necha kundan keyin)", keyboardType = KeyboardType.Number)
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(supplier, { supplier = it }, "Ta’minotchi")
                }
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(note, { note = it }, "Izoh")
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryGradientButton(if (isIn) "Kirimni tasdiqlash" else "Chiqimni tasdiqlash", onClick = {
                    val prod = selectedProd ?: return@PrimaryGradientButton
                    val q = MoneyFormatter.parseAmount(qty) ?: 0L
                    if (isIn) {
                        val exp = daysExpiry.toLongOrNull()?.let { System.currentTimeMillis() + it * 86_400_000L }
                        vm.stockIn(prod, q, MoneyFormatter.parseAmount(unitCost) ?: 0L, exp, supplier, note) { ok, msg ->
                            if (ok) { vm.showToast("Kirim saqlandi"); onBack() } else error = msg
                        }
                    } else {
                        vm.stockOut(prod, q, note) { ok, msg ->
                            if (ok) { vm.showToast("Chiqim (FEFO) bajarildi"); onBack() } else error = msg
                        }
                    }
                })
            }
        }
    }
}

// 43. Inventory Movement History
@Composable
fun StockMovementsHistoryScreen(state: AppUiState, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Ombor harakatlari", "${state.movements.size} ta yozuv", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.movements.isEmpty()) {
                item { EmptyStateView("Harakatlar yo‘q", "Kirim, chiqim va savdolar shu yerda qayd etiladi") }
            } else {
                items(state.movements) { m ->
                    val isPlus = m.type == "IN" || m.type == "PURCHASE" || m.type == "RETURN"
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.productName, style = MaterialTheme.typography.titleSmall)
                                Text("${m.note} · ${DateFormatter.formatDateTime(m.createdAt)}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            }
                            StatusBadge("${if (isPlus) "+" else "-"}${m.quantity} (${m.type})", if (isPlus) BadgeTone.SUCCESS else BadgeTone.ERROR)
                        }
                    }
                }
            }
        }
    }
}
