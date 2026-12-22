package com.example.feature.business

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.common.MoneyFormatter
import com.example.core.designsystem.*
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// Optional Business Creation with 3 Operating Modes & Modular Feature Switches
@Composable
fun CreateBusinessScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onCreated: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var bizType by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("SIMPLE_ACCOUNTING") }
    var posEnabled by remember { mutableStateOf(false) }
    var inventoryEnabled by remember { mutableStateOf(false) }
    var servicesEnabled by remember { mutableStateOf(false) }
    var debtsEnabled by remember { mutableStateOf(true) }
    var employeesEnabled by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun applyModePreset(selected: String) {
        mode = selected
        when (selected) {
            "SIMPLE_ACCOUNTING" -> {
                posEnabled = false; inventoryEnabled = false; servicesEnabled = false; debtsEnabled = true; employeesEnabled = true
            }
            "RETAIL_POS" -> {
                posEnabled = true; inventoryEnabled = true; servicesEnabled = false; debtsEnabled = true; employeesEnabled = true
            }
            "SERVICE_BUSINESS" -> {
                posEnabled = false; inventoryEnabled = false; servicesEnabled = true; debtsEnabled = true; employeesEnabled = true
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Yangi biznes yaratish", "Kerakli rejimni tanlang", onBack)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PulDaftarCard {
                Text("Biznes ma’lumotlari", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(name, { name = it }, "Biznes nomi", leadingIcon = Icons.Outlined.Storefront, testTag = "create_biz_name")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(bizType, { bizType = it }, "Soha (ixtiyoriy: do‘kon, kafe, salon...)")
            }

            Text("Ishlash rejimi", style = MaterialTheme.typography.titleMedium, color = MainText)
            ModeSelectionCard(
                selected = mode == "SIMPLE_ACCOUNTING",
                icon = Icons.Outlined.AccountBalance,
                title = "Oddiy biznes hisobi",
                subtitle = "Kirim, chiqim, kassa, qarzlar va hisobotlar. Ombor va kassa (POS) shart emas.",
                onClick = { applyModePreset("SIMPLE_ACCOUNTING") }
            )
            ModeSelectionCard(
                selected = mode == "RETAIL_POS",
                icon = Icons.Outlined.PointOfSale,
                title = "Savdo, Ombor va Kassa (POS)",
                subtitle = "Mahsulotlar, shtrix-kod, FEFO ombor, POS kassa, cheklar va xaridlar.",
                onClick = { applyModePreset("RETAIL_POS") }
            )
            ModeSelectionCard(
                selected = mode == "SERVICE_BUSINESS",
                icon = Icons.Outlined.Handyman,
                title = "Xizmat ko‘rsatish biznesi",
                subtitle = "Xizmatlar katalogi, narxlar, mijozlar, buyurtmalar va moliyaviy nazorat.",
                onClick = { applyModePreset("SERVICE_BUSINESS") }
            )

            PulDaftarCard {
                Text("Yoqiladigan modullar", style = MaterialTheme.typography.titleMedium)
                ModuleSwitchRow("POS Kassa", posEnabled) { posEnabled = it }
                ModuleSwitchRow("Mahsulot va Ombor", inventoryEnabled) { inventoryEnabled = it }
                ModuleSwitchRow("Xizmatlar katalogi", servicesEnabled) { servicesEnabled = it }
                ModuleSwitchRow("Qarzlar boshqaruvi", debtsEnabled) { debtsEnabled = it }
                ModuleSwitchRow("Xodimlar va rollar", employeesEnabled) { employeesEnabled = it }
            }

            if (error != null) Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)

            PrimaryGradientButton(
                text = "Biznesni yaratish",
                icon = Icons.Filled.Check,
                onClick = {
                    vm.createBusiness(name, bizType, mode, posEnabled, inventoryEnabled, servicesEnabled, debtsEnabled, employeesEnabled) { ok, msg ->
                        if (ok) onCreated() else error = msg
                    }
                },
                testTag = "create_biz_submit"
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ModeSelectionCard(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    PulDaftarCard(
        onClick = onClick,
        borderColor = if (selected) PrimaryBlue else BorderBlue,
        containerColor = if (selected) InfoBlueSoft else SurfaceWhite,
        contentPadding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = if (selected) PrimaryBlue else SecondaryText, modifier = Modifier.size(26.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MainText)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
            }
            if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = PrimaryBlue)
        }
    }
}

@Composable
private fun ModuleSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MainText)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// Multi-Business & Personal Context Switcher
@Composable
fun BusinessSwitcherScreen(
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenPersonal: () -> Unit,
    onOpenBusiness: () -> Unit,
    onCreateBusiness: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Ish muhitini tanlang", "Shaxsiy va biznes alohida saqlanadi", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PulDaftarCard(
                    onClick = { vm.setMode("PERSONAL"); onOpenPersonal() },
                    borderColor = if (state.prefs.activeMode == "PERSONAL") PrimaryBlue else BorderBlue
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = PrimaryBlue)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Shaxsiy moliya", style = MaterialTheme.typography.titleMedium)
                            Text("Faqat sizga tegishli · Biznesdan alohida", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        if (state.prefs.activeMode == "PERSONAL") Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = PrimaryBlue)
                    }
                }
            }
            item { SectionHeader("Bizneslaringiz (${state.businesses.size})") }
            items(state.businesses) { biz ->
                val selected = state.prefs.activeMode == "BUSINESS" && state.activeBusiness?.id == biz.id
                PulDaftarCard(
                    onClick = { vm.switchBusiness(biz); onOpenBusiness() },
                    borderColor = if (selected) PrimaryBlue else BorderBlue
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Storefront, contentDescription = null, tint = DarkBlue)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(biz.name, style = MaterialTheme.typography.titleMedium)
                            val modeLabel = when (biz.operatingMode) {
                                "SIMPLE_ACCOUNTING" -> "Oddiy hisob"
                                "SERVICE_BUSINESS" -> "Xizmat biznesi"
                                else -> "Savdo va POS"
                            }
                            Text("$modeLabel · ${biz.currency}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = PrimaryBlue)
                    }
                }
            }
            item {
                Spacer(Modifier.height(6.dp))
                PrimaryGradientButton("+ Yangi biznes yaratish", icon = Icons.Filled.AddBusiness, onClick = onCreateBusiness)
            }
        }
    }
}

// Service Business Catalog
@Composable
fun ServicesCatalogScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var orderForService by remember { mutableStateOf<com.example.core.database.ServiceItemEntity?>(null) }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xizmatlar katalogi", state.activeBusiness?.name, onBack, actions = {
            IconButton(onClick = { showAdd = true }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
        })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.services.isEmpty()) {
                item {
                    PulDaftarCard {
                        EmptyStateView("Xizmatlar yo‘q", "Ko‘rsatiladigan xizmatlar va narxlarni qo‘shing", actionText = "+ Xizmat qo‘shish", onAction = { showAdd = true })
                    }
                }
            } else {
                items(state.services) { srv ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(srv.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text("${srv.category} · ${srv.durationMinutes} daqiqa", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(MoneyFormatter.format(srv.price), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                                TextButton(onClick = { orderForService = srv }) { Text("Buyurtma +") }
                            }
                        }
                    }
                }
            }

            if (state.serviceOrders.isNotEmpty()) {
                item { SectionHeader("Buyurtmalar (${state.serviceOrders.size})") }
                items(state.serviceOrders) { ord ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ord.serviceName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(ord.customerName.ifBlank { "Mijoz ko‘rsatilmagan" }, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(MoneyFormatter.format(ord.amount), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                if (ord.status == "OPEN") {
                                    TextButton(onClick = { vm.completeServiceOrder(ord.id) { msg -> vm.showToast(msg) } }) {
                                        Text("Yakunlash", color = SuccessGreen)
                                    }
                                } else {
                                    StatusBadge("Yakunlangan", BadgeTone.SUCCESS)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    orderForService?.let { srv ->
        var customer by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf(srv.price.toString()) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { orderForService = null },
            title = { Text("Yangi buyurtma: ${srv.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(customer, { customer = it }, "Mijoz ismi")
                    PulDaftarTextField(amount, { amount = it.filter { c -> c.isDigit() } }, "Summa (UZS)", keyboardType = KeyboardType.Number)
                    PulDaftarTextField(note, { note = it }, "Izoh")
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.createServiceOrder(srv, srv.name, customer, MoneyFormatter.parseAmount(amount) ?: 0L, note) { ok, msg ->
                        if (ok) { orderForService = null; vm.showToast("Buyurtma yaratildi") } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("Yaratish") }
            },
            dismissButton = { TextButton(onClick = { orderForService = null }) { Text("Bekor") } }
        )
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf("Xizmatlar") }
        var price by remember { mutableStateOf("") }
        var dur by remember { mutableStateOf("30") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Yangi xizmat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(name, { name = it }, "Xizmat nomi")
                    PulDaftarTextField(cat, { cat = it }, "Kategoriya")
                    PulDaftarTextField(price, { price = it.filter { c -> c.isDigit() } }, "Narxi (UZS)", keyboardType = KeyboardType.Number)
                    PulDaftarTextField(dur, { dur = it.filter { c -> c.isDigit() } }, "Davomiyligi (daqiqa)", keyboardType = KeyboardType.Number)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveServiceItem(name, cat, MoneyFormatter.parseAmount(price) ?: 0L, dur.toIntOrNull() ?: 30, "") { ok, msg ->
                        if (ok) { showAdd = false; vm.showToast("Xizmat qo‘shildi") } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("Saqlash") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Bekor") } }
        )
    }
}
