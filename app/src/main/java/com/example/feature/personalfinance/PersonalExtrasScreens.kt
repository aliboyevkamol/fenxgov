package com.example.feature.personalfinance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.common.DateFormatter
import com.example.core.common.MoneyFormatter
import com.example.core.database.SavingsGoalEntity
import com.example.core.designsystem.*
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// Personal Budgets (Monthly & Category Limits)
@Composable
fun PersonalBudgetsScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = "Byudjet",
            subtitle = "Oylik va kategoriya limitlari",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showAdd = true }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
            }
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.budgets.isEmpty()) {
                item {
                    PulDaftarCard {
                        EmptyStateView(
                            title = "Byudjet belgilanmagan",
                            subtitle = "Xarajatlaringizni nazorat qilish uchun oylik yoki kategoriya limitini yarating.",
                            icon = Icons.Outlined.PieChart,
                            actionText = "+ Byudjet qo‘shish",
                            onAction = { showAdd = true }
                        )
                    }
                }
            } else {
                items(state.budgets) { b ->
                    val prog = state.budgetProgress(b)
                    val barColor = if (prog.isExceeded) ErrorRed else if (prog.percentUsed >= 80) WarningAmber else SuccessGreen
                    PulDaftarCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(b.name, style = MaterialTheme.typography.titleMedium, color = MainText)
                                Text("${b.categoryName ?: "Umumiy byudjet"} · ${b.periodMonth}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                            }
                            StatusBadge(
                                if (prog.isExceeded) "Limitdan oshdi (${prog.percentUsed}%)" else "${prog.percentUsed}% ishlatildi",
                                if (prog.isExceeded) BadgeTone.ERROR else if (prog.percentUsed >= 80) BadgeTone.WARNING else BadgeTone.SUCCESS
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { (prog.percentUsed / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = barColor,
                            trackColor = SecondarySurface
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Sarflandi: ${MoneyFormatter.format(prog.spent)}", style = MaterialTheme.typography.bodySmall, color = MainText)
                            Text("Limit: ${MoneyFormatter.format(b.limitAmount)}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        Text(
                            text = if (prog.remaining >= 0) "Qoldi: ${MoneyFormatter.format(prog.remaining)}" else "Ortiqcha: ${MoneyFormatter.format(-prog.remaining)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = barColor
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { vm.deleteBudget(b.id) }) { Text("O‘chirish", color = ErrorRed) }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("") }
        var limit by remember { mutableStateOf("") }
        val presets = listOf("", "Oziq-ovqat", "Transport", "Kommunal", "Sog‘liq", "Ta’lim") + state.customCategories.filter { it.type == "EXPENSE" }.map { it.name }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Yangi byudjet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(name, { name = it }, "Byudjet nomi (masalan: Oylik)")
                    Text("Kategoriya (bo‘sh = umumiy)", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(presets.distinct()) { c ->
                            FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c.ifBlank { "Umumiy" }) })
                        }
                    }
                    PulDaftarTextField(limit, { limit = it.filter { ch -> ch.isDigit() } }, "Limit summa (UZS)", keyboardType = KeyboardType.Number)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = MoneyFormatter.parseAmount(limit) ?: 0L
                    vm.saveBudget(name, category.ifBlank { null }, amt) { ok, msg ->
                        if (ok) { showAdd = false; vm.showToast("Byudjet yaratildi") } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("Saqlash") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Bekor") } }
        )
    }
}

// Savings Goals (Linked to Real Wallets — Zero Fictitious Money)
@Composable
fun PersonalSavingsScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var showCreate by remember { mutableStateOf(false) }
    var activeGoal by remember { mutableStateOf<Pair<SavingsGoalEntity, Boolean>?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = "Jamg‘arma maqsadlar",
            subtitle = "Jami: ${MoneyFormatter.format(state.totalSavingsBalance)}",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showCreate = true }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
            }
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.savingsGoals.isEmpty()) {
                item {
                    PulDaftarCard {
                        EmptyStateView(
                            title = "Maqsadlar hali yo‘q",
                            subtitle = "Sayoxat, texnika yoki zaxira jamg‘arma uchun maqsad yarating. Har bir to‘ldirish hamyon balansi bilan bog‘lanadi.",
                            icon = Icons.Outlined.Savings,
                            actionText = "+ Maqsad yaratish",
                            onAction = { showCreate = true }
                        )
                    }
                }
            } else {
                items(state.savingsGoals) { g ->
                    val saved = state.savingsGoalBalance(g.id)
                    val pct = MoneyFormatter.percentOf(saved, g.targetAmount)
                    val done = saved >= g.targetAmount
                    PulDaftarCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium, color = MainText)
                            StatusBadge(if (done) "Bajarildi" else "$pct%", if (done) BadgeTone.SUCCESS else BadgeTone.INFO)
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (pct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = if (done) SuccessGreen else PrimaryBlue,
                            trackColor = SecondarySurface
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("${MoneyFormatter.format(saved)} / ${MoneyFormatter.format(g.targetAmount)}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        if (g.notes.isNotBlank()) Text(g.notes, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton("+ To‘ldirish", onClick = { activeGoal = g to true }, modifier = Modifier.weight(1f))
                            SecondaryButton("Yechish", onClick = { activeGoal = g to false }, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var target by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Yangi jamg‘arma maqsad") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PulDaftarTextField(name, { name = it }, "Maqsad nomi")
                    PulDaftarTextField(target, { target = it.filter { c -> c.isDigit() } }, "Maqsad summasi (UZS)", keyboardType = KeyboardType.Number)
                    PulDaftarTextField(notes, { notes = it }, "Izoh (ixtiyoriy)")
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.createSavingsGoal(name, MoneyFormatter.parseAmount(target) ?: 0L, null, notes) { ok, msg ->
                        if (ok) { showCreate = false; vm.showToast("Maqsad yaratildi") } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("Saqlash") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Bekor") } }
        )
    }

    activeGoal?.let { (goal, isDeposit) ->
        var amount by remember { mutableStateOf("") }
        var walletId by remember { mutableStateOf(state.personalWallets.firstOrNull()?.id ?: "") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { activeGoal = null },
            title = { Text(if (isDeposit) "${goal.name} — to‘ldirish" else "${goal.name} — yechish") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.personalWallets) { w ->
                            FilterChip(selected = walletId == w.id, onClick = { walletId = w.id }, label = { Text(w.name) })
                        }
                    }
                    PulDaftarTextField(amount, { amount = it.filter { c -> c.isDigit() } }, "Summa (UZS)", keyboardType = KeyboardType.Number)
                    PulDaftarTextField(note, { note = it }, "Izoh")
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = MoneyFormatter.parseAmount(amount) ?: 0L
                    if (walletId.isBlank()) { vm.showToast("Hamyonni tanlang"); return@Button }
                    vm.contributeSavings(goal, walletId, amt, isDeposit, note) { ok, msg ->
                        if (ok) { activeGoal = null; vm.showToast("Yangilandi") } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("Tasdiqlash") }
            },
            dismissButton = { TextButton(onClick = { activeGoal = null }) { Text("Bekor") } }
        )
    }
}

// Recurring Transactions (Duplicate-Safe Idempotent Engine)
@Composable
fun PersonalRecurringScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = "Takroriy amallar",
            subtitle = "Avtomatik to‘lov va daromadlar",
            onBack = onBack,
            actions = {
                IconButton(onClick = { vm.runDueRecurringNow() }) { Icon(Icons.Outlined.PlayArrow, contentDescription = "Hozir bajarish", tint = SuccessGreen) }
                IconButton(onClick = { showAdd = true }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
            }
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.recurringTransactions.isEmpty()) {
                item {
                    PulDaftarCard {
                        EmptyStateView(
                            title = "Takroriy amallar yo‘q",
                            subtitle = "Ijara, kommunal, obuna yoki oylik maosh kabi muntazam amallarni qo‘shing.",
                            icon = Icons.Outlined.Repeat,
                            actionText = "+ Qo‘shish",
                            onAction = { showAdd = true }
                        )
                    }
                }
            } else {
                items(state.recurringTransactions) { r ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.category, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                val freqLabel = if (r.frequency == "CUSTOM") "Har ${r.intervalDays} kunda" else r.frequency
                                Text(
                                    "$freqLabel · Keyingi: ${DateFormatter.formatDate(r.nextRunAt)}" + if (r.isPaused) " · To‘xtatilgan" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (r.isPaused) WarningAmber else SecondaryText
                                )
                            }
                            Text(
                                MoneyFormatter.format(r.amount),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (r.type == "INCOME") SuccessGreen else ErrorRed
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { vm.toggleRecurringPaused(r.id, !r.isPaused) }) {
                                Text(if (r.isPaused) "Davom ettirish" else "To‘xtatish", color = PrimaryBlue)
                            }
                            TextButton(onClick = { vm.deleteRecurring(r.id) }) { Text("O‘chirish", color = ErrorRed) }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var type by remember { mutableStateOf("EXPENSE") }
        var category by remember { mutableStateOf("Kommunal") }
        var amount by remember { mutableStateOf("") }
        var freq by remember { mutableStateOf("MONTHLY") }
        var customDays by remember { mutableStateOf("14") }
        var desc by remember { mutableStateOf("") }
        var walletId by remember { mutableStateOf(state.personalWallets.firstOrNull()?.id ?: "") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Yangi takroriy amal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "EXPENSE", onClick = { type = "EXPENSE" }, label = { Text("Chiqim") })
                        FilterChip(selected = type == "INCOME", onClick = { type = "INCOME" }, label = { Text("Kirim") })
                    }
                    PulDaftarTextField(category, { category = it }, "Kategoriya")
                    PulDaftarTextField(amount, { amount = it.filter { c -> c.isDigit() } }, "Summa (UZS)", keyboardType = KeyboardType.Number)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("DAILY" to "Har kun", "WEEKLY" to "Har hafta", "MONTHLY" to "Har oy", "YEARLY" to "Har yil", "CUSTOM" to "Maxsus")) { (k, lbl) ->
                            FilterChip(selected = freq == k, onClick = { freq = k }, label = { Text(lbl) })
                        }
                    }
                    if (freq == "CUSTOM") {
                        PulDaftarTextField(customDays, { customDays = it.filter { c -> c.isDigit() } }, "Interval (kunlarda)", keyboardType = KeyboardType.Number)
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.personalWallets) { w ->
                            FilterChip(selected = walletId == w.id, onClick = { walletId = w.id }, label = { Text(w.name) })
                        }
                    }
                    PulDaftarTextField(desc, { desc = it }, "Izoh")
                }
            },
            confirmButton = {
                Button(onClick = {
                    val days = customDays.toIntOrNull()?.coerceAtLeast(1) ?: 30
                    vm.saveRecurring(walletId, type, category, MoneyFormatter.parseAmount(amount) ?: 0L, desc, freq, days) { ok, msg ->
                        if (ok) { showAdd = false; vm.showToast("Qo‘shildi") } else vm.showToast(msg ?: "Xato")
                    }
                }) { Text("Saqlash") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Bekor") } }
        )
    }
}

// Custom Categories Screen
@Composable
fun PersonalCategoriesScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("EXPENSE") }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Kategoriyalar", "O‘z kategoriyalaringizni qo‘shing", onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == "EXPENSE", onClick = { type = "EXPENSE" }, label = { Text("Chiqim") })
                    FilterChip(selected = type == "INCOME", onClick = { type = "INCOME" }, label = { Text("Kirim") })
                }
                Spacer(Modifier.height(8.dp))
                PulDaftarTextField(name, { name = it }, "Kategoriya nomi")
                Spacer(Modifier.height(10.dp))
                PrimaryGradientButton("Qo‘shish", onClick = {
                    vm.addCustomCategory(type, name) { ok, msg ->
                        if (ok) { name = ""; vm.showToast("Kategoriya qo‘shildi") } else vm.showToast(msg ?: "Xato")
                    }
                })
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.customCategories) { c ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall)
                            StatusBadge(if (c.type == "INCOME") "Kirim" else "Chiqim", if (c.type == "INCOME") BadgeTone.SUCCESS else BadgeTone.ERROR)
                        }
                    }
                }
            }
        }
    }
}
