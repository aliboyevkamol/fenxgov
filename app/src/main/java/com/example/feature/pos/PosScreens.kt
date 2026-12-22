package com.example.feature.pos

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.common.DateFormatter
import com.example.core.common.MoneyFormatter
import com.example.core.database.SaleItemEntity
import com.example.core.designsystem.*
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.PosState
import com.example.ui.theme.*

// 26. POS Main
@Composable
fun PosMainScreen(
    state: AppUiState,
    pos: PosState,
    vm: MainViewModel,
    onNavigate: (String) -> Unit
) {
    var selectedCat by remember { mutableStateOf("Barchasi") }
    val categories = remember(state.products) { listOf("Barchasi") + state.products.map { it.category }.distinct() }
    val visibleProducts = state.products.filter { selectedCat == "Barchasi" || it.category == selectedCat }

    Box(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        Column(modifier = Modifier.fillMaxSize()) {
            PulDaftarTopBar(
                title = "POS Kassa",
                subtitle = state.activeBranch?.name ?: "Asosiy filial",
                actions = {
                    IconButton(onClick = { onNavigate(Routes.POS_SEARCH) }) { Icon(Icons.Outlined.Search, contentDescription = "Qidirish") }
                    IconButton(onClick = { onNavigate(Routes.POS_SCANNER) }) { Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Skaner") }
                    IconButton(onClick = { onNavigate(Routes.SALES_HISTORY) }) { Icon(Icons.Outlined.History, contentDescription = "Tarix") }
                }
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { cat ->
                    FilterChip(selected = selectedCat == cat, onClick = { selectedCat = cat }, label = { Text(cat) })
                }
            }
            Spacer(Modifier.height(8.dp))
            if (visibleProducts.isEmpty()) {
                EmptyStateView(
                    title = "Mahsulotlar yo‘q",
                    subtitle = "Sotuvni boshlash uchun avval mahsulot qo‘shing",
                    actionText = "+ Mahsulot qo‘shish",
                    onAction = { onNavigate(Routes.PRODUCT_ADD) }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(156.dp),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 100.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleProducts) { prod ->
                        val stock = state.productStock(prod.id, state.activeBranch?.id)
                        val inCart = pos.cart.firstOrNull { it.product.id == prod.id }?.quantity ?: 0L
                        PulDaftarCard(
                            onClick = { vm.addToCart(prod) },
                            contentPadding = 12.dp,
                            borderColor = if (inCart > 0) PrimaryBlue else BorderBlue
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                StatusBadge("$stock ${prod.unit}", if (stock <= prod.minStock) BadgeTone.WARNING else BadgeTone.NEUTRAL)
                                if (inCart > 0) {
                                    Surface(shape = CircleShape, color = PrimaryBlue) {
                                        Text("$inCart", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(prod.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, color = MainText)
                            Spacer(Modifier.height(6.dp))
                            Text(MoneyFormatter.format(prod.sellingPrice), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                        }
                    }
                }
            }
        }
        // Floating Cart Bar
        if (pos.cart.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onNavigate(Routes.POS_CART) },
                color = PrimaryBlue,
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.ShoppingCart, contentDescription = null, tint = Color.White)
                        Text("${pos.cart.sumOf { it.quantity }} ta mahsulot", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(MoneyFormatter.format(pos.total), color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

// 27. Product Search (POS)
@Composable
fun PosProductSearchScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val results = state.products.filter {
        query.isBlank() || it.name.contains(query, true) || it.sku.contains(query, true) || it.barcode.contains(query, true)
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Mahsulot qidirish", "Nom, SKU yoki shtrix-kod", onBack)
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            PulDaftarTextField(query, { query = it }, "Qidirish...", leadingIcon = Icons.Outlined.Search)
        }
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(results) { p ->
                PulDaftarCard(onClick = { vm.addToCart(p); vm.showToast("${p.name} savatga qo‘shildi") }, contentPadding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                            Text("SKU: ${p.sku.ifBlank { "-" }} · Kod: ${p.barcode.ifBlank { "-" }}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                        }
                        Text(MoneyFormatter.format(p.sellingPrice), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                    }
                }
            }
        }
    }
}

// 28 & 40. Barcode Scanner (CameraX preview + runtime permission + manual lookup fallback)
@Composable
fun BarcodeScannerScreen(
    title: String,
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit,
    onProductFound: (String) -> Unit,
    onCreateWithBarcode: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    var manualCode by remember { mutableStateOf("") }
    var lookupMessage by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title, "EAN-13 · UPC · Code-128 · QR", onBack)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (hasPermission) {
                Box(modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val future = ProcessCameraProvider.getInstance(ctx)
                            future.addListener({
                                runCatching {
                                    val provider = future.get()
                                    val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                                    provider.unbindAll()
                                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    StatusBadge("Kamera faol", BadgeTone.SUCCESS, Modifier.align(Alignment.TopCenter).padding(10.dp))
                }
            } else {
                PulDaftarCard {
                    Text("Kamera ruxsati kerak", style = MaterialTheme.typography.titleMedium)
                    Text("Shtrix-kodni kamera bilan skanerlash uchun ruxsat bering yoki kodni qo‘lda kiriting.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Kamera ruxsatini so‘rash", icon = Icons.Outlined.CameraAlt, onClick = { launcher.launch(Manifest.permission.CAMERA) })
                }
            }

            PulDaftarCard {
                Text("Shtrix-kod bo‘yicha qidirish", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                PulDaftarTextField(manualCode, { manualCode = it }, "Shtrix-kod (masalan: 4600001001015)", leadingIcon = Icons.Outlined.QrCode)
                Spacer(Modifier.height(12.dp))
                PrimaryGradientButton("Katalogdan tekshirish", onClick = {
                    val found = state.products.firstOrNull { it.barcode == manualCode.trim() && manualCode.isNotBlank() }
                    if (found != null) {
                        lookupMessage = null
                        vm.setLastScannedCode(manualCode.trim())
                        onProductFound(found.id)
                    } else if (manualCode.isNotBlank()) {
                        lookupMessage = "Lokal katalogda topilmadi. Tashqi katalog ulanmagan — yangi mahsulot sifatida qo‘shing."
                    }
                })
                if (lookupMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(lookupMessage!!, style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton("Ushbu kod bilan mahsulot yaratish", onClick = {
                        vm.setLastScannedCode(manualCode.trim())
                        onCreateWithBarcode(manualCode.trim())
                    })
                }
            }
        }
    }
}

// 29. Shopping Cart
@Composable
fun PosCartScreen(pos: PosState, vm: MainViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = "Savat",
            subtitle = "${pos.cart.size} xil mahsulot",
            onBack = onBack,
            actions = {
                IconButton(onClick = { onNavigate(Routes.POS_ORDER_SETTINGS) }) { Icon(Icons.Outlined.Tune, contentDescription = "Sozlamalar") }
                IconButton(onClick = { vm.clearCart() }) { Icon(Icons.Outlined.DeleteSweep, contentDescription = "Tozalash", tint = ErrorRed) }
            }
        )
        if (pos.cart.isEmpty()) {
            EmptyStateView("Savat bo‘sh", "Kassadan mahsulot tanlang", actionText = "Kassaga qaytish", onAction = onBack)
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(pos.cart) { line ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(line.product.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text("${MoneyFormatter.format(line.effectiveUnitPrice)} × ${line.quantity}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { vm.updateCartQty(line.product.id, -1) }) {
                                    Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Kamaytirish", tint = ErrorRed)
                                }
                                Text("${line.quantity}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                IconButton(onClick = { vm.updateCartQty(line.product.id, 1) }) {
                                    Icon(Icons.Filled.AddCircleOutline, contentDescription = "Ko‘paytirish", tint = PrimaryBlue)
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Jami: ${MoneyFormatter.format(line.lineTotal)}", style = MaterialTheme.typography.labelLarge, color = PrimaryBlue)
                    }
                }
            }
            Surface(color = SurfaceWhite, shadowElevation = 4.dp) {
                Column(modifier = Modifier.navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.feature.personalfinance.DetailRow("Oraliq jami", MoneyFormatter.format(pos.subtotal))
                    if (pos.orderDiscount > 0) com.example.feature.personalfinance.DetailRow("Chegirma", "-${MoneyFormatter.format(pos.orderDiscount)}")
                    if (pos.taxAmount > 0) com.example.feature.personalfinance.DetailRow("Soliq (${pos.taxPercent}%)", MoneyFormatter.format(pos.taxAmount))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Jami to‘lov", style = MaterialTheme.typography.titleMedium)
                        Text(MoneyFormatter.format(pos.total), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                    }
                    Spacer(Modifier.height(6.dp))
                    PrimaryGradientButton("To‘lovga o‘tish", icon = Icons.Filled.Payment, onClick = { onNavigate(Routes.POS_PAYMENT) }, testTag = "pos_checkout_btn")
                }
            }
        }
    }
}

// 30. Order Settings
@Composable
fun PosOrderSettingsScreen(state: AppUiState, pos: PosState, vm: MainViewModel, onBack: () -> Unit) {
    var discount by remember { mutableStateOf(pos.orderDiscount.toString()) }
    var tax by remember { mutableStateOf(pos.taxPercent.toString()) }
    var custId by remember { mutableStateOf(pos.selectedCustomerId) }
    var custName by remember { mutableStateOf(pos.selectedCustomerName ?: "") }
    var notes by remember { mutableStateOf(pos.notes) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Buyurtma sozlamalari", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                PulDaftarTextField(discount, { discount = it.filter { c -> c.isDigit() } }, "Chegirma (UZS)", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(tax, { tax = it.filter { c -> c.isDigit() } }, "Soliq (%)", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(12.dp))
                Text("Mijoz", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = custId == null, onClick = { custId = null; custName = "" }, label = { Text("Umumiy mijoz") }) }
                    items(state.customers) { c ->
                        FilterChip(selected = custId == c.id, onClick = { custId = c.id; custName = c.name }, label = { Text(c.name) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(notes, { notes = it }, "Izoh")
                Spacer(Modifier.height(16.dp))
                PrimaryGradientButton("Qo‘llash", onClick = {
                    vm.updateOrderSettings(MoneyFormatter.parseAmount(discount) ?: 0L, tax.toIntOrNull() ?: 0, custId, custName.ifBlank { null }, notes)
                    onBack()
                })
            }
        }
    }
}

// 31. Payment
@Composable
fun PosPaymentScreen(state: AppUiState, pos: PosState, vm: MainViewModel, onBack: () -> Unit, onPaid: (String) -> Unit) {
    var method by remember { mutableStateOf("CASH") }
    var paidText by remember { mutableStateOf(pos.total.toString()) }
    var custName by remember { mutableStateOf(pos.selectedCustomerName ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val paidVal = MoneyFormatter.parseAmount(paidText) ?: 0L
    val debt = (pos.total - paidVal).coerceAtLeast(0L)

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("To‘lovni qabul qilish", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                Text("Jami summa", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Text(MoneyFormatter.format(pos.total), style = MaterialTheme.typography.displaySmall, color = PrimaryBlue)
                Spacer(Modifier.height(16.dp))
                Text("To‘lov usuli", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("CASH" to "Naqd", "CARD" to "Karta", "SPLIT" to "Bo‘lib", "CREDIT" to "Nasiya")) { (k, lbl) ->
                        FilterChip(selected = method == k, onClick = {
                            method = k
                            if (k == "CREDIT") paidText = "0" else paidText = pos.total.toString()
                        }, label = { Text(lbl) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(paidText, { paidText = it.filter { c -> c.isDigit() } }, "To‘langan summa (UZS)", keyboardType = KeyboardType.Number)
                if (debt > 0L) {
                    Spacer(Modifier.height(10.dp))
                    StatusBadge("Qolgan nasiya qarz: ${MoneyFormatter.format(debt)}", BadgeTone.WARNING)
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(custName, { custName = it }, "Mijoz ismi (nasiya uchun majburiy)")
                }
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(18.dp))
                PrimaryGradientButton("Savdoni yakunlash", icon = Icons.Filled.CheckCircle, onClick = {
                    vm.updateOrderSettings(pos.orderDiscount, pos.taxPercent, pos.selectedCustomerId, custName.ifBlank { null }, pos.notes)
                    vm.checkout(method, paidVal, onSuccess = { sale -> onPaid(sale.id) }, onError = { error = it })
                }, testTag = "pos_complete_sale_btn")
            }
        }
    }
}

// 32. Successful Sale Receipt
@Composable
fun PosReceiptScreen(saleId: String, state: AppUiState, vm: MainViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val sale = state.sales.firstOrNull { it.id == saleId }
    var items by remember { mutableStateOf<List<SaleItemEntity>>(emptyList()) }
    LaunchedEffect(saleId) { items = vm.repo.getSaleItems(saleId) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Chek", sale?.receiptNo ?: "")
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (sale != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.size(68.dp).clip(CircleShape).background(SuccessSoft), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(40.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Savdo muvaffaqiyatli yakunlandi!", style = MaterialTheme.typography.titleLarge)
                }
                PulDaftarCard {
                    Text(state.activeBusiness?.name ?: "PulDaftar", style = MaterialTheme.typography.titleMedium)
                    Text("${state.activeBranch?.name ?: ""} · ${DateFormatter.formatDateTime(sale.createdAt)}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = BorderBlue)
                    items.forEach { itx ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${itx.productName} ×${itx.quantity}", style = MaterialTheme.typography.bodySmall)
                            Text(MoneyFormatter.format(itx.lineTotal), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = BorderBlue)
                    com.example.feature.personalfinance.DetailRow("Jami", MoneyFormatter.format(sale.totalAmount))
                    com.example.feature.personalfinance.DetailRow("To‘langan (${sale.paymentMethod})", MoneyFormatter.format(sale.paidAmount))
                    if (sale.remainingDebt > 0) com.example.feature.personalfinance.DetailRow("Qarz", MoneyFormatter.format(sale.remainingDebt))
                }
                SecondaryButton("Chekni ulashish", icon = Icons.Outlined.Share, onClick = {
                    val receiptText = buildString {
                        appendLine("CHEK ${sale.receiptNo}")
                        appendLine(state.activeBusiness?.name ?: "PulDaftar")
                        appendLine(DateFormatter.formatDateTime(sale.createdAt))
                        appendLine("-----------------")
                        items.forEach { appendLine("${it.productName} x${it.quantity} = ${MoneyFormatter.format(it.lineTotal)}") }
                        appendLine("-----------------")
                        appendLine("JAMI: ${MoneyFormatter.format(sale.totalAmount)}")
                        appendLine("To‘landi: ${MoneyFormatter.format(sale.paidAmount)} (${sale.paymentMethod})")
                    }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, receiptText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Chekni ulashish"))
                })
                PrimaryGradientButton("Kassaga qaytish", onClick = onDone)
            }
        }
    }
}

// 33. Sales History
@Composable
fun SalesHistoryScreen(state: AppUiState, onBack: () -> Unit, onOpenSale: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Savdo tarixi", "${state.sales.size} ta chek", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.sales.isEmpty()) {
                item { EmptyStateView("Cheklar yo‘q", "Birinchi savdoni amalga oshiring") }
            } else {
                items(state.sales) { sale ->
                    PulDaftarCard(onClick = { onOpenSale(sale.id) }, contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(sale.receiptNo, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            StatusBadge(sale.status, if (sale.status == "COMPLETED") BadgeTone.SUCCESS else BadgeTone.ERROR)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${sale.customerName ?: "Umumiy mijoz"} · ${sale.paymentMethod}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                            Text(MoneyFormatter.format(sale.totalAmount), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                        }
                        Text(DateFormatter.formatDateTime(sale.createdAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
            }
        }
    }
}

// 34. Sale Details (with real Refund workflow)
@Composable
fun SaleDetailsScreen(saleId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val sale = state.sales.firstOrNull { it.id == saleId }
    var items by remember { mutableStateOf<List<SaleItemEntity>>(emptyList()) }
    LaunchedEffect(saleId) { items = vm.repo.getSaleItems(saleId) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Savdo tafsilotlari", sale?.receiptNo ?: "", onBack)
        if (sale != null) {
            Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PulDaftarCard {
                    StatusBadge(sale.status, if (sale.status == "COMPLETED") BadgeTone.SUCCESS else BadgeTone.ERROR)
                    Spacer(Modifier.height(8.dp))
                    Text(MoneyFormatter.format(sale.totalAmount), style = MaterialTheme.typography.displaySmall, color = MainText)
                    Spacer(Modifier.height(10.dp))
                    com.example.feature.personalfinance.DetailRow("Kassir", sale.cashierName)
                    com.example.feature.personalfinance.DetailRow("Mijoz", sale.customerName ?: "Umumiy")
                    com.example.feature.personalfinance.DetailRow("To‘lov usuli", sale.paymentMethod)
                    com.example.feature.personalfinance.DetailRow("To‘langan", MoneyFormatter.format(sale.paidAmount))
                    com.example.feature.personalfinance.DetailRow("Qarz", MoneyFormatter.format(sale.remainingDebt))
                    com.example.feature.personalfinance.DetailRow("Sana", DateFormatter.formatDateTime(sale.createdAt))
                }
                PulDaftarCard {
                    Text("Mahsulotlar", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    items.forEach {
                        com.example.feature.personalfinance.DetailRow("${it.productName} ×${it.quantity}", MoneyFormatter.format(it.lineTotal))
                    }
                }
                if (sale.status == "COMPLETED") {
                    OutlinedButton(
                        onClick = { vm.refundSale(sale.id) { msg -> vm.showToast(msg) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
                    ) {
                        Icon(Icons.Outlined.Undo, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Savdoni qaytarish (Refund)")
                    }
                }
            }
        }
    }
}
