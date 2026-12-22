package com.example.feature.team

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
import androidx.compose.ui.unit.dp
import com.example.core.common.DateFormatter
import com.example.core.common.MoneyFormatter
import com.example.core.common.Permissions
import com.example.core.designsystem.*
import com.example.feature.personalfinance.DetailRow
import com.example.navigation.Routes
import com.example.ui.AppUiState
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// ==================== SECTION 09 — EMPLOYEES & ROLES (9 SCREENS) ====================

// 71. Employees Dashboard
@Composable
fun EmployeesDashboardScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xodimlar va rollar", "${state.employees.size} ta xodim", onBack, actions = {
            IconButton(onClick = { onNavigate(Routes.EMP_INVITE) }) { Icon(Icons.Filled.PersonAdd, contentDescription = "Taklif", tint = PrimaryBlue) }
        })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(Icons.Outlined.People, "Ro‘yxat", { onNavigate(Routes.EMP_LIST) }, PrimaryBlue, SecondarySurface, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.Security, "Rollar", { onNavigate(Routes.ROLES_MANAGE) }, DarkBlue, SecondarySurface, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.Key, "Ruxsatlar", { onNavigate(Routes.PERMISSIONS_MANAGE) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.MailOutline, "Takliflar", { onNavigate(Routes.INV_MANAGE) }, WarningAmber, WarningSoft, Modifier.weight(1f))
                }
            }
            item { SecondaryButton("Xodimlar faoliyati jurnali", icon = Icons.Outlined.History, onClick = { onNavigate(Routes.EMP_ACTIVITY) }) }
            items(state.employees) { e ->
                PulDaftarCard(onClick = { onNavigate(Routes.empProfile(e.id)) }, contentPadding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(e.fullName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            Text("${e.roleName} · ${e.phone}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        StatusBadge(e.status, if (e.status == "ACTIVE") BadgeTone.SUCCESS else if (e.status == "INVITED") BadgeTone.WARNING else BadgeTone.ERROR)
                    }
                }
            }
        }
    }
}

// 72. Employee List
@Composable
fun EmployeeListScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xodimlar ro‘yxati", "${state.employees.size} ta", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.employees) { e ->
                PulDaftarCard(onClick = { onNavigate(Routes.empProfile(e.id)) }, contentPadding = 12.dp) {
                    Text(e.fullName, style = MaterialTheme.typography.titleSmall)
                    Text("${e.roleName} · ${e.status}", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
            }
        }
    }
}

// 73. Invite Employee
@Composable
fun InviteEmployeeScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("+998 ") }
    var email by remember { mutableStateOf("") }
    var employeeCode by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(state.roles.firstOrNull { it.roleKey == "CASHIER" } ?: state.roles.firstOrNull()) }
    var selectedBranchId by remember { mutableStateOf(state.activeBranch?.id) }
    var resultMsg by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xodim taklif qilish", "SMS provayder ulanmagan", onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                StatusBadge("Lokal taklif kodi yaratiladi — SMS avtomatik yuborilmaydi", BadgeTone.WARNING)
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(name, { name = it }, "Ism va familiya", leadingIcon = Icons.Outlined.Person, testTag = "emp_name_input")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon raqami", leadingIcon = Icons.Outlined.Phone, testTag = "emp_phone_input")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(email, { email = it }, "Email (ixtiyoriy)", leadingIcon = Icons.Outlined.Email)
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(employeeCode, { employeeCode = it }, "Xodim kodi / ID (ixtiyoriy)", leadingIcon = Icons.Outlined.Badge)
                Spacer(Modifier.height(12.dp))
                Text("Rol", style = MaterialTheme.typography.labelLarge, color = MainText)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.roles) { r ->
                        FilterChip(
                            selected = selectedRole?.id == r.id,
                            onClick = { selectedRole = r },
                            label = { Text(r.name) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                if (selectedRole != null && selectedRole!!.description.isNotBlank()) {
                    Text(selectedRole!!.description, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
                Spacer(Modifier.height(12.dp))
                Text("Biriktirilgan filial", style = MaterialTheme.typography.labelLarge, color = MainText)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.branches) { b ->
                        FilterChip(
                            selected = selectedBranchId == b.id,
                            onClick = { selectedBranchId = b.id },
                            label = { Text(b.name) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                if (resultMsg != null) {
                    Spacer(Modifier.height(8.dp))
                    StatusBadge(resultMsg!!, BadgeTone.SUCCESS)
                }
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Taklif yaratish", icon = Icons.Outlined.PersonAdd, onClick = {
                    val r = selectedRole ?: return@PrimaryGradientButton
                    vm.inviteEmployee(name, phone, email, r.roleKey, r.name, selectedBranchId, employeeCode) { ok, msg ->
                        if (ok) { resultMsg = msg; vm.showToast(msg ?: "Taklif yaratildi") } else vm.showToast(msg ?: "Xato")
                    }
                }, testTag = "emp_invite_submit_btn")
            }
        }
    }
}

// 74. Employee Profile
@Composable
fun EmployeeProfileScreen(empId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val emp = state.employees.firstOrNull { it.id == empId }
    val branch = state.branches.firstOrNull { it.id == emp?.branchId }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xodim profili", emp?.fullName ?: "", onBack)
        if (emp != null) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PulDaftarCard {
                    StatusBadge(emp.status, if (emp.status == "ACTIVE") BadgeTone.SUCCESS else BadgeTone.WARNING)
                    Spacer(Modifier.height(8.dp))
                    DetailRow("Ism", emp.fullName)
                    DetailRow("Rol", emp.roleName)
                    DetailRow("Filial", branch?.name ?: "Barchasi")
                    DetailRow("Telefon", emp.phone.ifBlank { "—" })
                    DetailRow("Taklif kodi", emp.inviteCode.ifBlank { "—" })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Faollashtirish", onClick = { vm.updateEmployeeStatus(emp, "ACTIVE") }, modifier = Modifier.weight(1f))
                    SecondaryButton("To‘xtatish", onClick = { vm.updateEmployeeStatus(emp, "SUSPENDED") }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun branchScopeLabelUz(scope: String): String = when (scope) {
    "ALL" -> "Barcha filiallar"
    "ASSIGNED" -> "Biriktirilgan filiallar"
    else -> "Faqat bitta filial"
}

private fun dataVisibilityLabelUz(vis: String): String = when (vis) {
    "ALL" -> "Barcha yozuvlar"
    "OWN_BRANCH" -> "Faqat o‘z filiali"
    else -> "Faqat o‘z yozuvlari"
}

// 75. Roles Management
@Composable
fun RolesManagementScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Rollar", "${state.roles.size} ta rol", onBack, actions = {
            IconButton(onClick = { onNavigate(Routes.roleEdit("new")) }) {
                Icon(Icons.Filled.Add, contentDescription = "Yangi rol", tint = PrimaryBlue)
            }
        })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SecondaryButton(
                    text = "Yangi maxsus rol yaratish",
                    icon = Icons.Outlined.AddModerator,
                    onClick = { onNavigate(Routes.roleEdit("new")) }
                )
            }
            items(state.roles) { r ->
                val perms = r.permissionsCsv.split(",").filter { it.isNotBlank() }
                PulDaftarCard(onClick = { onNavigate(Routes.roleEdit(r.id)) }, contentPadding = 14.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium, color = MainText, modifier = Modifier.weight(1f))
                        StatusBadge("${perms.size} ruxsat", BadgeTone.INFO)
                    }
                    if (r.description.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(r.description, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusBadge(branchScopeLabelUz(r.branchScope), BadgeTone.NEUTRAL)
                        StatusBadge(dataVisibilityLabelUz(r.dataVisibility), BadgeTone.NEUTRAL)
                    }
                }
            }
        }
    }
}

// 76. Friendly Grouped Permissions Catalog
@Composable
fun PermissionsManagementScreen(onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        if (query.isBlank()) Permissions.CATALOG
        else Permissions.CATALOG.filter {
            it.titleUz.contains(query, true) || it.descriptionUz.contains(query, true) || it.group.contains(query, true)
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.group } }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Ruxsatlar katalogi", "${Permissions.CATALOG.size} ta imkoniyat", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PulDaftarTextField(query, { query = it }, "Ruxsat bo‘yicha qidirish", leadingIcon = Icons.Outlined.Search)
            }
            grouped.forEach { (groupName, perms) ->
                item {
                    SectionHeader("$groupName (${perms.size})")
                }
                items(perms) { item ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Text(item.titleUz, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MainText)
                        Spacer(Modifier.height(2.dp))
                        Text(item.descriptionUz, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    }
                }
            }
        }
    }
}

// 77. Create/Edit Role (Least-privilege default + grouped friendly UI + preview)
@Composable
fun RoleEditScreen(roleId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val existing = state.roles.firstOrNull { it.id == roleId }
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var description by remember(existing) { mutableStateOf(existing?.description ?: "") }
    var branchScope by remember(existing) { mutableStateOf(existing?.branchScope ?: "SINGLE") }
    var dataVisibility by remember(existing) { mutableStateOf(existing?.dataVisibility ?: "OWN_RECORDS") }
    var approvalLimitText by remember(existing) { mutableStateOf((existing?.approvalLimit ?: 0L).takeIf { it > 0L }?.toString() ?: "") }
    var query by remember { mutableStateOf("") }
    // Least privilege: new custom roles ALWAYS start with emptySet()
    var selected by remember(existing) {
        mutableStateOf(
            existing?.permissionsCsv?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        )
    }

    val filteredCatalog = remember(query) {
        if (query.isBlank()) Permissions.CATALOG
        else Permissions.CATALOG.filter {
            it.titleUz.contains(query, true) || it.descriptionUz.contains(query, true) || it.group.contains(query, true)
        }
    }
    val grouped = remember(filteredCatalog) { filteredCatalog.groupBy { it.group } }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(
            title = if (existing == null) "Yangi rol yaratish" else "Rolni tahrirlash",
            subtitle = "${selected.size} ta ruxsat tanlangan",
            onBack = onBack
        )
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Identity & Scope Card
            item {
                PulDaftarCard {
                    Text("Rol ma’lumotlari", style = MaterialTheme.typography.titleMedium, color = MainText)
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(name, { name = it }, "Rol nomi (masalan: Katta sotuvchi)", testTag = "role_name_input")
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(description, { description = it }, "Qisqa tavsif (nima qila oladi)")
                    Spacer(Modifier.height(12.dp))
                    Text("Filial doirasi", style = MaterialTheme.typography.labelLarge, color = MainText)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("SINGLE" to "Bitta filial", "ASSIGNED" to "Biriktirilganlar", "ALL" to "Barchasi")) { (code, label) ->
                            FilterChip(
                                selected = branchScope == code,
                                onClick = { branchScope = code },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Ma’lumot ko‘rinishi", style = MaterialTheme.typography.labelLarge, color = MainText)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("OWN_RECORDS" to "Faqat o‘zi", "OWN_BRANCH" to "O‘z filiali", "ALL" to "Barchasi")) { (code, label) ->
                            FilterChip(
                                selected = dataVisibility == code,
                                onClick = { dataVisibility = code },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    PulDaftarTextField(
                        approvalLimitText,
                        { approvalLimitText = it.filter { c -> c.isDigit() } },
                        "Tasdiqlash limiti (UZS, 0 = cheklanmagan)",
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    )
                }
            }

            // Live Role Preview Card
            item {
                PulDaftarCard(containerColor = InfoBlueSoft, borderColor = PrimaryBlue.copy(alpha = 0.25f)) {
                    Text("Jonli ko‘rinish (Preview)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = PrimaryBlue)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${name.ifBlank { "Yangi rol" }} · ${selected.size} ta ruxsat · ${branchScopeLabelUz(branchScope)} · ${dataVisibilityLabelUz(dataVisibility)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MainText
                    )
                    val limit = MoneyFormatter.parseAmount(approvalLimitText) ?: 0L
                    if (limit > 0L) {
                        Text("Maksimal mustaqil limit: ${MoneyFormatter.format(limit)}", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                    }
                }
            }

            // Search box
            item {
                PulDaftarTextField(query, { query = it }, "Ruxsatlarni qidirish...", leadingIcon = Icons.Outlined.Search)
            }

            // Grouped Permission Checkboxes
            grouped.forEach { (groupName, itemsInGroup) ->
                val groupKeys = itemsInGroup.map { it.key }.toSet()
                val allSelected = groupKeys.isNotEmpty() && groupKeys.all { it in selected }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$groupName (${groupKeys.count { it in selected }}/${groupKeys.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MainText)
                        TextButton(
                            onClick = {
                                selected = if (allSelected) selected - groupKeys else selected + groupKeys
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(if (allSelected) "Tozalash" else "Barchasini tanlash", color = PrimaryBlue, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                items(itemsInGroup) { perm ->
                    val checked = perm.key in selected
                    PulDaftarCard(
                        contentPadding = 10.dp,
                        borderColor = if (checked) PrimaryBlue else BorderBlue,
                        onClick = { selected = if (checked) selected - perm.key else selected + perm.key }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selected = if (checked) selected - perm.key else selected + perm.key }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(perm.titleUz, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = MainText)
                                Text(perm.descriptionUz, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                PrimaryGradientButton(
                    text = "Rolni saqlash",
                    icon = Icons.Filled.Check,
                    onClick = {
                        if (name.isBlank()) {
                            vm.showToast("Rol nomini kiriting")
                            return@PrimaryGradientButton
                        }
                        val limit = MoneyFormatter.parseAmount(approvalLimitText) ?: 0L
                        vm.saveRole(
                            existingId = existing?.id,
                            name = name,
                            roleKey = existing?.roleKey ?: "",
                            description = description,
                            branchScope = branchScope,
                            dataVisibility = dataVisibility,
                            approvalLimit = limit,
                            perms = selected
                        ) { ok, msg ->
                            if (ok) { vm.showToast("Rol saqlandi"); onBack() } else vm.showToast(msg ?: "Xato")
                        }
                    },
                    testTag = "role_save_btn"
                )
            }
        }
    }
}

// 78. Employee Activity History
@Composable
fun EmployeeActivityScreen(state: AppUiState, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xodimlar faoliyati", "Audit tarixi", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.auditLogs) { a ->
                PulDaftarCard(contentPadding = 12.dp) {
                    Text("${a.actorName} · ${a.action}", style = MaterialTheme.typography.titleSmall)
                    Text(a.summary, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    Text(DateFormatter.formatDateTime(a.createdAt), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                }
            }
        }
    }
}

// 79. Invitation Management
@Composable
fun InvitationsManageScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val invited = state.employees.filter { it.status == "INVITED" }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Takliflar", "${invited.size} ta kutilmoqda", onBack, actions = {
            IconButton(onClick = { onNavigate(Routes.EMP_INVITE) }) { Icon(Icons.Filled.Add, contentDescription = "Qo‘shish", tint = PrimaryBlue) }
        })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (invited.isEmpty()) {
                item { EmptyStateView("Faol takliflar yo‘q", "Yangi xodim taklif qiling") }
            } else {
                items(invited) { e ->
                    PulDaftarCard(contentPadding = 12.dp) {
                        Text(e.fullName, style = MaterialTheme.typography.titleSmall)
                        Text("${e.roleName} · Kod: ${e.inviteCode}", style = MaterialTheme.typography.bodySmall, color = PrimaryBlue)
                    }
                }
            }
        }
    }
}

// ==================== SECTION 10 — BRANCHES & BUSINESS SETTINGS (9 SCREENS) ====================

// 80. Branches Dashboard
@Composable
fun BranchesDashboardScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Filiallar va biznes", state.activeBusiness?.name, onBack, actions = {
            IconButton(onClick = { onNavigate(Routes.BRANCH_ADD) }) { Icon(Icons.Filled.Add, contentDescription = "Filial", tint = PrimaryBlue) }
        })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(Icons.Outlined.Store, "Filiallar", { onNavigate(Routes.BRANCH_LIST) }, PrimaryBlue, SecondarySurface, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.SwapHoriz, "Bizneslar", { onNavigate(Routes.BIZ_SWITCHER) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.AddBusiness, "Yangi", { onNavigate(Routes.BIZ_CREATE) }, DarkBlue, SecondarySurface, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.Settings, "Sozlama", { onNavigate(Routes.BIZ_SETTINGS) }, WarningAmber, WarningSoft, Modifier.weight(1f))
                }
            }
            items(state.branches) { b ->
                val active = b.id == state.activeBranch?.id
                PulDaftarCard(onClick = { onNavigate(Routes.branchDetails(b.id)) }, borderColor = if (active) PrimaryBlue else BorderBlue) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(b.name, style = MaterialTheme.typography.titleMedium)
                        StatusBadge(if (active) "Faol" else if (b.isMain) "Asosiy" else "Filial", if (active) BadgeTone.SUCCESS else BadgeTone.INFO)
                    }
                    Text(b.address.ifBlank { b.phone.ifBlank { "Manzil kiritilmagan" } }, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
            }
        }
    }
}

// 81. Branch List
@Composable
fun BranchListScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Filiallar ro‘yxati", "${state.branches.size} ta", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.branches) { b ->
                PulDaftarCard(onClick = { onNavigate(Routes.branchDetails(b.id)) }) {
                    Text(b.name, style = MaterialTheme.typography.titleMedium)
                    Text(b.address, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
            }
        }
    }
}

// 82 & 84. Add / Edit Branch
@Composable
fun BranchFormScreen(existingId: String?, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val existing = existingId?.let { id -> state.branches.firstOrNull { it.id == id } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var isMain by remember { mutableStateOf(existing?.isMain ?: false) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (existing == null) "Yangi filial" else "Filialni tahrirlash", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                PulDaftarTextField(name, { name = it }, "Filial nomi")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(address, { address = it }, "Manzil")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon")
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Asosiy filial")
                    Switch(checked = isMain, onCheckedChange = { isMain = it })
                }
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Saqlash", onClick = {
                    vm.saveBranch(existingId, name, address, phone, isMain) { ok, msg ->
                        if (ok) { vm.showToast("Filial saqlandi"); onBack() } else vm.showToast(msg ?: "Xato")
                    }
                })
            }
        }
    }
}

// 83. Branch Details
@Composable
fun BranchDetailsScreen(branchId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val b = state.branches.firstOrNull { it.id == branchId }
    val salesSum = state.sales.filter { it.branchId == branchId && it.status == "COMPLETED" }.sumOf { it.totalAmount }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Filial tafsiloti", b?.name ?: "", onBack, actions = {
            if (b != null) IconButton(onClick = { onNavigate(Routes.branchEdit(b.id)) }) { Icon(Icons.Outlined.Edit, contentDescription = "Tahrir") }
        })
        if (b != null) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PulDaftarCard {
                    DetailRow("Nomi", b.name)
                    DetailRow("Manzil", b.address.ifBlank { "—" })
                    DetailRow("Telefon", b.phone.ifBlank { "—" })
                    DetailRow("Savdo hajmi", MoneyFormatter.format(salesSum))
                }
                PrimaryGradientButton("Ushbu filialga o‘tish", onClick = { vm.setActiveBranch(b.id); onBack() })
                SecondaryButton("Filial sozlamalari", onClick = { onNavigate(Routes.BRANCH_SETTINGS) })
            }
        }
    }
}

// 85. Branch Switcher
@Composable
fun BranchSwitcherScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Filialni tanlang", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.branches) { b ->
                val active = b.id == state.activeBranch?.id
                PulDaftarCard(onClick = { vm.setActiveBranch(b.id); onBack() }, borderColor = if (active) PrimaryBlue else BorderBlue) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(b.name, style = MaterialTheme.typography.titleMedium)
                            Text(b.address.ifBlank { "Filial" }, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                        }
                        if (active) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = PrimaryBlue)
                    }
                }
            }
        }
    }
}

// 86. Business Profile
@Composable
fun BusinessProfileScreen(state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val biz = state.activeBusiness
    var name by remember(biz) { mutableStateOf(biz?.name ?: "") }
    var type by remember(biz) { mutableStateOf(biz?.businessType ?: "") }
    var legal by remember(biz) { mutableStateOf(biz?.legalName ?: "") }
    var phone by remember(biz) { mutableStateOf(biz?.phone ?: "") }
    var address by remember(biz) { mutableStateOf(biz?.address ?: "") }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Biznes profili", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                PulDaftarTextField(name, { name = it }, "Biznes nomi")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(type, { type = it }, "Faoliyat turi")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(legal, { legal = it }, "Yuridik nomi (MChJ / YaTT)")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(address, { address = it }, "Manzil")
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Saqlash", onClick = {
                    if (biz != null) {
                        vm.saveBusiness(biz.copy(name = name, businessType = type, legalName = legal, phone = phone, address = address)) { ok, _ ->
                            if (ok) { vm.showToast("Biznes yangilandi"); onBack() }
                        }
                    }
                })
            }
        }
    }
}

// 87 & 88. Business & Branch Settings (with operating mode & module toggles)
@Composable
fun BusinessSettingsScreen(title: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val biz = state.activeBusiness
    val modeLabel = when (biz?.operatingMode) {
        "SIMPLE_ACCOUNTING" -> "Oddiy kirim-chiqim"
        "SERVICE_BUSINESS" -> "Xizmat biznesi"
        else -> "Savdo va Kassa (POS)"
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title, biz?.name, onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                DetailRow("Ish rejimi", modeLabel)
                DetailRow("Asosiy valyuta", biz?.currency ?: "UZS")
                DetailRow("Vaqt zonasi", biz?.timeZone ?: "Asia/Tashkent")
                DetailRow("Faol filial", state.activeBranch?.name ?: "—")
                DetailRow("Ombor usuli", "FEFO (Muddati yaqin birinchi chiqadi)")
                DetailRow("Pul hisobi", "Butun son (aniq hisob-kitob)")
            }
            if (biz != null) {
                PulDaftarCard {
                    Text("Faol modullar", style = MaterialTheme.typography.titleMedium, color = MainText)
                    Spacer(Modifier.height(6.dp))
                    ModuleSwitchRow("Kassa (POS)", biz.posEnabled) { vm.saveBusiness(biz.copy(posEnabled = it)) { _, _ -> } }
                    ModuleSwitchRow("Ombor va mahsulotlar", biz.inventoryEnabled) { vm.saveBusiness(biz.copy(inventoryEnabled = it)) { _, _ -> } }
                    ModuleSwitchRow("Xizmatlar katalogi", biz.servicesEnabled) { vm.saveBusiness(biz.copy(servicesEnabled = it)) { _, _ -> } }
                    ModuleSwitchRow("Qarzlar moduli", biz.debtsEnabled) { vm.saveBusiness(biz.copy(debtsEnabled = it)) { _, _ -> } }
                    ModuleSwitchRow("Xodimlar va rollar", biz.employeesEnabled) { vm.saveBusiness(biz.copy(employeesEnabled = it)) { _, _ -> } }
                }
            }
        }
    }
}

@Composable
private fun ModuleSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MainText)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
