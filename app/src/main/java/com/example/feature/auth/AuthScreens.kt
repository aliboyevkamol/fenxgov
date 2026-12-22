package com.example.feature.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.*
import com.example.navigation.Routes
import com.example.ui.AuthFlowContext
import com.example.ui.MainViewModel
import com.example.ui.theme.*

// 1. Welcome PulDaftar 2.0
@Composable
fun WelcomeScreen(
    onNavigate: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundTint)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PrimaryBlue),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Text(
                text = "PulDaftar 2.0",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MainText
            )
        }
        Spacer(Modifier.height(20.dp))
        Image(
            painter = painterResource(id = R.drawable.img_welcome_hero_1797909206206),
            contentDescription = "PulDaftar moliyaviy illyustratsiya",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = "Shaxsiy moliya va biznes — bir joyda",
            style = MaterialTheme.typography.headlineMedium,
            color = MainText,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Shaxsiy hamyonlar, byudjet va jamg‘armalarni biznessiz ham boshqaring. Istasangiz do‘kon, xizmat yoki ko‘p filialli biznes qo‘shing.",
            style = MaterialTheme.typography.bodyMedium,
            color = SecondaryText,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeatureMiniPill(Icons.Outlined.PointOfSale, "POS Kassa", Modifier.weight(1f))
            FeatureMiniPill(Icons.Outlined.Inventory2, "FEFO Ombor", Modifier.weight(1f))
            FeatureMiniPill(Icons.Outlined.CloudOff, "Oflayn", Modifier.weight(1f))
        }
        Spacer(Modifier.height(28.dp))
        PrimaryGradientButton(
            text = "Telefon bilan ro‘yxatdan o‘tish",
            icon = Icons.Outlined.PhoneAndroid,
            onClick = { onNavigate(Routes.SIGNUP_PHONE) },
            testTag = "welcome_signup_phone_btn"
        )
        Spacer(Modifier.height(12.dp))
        SecondaryButton(
            text = "Email bilan ro‘yxatdan o‘tish",
            icon = Icons.Outlined.Email,
            onClick = { onNavigate(Routes.SIGNUP_EMAIL) },
            testTag = "welcome_signup_email_btn"
        )
        Spacer(Modifier.height(16.dp))
        TextButton(
            onClick = { onNavigate(Routes.LOGIN) },
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(
                text = "Hisobingiz bormi? Tizimga kirish",
                style = MaterialTheme.typography.labelLarge,
                color = PrimaryBlue
            )
        }
        Spacer(Modifier.height(8.dp))
        StatusBadge("PBKDF2 xavfsiz shifrlash · UZS", BadgeTone.INFO)
    }
}

@Composable
private fun FeatureMiniPill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderBlue)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = MainText, maxLines = 1)
        }
    }
}

// 2. Sign Up Phone
@Composable
fun SignUpPhoneScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onRegistered: () -> Unit,
    onSwitchEmail: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("+998 ") }
    var businessName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Ro‘yxatdan o‘tish", subtitle = "Telefon raqami orqali", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PulDaftarCard {
                Text("Hisob yaratish", style = MaterialTheme.typography.titleMedium, color = MainText)
                Spacer(Modifier.height(4.dp))
                Text("Avval shaxsiy moliya ochiladi. Biznes yaratish majburiy emas — keyinroq istalgan vaqtda qo‘shishingiz mumkin.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(16.dp))
                PulDaftarTextField(fullName, { fullName = it }, "Ism va familiya", leadingIcon = Icons.Outlined.Person, testTag = "signup_name_input")
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon raqami", leadingIcon = Icons.Outlined.Phone, keyboardType = KeyboardType.Phone, testTag = "signup_phone_input")
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(businessName, { businessName = it }, "Biznes nomi (ixtiyoriy)", leadingIcon = Icons.Outlined.Storefront, testTag = "signup_biz_input")
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(
                    password, { password = it }, "Parol (kamida 6 belgi)",
                    leadingIcon = Icons.Outlined.Lock,
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = "Parolni ko‘rsatish")
                        }
                    },
                    testTag = "signup_password_input"
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(18.dp))
                PrimaryGradientButton(
                    text = "Hisob yaratish",
                    onClick = {
                        error = null
                        vm.register(fullName, phone, "", password, businessName) { ok, msg ->
                            if (ok) onRegistered() else error = msg
                        }
                    },
                    testTag = "signup_submit_btn"
                )
            }
            TextButton(onClick = onSwitchEmail, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Email orqali ro‘yxatdan o‘tish", color = PrimaryBlue)
            }
        }
    }
}

// 3. Sign Up Email
@Composable
fun SignUpEmailScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onRegistered: () -> Unit,
    onSwitchPhone: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var businessName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Ro‘yxatdan o‘tish", subtitle = "Email manzil orqali", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PulDaftarCard {
                Text("Shaxsiy moliya darhol ishlaydi; biznes nomi ixtiyoriy.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(fullName, { fullName = it }, "Ism va familiya", leadingIcon = Icons.Outlined.Person)
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(email, { email = it }, "Email manzil", leadingIcon = Icons.Outlined.Email, keyboardType = KeyboardType.Email)
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(businessName, { businessName = it }, "Biznes nomi (ixtiyoriy)", leadingIcon = Icons.Outlined.Storefront)
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(
                    password, { password = it }, "Parol",
                    leadingIcon = Icons.Outlined.Lock,
                    keyboardType = KeyboardType.Password,
                    visualTransformation = PasswordVisualTransformation()
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(18.dp))
                PrimaryGradientButton(
                    text = "Ro‘yxatdan o‘tish",
                    onClick = {
                        error = null
                        vm.register(fullName, "", email, password, businessName) { ok, msg ->
                            if (ok) onRegistered() else error = msg
                        }
                    }
                )
            }
            TextButton(onClick = onSwitchPhone, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Telefon orqali ro‘yxatdan o‘tish", color = PrimaryBlue)
            }
        }
    }
}

// 4. Login
@Composable
fun LoginScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
    onForgotPassword: () -> Unit,
    onGoSignUp: () -> Unit
) {
    var contact by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Tizimga kirish", subtitle = "PulDaftar 2.0", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PulDaftarCard {
                Text("Xush kelibsiz!", style = MaterialTheme.typography.headlineMedium, color = MainText)
                Spacer(Modifier.height(4.dp))
                Text("Telefon raqamingiz yoki email manzilingiz bilan kiring.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                Spacer(Modifier.height(18.dp))
                PulDaftarTextField(contact, { contact = it }, "Telefon yoki email", leadingIcon = Icons.Outlined.AccountCircle, testTag = "login_contact_input")
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(
                    password, { password = it }, "Parol",
                    leadingIcon = Icons.Outlined.Lock,
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = "Ko‘rsatish")
                        }
                    },
                    testTag = "login_password_input"
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onForgotPassword) {
                        Text("Parolni unutdingizmi?", color = PrimaryBlue)
                    }
                }
                if (error != null) {
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                PrimaryGradientButton(
                    text = "Kirish",
                    icon = Icons.Filled.Login,
                    onClick = {
                        error = null
                        vm.login(contact, password) { ok, msg ->
                            if (ok) onLoggedIn() else error = msg
                        }
                    },
                    testTag = "login_submit_btn"
                )
            }
            SecondaryButton(text = "Yangi hisob yaratish", onClick = onGoSignUp)
        }
    }
}

// 5. Forgot Password Method
@Composable
fun ForgotPasswordMethodScreen(
    onBack: () -> Unit,
    onSelectMethod: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Parolni tiklash", subtitle = "Usulni tanlang", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PulDaftarCard(onClick = { onSelectMethod("PHONE") }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Sms, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("SMS kod orqali", style = MaterialTheme.typography.titleMedium, color = MainText)
                        Text("Telefon raqamingizga tasdiqlash kodi yuboriladi", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SecondaryText)
                }
            }
            PulDaftarCard(onClick = { onSelectMethod("EMAIL") }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.MarkEmailRead, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Email orqali", style = MaterialTheme.typography.titleMedium, color = MainText)
                        Text("Elektron pochta manziliga kod yuboriladi", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SecondaryText)
                }
            }
        }
    }
}

// 6. Forgot Password Contact
@Composable
fun ForgotPasswordContactScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onCodeSent: () -> Unit
) {
    var target by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Aloqa ma’lumoti", subtitle = "Tasdiqlash kodi yuborish", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                Text("Ro‘yxatdan o‘tgan telefon raqam yoki emailni kiriting.", style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
                Spacer(Modifier.height(14.dp))
                PulDaftarTextField(target, { target = it }, "Telefon yoki email", leadingIcon = Icons.Outlined.ContactMail)
                Spacer(Modifier.height(16.dp))
                PrimaryGradientButton(
                    text = "Kod yuborish",
                    onClick = {
                        if (target.isNotBlank()) {
                            vm.startOtp(target, "RESET") { onCodeSent() }
                        }
                    }
                )
            }
        }
    }
}

// 7. OTP Verification
@Composable
fun OtpVerificationScreen(
    vm: MainViewModel,
    authFlow: AuthFlowContext,
    onBack: () -> Unit,
    onVerified: () -> Unit
) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Kodni tasdiqlash", subtitle = authFlow.pendingTarget, onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                Text("6 xonali tasdiqlash kodini kiriting", style = MaterialTheme.typography.titleMedium, color = MainText)
                if (!authFlow.devPreviewOtp.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    StatusBadge("Debug rejim · SMS provayder ulanmagan · Kod: ${authFlow.devPreviewOtp}", BadgeTone.WARNING)
                } else {
                    Spacer(Modifier.height(8.dp))
                    StatusBadge("SMS provayder sozlanmagan. Kod yuborish backend orqali ulanadi.", BadgeTone.INFO)
                }
                Spacer(Modifier.height(16.dp))
                PulDaftarTextField(code, { if (it.length <= 6) code = it }, "Tasdiqlash kodi", keyboardType = KeyboardType.Number, leadingIcon = Icons.Outlined.Pin)
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryGradientButton(
                    text = "Tasdiqlash",
                    onClick = {
                        error = null
                        vm.verifyOtp(code) { ok, msg ->
                            if (ok) onVerified() else error = msg
                        }
                    }
                )
            }
        }
    }
}

// 8. New Password
@Composable
fun NewPasswordScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onSuccess: () -> Unit
) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Yangi parol", subtitle = "Xavfsiz parol o‘rnating", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                PulDaftarTextField(p1, { p1 = it }, "Yangi parol", leadingIcon = Icons.Outlined.Lock, visualTransformation = PasswordVisualTransformation())
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(p2, { p2 = it }, "Parolni tasdiqlang", leadingIcon = Icons.Outlined.LockReset, visualTransformation = PasswordVisualTransformation())
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryGradientButton(
                    text = "Saqlash",
                    onClick = {
                        if (p1 != p2) error = "Parollar mos kelmadi"
                        else vm.resetPassword(p1) { ok, msg ->
                            if (ok) onSuccess() else error = msg
                        }
                    }
                )
            }
        }
    }
}

// 9. Confirm Password Success
@Composable
fun PasswordSuccessScreen(onGoLogin: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(BackgroundTint).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(84.dp).clip(CircleShape).background(SuccessSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Parol yangilandi!", style = MaterialTheme.typography.headlineMedium, color = MainText)
        Spacer(Modifier.height(8.dp))
        Text("Endi yangi parolingiz bilan tizimga kirishingiz mumkin.", style = MaterialTheme.typography.bodyMedium, color = SecondaryText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        PrimaryGradientButton(text = "Kirish sahifasiga o‘tish", onClick = onGoLogin)
    }
}
