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
    var selectedRole by remember { mutableStateOf(state.roles.firstOrNull { it.roleKey == "CASHIER" } ?: state.roles.firstOrNull()) }
    var selectedBranchId by remember { mutableStateOf(state.activeBranch?.id) }
    var resultMsg by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Xodim taklif qilish", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                PulDaftarTextField(name, { name = it }, "Ism va familiya")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon raqami")
                Spacer(Modifier.height(10.dp))
                PulDaftarTextField(email, { email = it }, "Email (ixtiyoriy)")
                Spacer(Modifier.height(12.dp))
                Text("Rol", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.roles) { r ->
                        FilterChip(selected = selectedRole?.id == r.id, onClick = { selectedRole = r }, label = { Text(r.name) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Filial", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.branches) { b ->
                        FilterChip(selected = selectedBranchId == b.id, onClick = { selectedBranchId = b.id }, label = { Text(b.name) })
                    }
                }
                if (resultMsg != null) {
                    Spacer(Modifier.height(8.dp))
                    StatusBadge(resultMsg!!, BadgeTone.SUCCESS)
                }
                Spacer(Modifier.height(14.dp))
                PrimaryGradientButton("Taklif yaratish", onClick = {
                    val r = selectedRole ?: return@PrimaryGradientButton
                    vm.inviteEmployee(name, phone, email, r.roleKey, r.name, selectedBranchId) { ok, msg ->
                        if (ok) { resultMsg = msg; vm.showToast(msg ?: "Taklif yaratildi") } else vm.showToast(msg ?: "Xato")
                    }
                })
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

// 75. Roles Management
@Composable
fun RolesManagementScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Rollar", "${state.roles.size} ta rol", onBack, actions = {
            IconButton(onClick = { onNavigate(Routes.roleEdit("new")) }) { Icon(Icons.Filled.Add, contentDescription = "Yangi rol", tint = PrimaryBlue) }
        })
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.roles) { r ->
                val perms = r.permissionsCsv.split(",").filter { it.isNotBlank() }
                PulDaftarCard(onClick = { onNavigate(Routes.roleEdit(r.id)) }, contentPadding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium)
                        StatusBadge("${perms.size} ruxsat", BadgeTone.INFO)
                    }
                    Text(r.roleKey, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                }
            }
        }
    }
}

// 76. Permissions Matrix
@Composable
fun PermissionsManagementScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar("Ruxsatlar katalogi (RBAC)", "${Permissions.ALL.size} ta ruxsat", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Permissions.ALL) { perm ->
                PulDaftarCard(contentPadding = 12.dp) {
                    Text(perm, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = PrimaryBlue)
                }
            }
        }
    }
}

// 77. Create/Edit Role
@Composable
fun RoleEditScreen(roleId: String, state: AppUiState, vm: MainViewModel, onBack: () -> Unit) {
    val existing = state.roles.firstOrNull { it.id == roleId }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var selected by remember {
        mutableStateOf(existing?.permissionsCsv?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: setOf(Permissions.DASHBOARD_VIEW))
    }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(if (existing == null) "Yangi rol" else "Rolni tahrirlash", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PulDaftarCard {
                    PulDaftarTextField(name, { name = it }, "Rol nomi")
                }
            }
            items(Permissions.ALL) { perm ->
                val checked = perm in selected
                PulDaftarCard(contentPadding = 8.dp, onClick = {
                    selected = if (checked) selected - perm else selected + perm
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = {
                            selected = if (checked) selected - perm else selected + perm
                        })
                        Text(perm, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item {
                PrimaryGradientButton("Rolni saqlash", onClick = {
                    vm.saveRole(existing?.id, name, existing?.roleKey ?: "", selected) { ok, msg ->
                        if (ok) { vm.showToast("Rol saqlandi"); onBack() } else vm.showToast(msg ?: "Xato")
                    }
                })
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
                    QuickActionTile(Icons.Outlined.SwapHoriz, "Almashtir", { onNavigate(Routes.BRANCH_SWITCHER) }, SuccessGreen, SuccessSoft, Modifier.weight(1f))
                    QuickActionTile(Icons.Outlined.Business, "Biznes", { onNavigate(Routes.BIZ_PROFILE) }, DarkBlue, SecondarySurface, Modifier.weight(1f))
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

// 87 & 88. Business & Branch Settings
@Composable
fun BusinessSettingsScreen(title: String, state: AppUiState, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title, onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard {
                DetailRow("Asosiy valyuta", state.activeBusiness?.currency ?: "UZS")
                DetailRow("Vaqt zonasi", state.activeBusiness?.timeZone ?: "Asia/Tashkent")
                DetailRow("Faol filial", state.activeBranch?.name ?: "—")
                DetailRow("Ombor usuli", "FEFO (Birinchi muddati o‘tadigan chiqadi)")
                DetailRow("Pul hisobi", "Butun son (Float/Double ishlatilmaydi)")
            }
        }
    }
}
