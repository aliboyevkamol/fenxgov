package com.example.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.auth.GoogleAuthHelper
import com.example.core.auth.GoogleAuthResult
import com.example.core.common.LocalAppStrings
import com.example.core.designsystem.*
import com.example.navigation.Routes
import com.example.ui.AuthFlowContext
import com.example.ui.MainViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun GoogleAuthButton(
    text: String,
    isLoading: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val iconDesc = stringResource(id = R.string.cd_google_icon)
    OutlinedButton(
        onClick = onClick,
        enabled = !isLoading,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BorderBlue),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SurfaceWhite,
            contentColor = MainText,
            disabledContainerColor = SurfaceWhite.copy(alpha = 0.7f),
            disabledContentColor = SecondaryText
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .testTag(testTag)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = PrimaryBlue
            )
            Spacer(Modifier.width(10.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(SecondarySurface)
                    .semantics { contentDescription = iconDesc },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "G",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = PrimaryBlue
                )
            }
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1
        )
    }
}

@Composable
private fun AuthModeSelector(
    useServerAuth: Boolean,
    onSelect: (Boolean) -> Unit,
    testTagPrefix: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = !useServerAuth,
            onClick = { onSelect(false) },
            label = { Text("Lokal (Oflayn)", maxLines = 1) },
            leadingIcon = { Icon(Icons.Outlined.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_local_mode")
        )
        FilterChip(
            selected = useServerAuth,
            onClick = { onSelect(true) },
            label = { Text("Server (JWT)", maxLines = 1) },
            leadingIcon = { Icon(Icons.Outlined.Cloud, contentDescription = null, modifier = Modifier.size(16.dp)) },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("${testTagPrefix}_server_mode")
        )
    }
}

@Composable
private fun AuthDivider(label: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = BorderBlue)
        Text(label, style = MaterialTheme.typography.labelSmall, color = SecondaryText)
        HorizontalDivider(modifier = Modifier.weight(1f), color = BorderBlue)
    }
}

// 1. Welcome PulDaftar 2.0
@Composable
fun WelcomeScreen(
    vm: MainViewModel,
    onNavigate: (String) -> Unit,
    onLoggedIn: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLoading by vm.authLoading.collectAsStateWithLifecycle()
    val googleConfigured = remember(context) { GoogleAuthHelper.isConfigured(context) }
    var googleError by remember { mutableStateOf<String?>(null) }
    var localBusy by remember { mutableStateOf(false) }

    val startGoogleSignUp: () -> Unit = {
        if (!isLoading && !localBusy) {
            googleError = null
            scope.launch {
                localBusy = true
                try {
                    when (val res = GoogleAuthHelper.requestGoogleIdToken(context)) {
                        is GoogleAuthResult.Success -> {
                            vm.signInWithGoogle(res.idToken, res.nonce) { ok, msg ->
                                if (ok) onLoggedIn() else googleError = msg
                            }
                        }
                        GoogleAuthResult.Cancelled -> googleError = strings.googleCancelled
                        GoogleAuthResult.NoAccount -> googleError = strings.googleNoAccount
                        GoogleAuthResult.NotConfigured -> googleError = strings.googleNotConfigured
                        is GoogleAuthResult.Error -> googleError = res.message
                    }
                } finally {
                    localBusy = false
                }
            }
        }
    }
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
        Spacer(Modifier.height(12.dp))
        GoogleAuthButton(
            text = strings.googleSignUp,
            isLoading = isLoading || localBusy,
            onClick = startGoogleSignUp,
            testTag = "welcome_google_signup_btn"
        )
        if (!googleConfigured) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = strings.googleNotConfigured,
                style = MaterialTheme.typography.labelSmall,
                color = SecondaryText,
                textAlign = TextAlign.Center
            )
        }
        if (googleError != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = googleError!!,
                style = MaterialTheme.typography.bodySmall,
                color = ErrorRed,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(16.dp))
        TextButton(
            onClick = { onNavigate(Routes.LOGIN) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("welcome_login_btn")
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
    onOtpRequired: () -> Unit,
    onSwitchEmail: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLoading by vm.authLoading.collectAsStateWithLifecycle()

    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("+998 ") }
    var businessName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var useServerAuth by remember { mutableStateOf(false) }
    var localBusy by remember { mutableStateOf(false) }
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
                Spacer(Modifier.height(12.dp))
                AuthModeSelector(useServerAuth, { useServerAuth = it; error = null }, "signup_phone")
                Spacer(Modifier.height(14.dp))
                PulDaftarTextField(fullName, { fullName = it }, "Ism va familiya", leadingIcon = Icons.Outlined.Person, testTag = "signup_name_input")
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(phone, { phone = it }, "Telefon raqami", leadingIcon = Icons.Outlined.Phone, keyboardType = KeyboardType.Phone, testTag = "signup_phone_input")
                if (!useServerAuth) {
                    Spacer(Modifier.height(12.dp))
                    PulDaftarTextField(businessName, { businessName = it }, "Biznes nomi (ixtiyoriy)", leadingIcon = Icons.Outlined.Storefront, testTag = "signup_biz_input")
                }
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
                    text = if (useServerAuth) strings.otpSendCode else "Hisob yaratish",
                    onClick = {
                        if (isLoading || localBusy) return@PrimaryGradientButton
                        error = null
                        if (useServerAuth) {
                            when {
                                fullName.isBlank() -> error = "Ism va familiyani kiriting"
                                password.length < 6 -> error = "Parol kamida 6 ta belgidan iborat bo‘lsin"
                                else -> vm.requestOtpOnline(
                                    phone = phone,
                                    purpose = "REGISTER",
                                    fullName = fullName,
                                    password = password
                                ) { ok, msg ->
                                    if (ok) onOtpRequired() else error = msg
                                }
                            }
                        } else {
                            vm.register(fullName, phone, "", password, businessName) { ok, msg ->
                                if (ok) onRegistered() else error = msg
                            }
                        }
                    },
                    testTag = "signup_submit_btn"
                )
                Spacer(Modifier.height(14.dp))
                AuthDivider("yoki")
                Spacer(Modifier.height(14.dp))
                GoogleAuthButton(
                    text = strings.googleSignUp,
                    isLoading = isLoading || localBusy,
                    onClick = {
                        if (isLoading || localBusy) return@GoogleAuthButton
                        error = null
                        scope.launch {
                            localBusy = true
                            try {
                                when (val res = GoogleAuthHelper.requestGoogleIdToken(context)) {
                                    is GoogleAuthResult.Success -> vm.signInWithGoogle(res.idToken, res.nonce) { ok, msg ->
                                        if (ok) onRegistered() else error = msg
                                    }
                                    GoogleAuthResult.Cancelled -> error = strings.googleCancelled
                                    GoogleAuthResult.NoAccount -> error = strings.googleNoAccount
                                    GoogleAuthResult.NotConfigured -> error = strings.googleNotConfigured
                                    is GoogleAuthResult.Error -> error = res.message
                                }
                            } finally {
                                localBusy = false
                            }
                        }
                    },
                    testTag = "signup_phone_google_btn"
                )
            }
            TextButton(onClick = onSwitchEmail, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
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
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLoading by vm.authLoading.collectAsStateWithLifecycle()

    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var businessName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var useServerAuth by remember { mutableStateOf(false) }
    var localBusy by remember { mutableStateOf(false) }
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
                AuthModeSelector(useServerAuth, { useServerAuth = it; error = null }, "signup_email")
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(fullName, { fullName = it }, "Ism va familiya", leadingIcon = Icons.Outlined.Person, testTag = "signup_email_name_input")
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(email, { email = it }, "Email manzil", leadingIcon = Icons.Outlined.Email, keyboardType = KeyboardType.Email, testTag = "signup_email_input")
                if (!useServerAuth) {
                    Spacer(Modifier.height(12.dp))
                    PulDaftarTextField(businessName, { businessName = it }, "Biznes nomi (ixtiyoriy)", leadingIcon = Icons.Outlined.Storefront, testTag = "signup_email_biz_input")
                }
                Spacer(Modifier.height(12.dp))
                PulDaftarTextField(
                    password, { password = it }, "Parol",
                    leadingIcon = Icons.Outlined.Lock,
                    keyboardType = KeyboardType.Password,
                    visualTransformation = PasswordVisualTransformation(),
                    testTag = "signup_email_password_input"
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(18.dp))
                PrimaryGradientButton(
                    text = if (useServerAuth) "Serverda ro‘yxatdan o‘tish" else "Ro‘yxatdan o‘tish",
                    onClick = {
                        if (isLoading || localBusy) return@PrimaryGradientButton
                        error = null
                        if (useServerAuth) {
                            vm.registerOnline(fullName, "", email, password) { ok, msg ->
                                if (ok) onRegistered() else error = msg
                            }
                        } else {
                            vm.register(fullName, "", email, password, businessName) { ok, msg ->
                                if (ok) onRegistered() else error = msg
                            }
                        }
                    },
                    testTag = "signup_email_submit_btn"
                )
                Spacer(Modifier.height(14.dp))
                AuthDivider("yoki")
                Spacer(Modifier.height(14.dp))
                GoogleAuthButton(
                    text = strings.googleSignUp,
                    isLoading = isLoading || localBusy,
                    onClick = {
                        if (isLoading || localBusy) return@GoogleAuthButton
                        error = null
                        scope.launch {
                            localBusy = true
                            try {
                                when (val res = GoogleAuthHelper.requestGoogleIdToken(context)) {
                                    is GoogleAuthResult.Success -> vm.signInWithGoogle(res.idToken, res.nonce) { ok, msg ->
                                        if (ok) onRegistered() else error = msg
                                    }
                                    GoogleAuthResult.Cancelled -> error = strings.googleCancelled
                                    GoogleAuthResult.NoAccount -> error = strings.googleNoAccount
                                    GoogleAuthResult.NotConfigured -> error = strings.googleNotConfigured
                                    is GoogleAuthResult.Error -> error = res.message
                                }
                            } finally {
                                localBusy = false
                            }
                        }
                    },
                    testTag = "signup_email_google_btn"
                )
            }
            TextButton(onClick = onSwitchPhone, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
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
    onOtpRequired: () -> Unit,
    onForgotPassword: () -> Unit,
    onGoSignUp: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLoading by vm.authLoading.collectAsStateWithLifecycle()

    var contact by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var useServerAuth by remember { mutableStateOf(false) }
    var useOtpLogin by remember { mutableStateOf(false) }
    var localBusy by remember { mutableStateOf(false) }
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
                Text(
                    if (useServerAuth) "Bulutli sinxronizatsiya va server JWT sessiyasi bilan kiring."
                    else "Telefonda saqlangan lokal oflayn hisobingiz bilan kiring.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
                Spacer(Modifier.height(12.dp))
                AuthModeSelector(useServerAuth, { useServerAuth = it; if (!it) useOtpLogin = false; error = null }, "login")
                if (useServerAuth) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !useOtpLogin,
                            onClick = { useOtpLogin = false; error = null },
                            label = { Text(strings.otpPasswordTab, maxLines = 1) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("login_method_password")
                        )
                        FilterChip(
                            selected = useOtpLogin,
                            onClick = { useOtpLogin = true; error = null },
                            label = { Text(strings.otpLoginTab, maxLines = 1) },
                            leadingIcon = { Icon(Icons.Outlined.Sms, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("login_method_otp")
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                PulDaftarTextField(
                    contact,
                    { contact = it },
                    if (useServerAuth && useOtpLogin) "Telefon raqami (+998...)" else "Telefon yoki email",
                    leadingIcon = if (useServerAuth && useOtpLogin) Icons.Outlined.Phone else Icons.Outlined.AccountCircle,
                    keyboardType = if (useServerAuth && useOtpLogin) KeyboardType.Phone else KeyboardType.Text,
                    testTag = "login_contact_input"
                )
                if (!(useServerAuth && useOtpLogin)) {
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
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onForgotPassword, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Parolni unutdingizmi?", color = PrimaryBlue)
                    }
                }
                if (error != null) {
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                PrimaryGradientButton(
                    text = when {
                        useServerAuth && useOtpLogin -> strings.otpSendCode
                        useServerAuth -> "Serverga kirish"
                        else -> "Kirish"
                    },
                    icon = if (useServerAuth && useOtpLogin) Icons.Outlined.Sms else Icons.Filled.Login,
                    onClick = {
                        if (isLoading || localBusy) return@PrimaryGradientButton
                        error = null
                        when {
                            useServerAuth && useOtpLogin -> vm.requestOtpOnline(contact, "LOGIN") { ok, msg ->
                                if (ok) onOtpRequired() else error = msg
                            }
                            useServerAuth -> vm.loginOnline(contact, password) { ok, msg ->
                                if (ok) onLoggedIn() else error = msg
                            }
                            else -> vm.login(contact, password) { ok, msg ->
                                if (ok) onLoggedIn() else error = msg
                            }
                        }
                    },
                    testTag = "login_submit_btn"
                )
                Spacer(Modifier.height(14.dp))
                AuthDivider("yoki")
                Spacer(Modifier.height(14.dp))
                GoogleAuthButton(
                    text = strings.googleSignIn,
                    isLoading = isLoading || localBusy,
                    onClick = {
                        if (isLoading || localBusy) return@GoogleAuthButton
                        error = null
                        scope.launch {
                            localBusy = true
                            try {
                                when (val res = GoogleAuthHelper.requestGoogleIdToken(context)) {
                                    is GoogleAuthResult.Success -> vm.signInWithGoogle(res.idToken, res.nonce) { ok, msg ->
                                        if (ok) onLoggedIn() else error = msg
                                    }
                                    GoogleAuthResult.Cancelled -> error = strings.googleCancelled
                                    GoogleAuthResult.NoAccount -> error = strings.googleNoAccount
                                    GoogleAuthResult.NotConfigured -> error = strings.googleNotConfigured
                                    is GoogleAuthResult.Error -> error = res.message
                                }
                            } finally {
                                localBusy = false
                            }
                        }
                    },
                    testTag = "login_google_btn"
                )
            }
            SecondaryButton(text = "Yangi hisob yaratish", onClick = onGoSignUp, testTag = "login_go_signup_btn")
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
    val strings = LocalAppStrings.current
    val isLoading by vm.authLoading.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf("") }
    var useServerAuth by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = "Aloqa ma’lumoti", subtitle = "Tasdiqlash kodi yuborish", onBack = onBack)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PulDaftarCard {
                Text("Ro‘yxatdan o‘tgan telefon raqam yoki emailni kiriting.", style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
                Spacer(Modifier.height(12.dp))
                AuthModeSelector(useServerAuth, { useServerAuth = it; error = null }, "forgot")
                Spacer(Modifier.height(14.dp))
                PulDaftarTextField(
                    target,
                    { target = it },
                    if (useServerAuth) "Telefon raqami (+998...)" else "Telefon yoki email",
                    leadingIcon = Icons.Outlined.ContactMail,
                    keyboardType = if (useServerAuth) KeyboardType.Phone else KeyboardType.Text,
                    testTag = "forgot_target_input"
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryGradientButton(
                    text = if (isLoading) "Yuborilmoqda..." else strings.otpSendCode,
                    onClick = {
                        if (isLoading) return@PrimaryGradientButton
                        error = null
                        if (target.isBlank()) {
                            error = "Telefon raqami yoki emailni kiriting"
                            return@PrimaryGradientButton
                        }
                        if (useServerAuth) {
                            vm.requestOtpOnline(target, "RESET") { ok, msg ->
                                if (ok) onCodeSent() else error = msg
                            }
                        } else {
                            vm.startOtp(target, "RESET") { onCodeSent() }
                        }
                    },
                    testTag = "forgot_send_otp_btn"
                )
            }
        }
    }
}

// 7. OTP Verification (DevSMS Universal OTP + Offline Fallback)
@Composable
fun OtpVerificationScreen(
    vm: MainViewModel,
    authFlow: AuthFlowContext,
    onBack: () -> Unit,
    onVerified: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isLoading by vm.authLoading.collectAsStateWithLifecycle()

    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(if (authFlow.isServerFlow) strings.otpCodeSent else null) }
    var remainingCooldown by remember(authFlow.lastOtpIdempotencyKey, authFlow.cooldownSeconds) {
        mutableIntStateOf(if (authFlow.isServerFlow) authFlow.cooldownSeconds else 60)
    }

    LaunchedEffect(remainingCooldown) {
        if (remainingCooldown > 0) {
            delay(1000L)
            remainingCooldown--
        }
    }

    val submitCode: (String) -> Unit = { value ->
        if (!isLoading) {
            if (value.length != 6) {
                error = strings.otpInvalidCode
            } else {
                error = null
                statusNotice = null
                vm.verifyOtp(value) { ok, msg ->
                    if (ok) onVerified() else error = msg
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundTint)) {
        PulDaftarTopBar(title = strings.otpTitle, subtitle = authFlow.pendingTarget, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PulDaftarCard {
                Text(strings.otpSubtitle, style = MaterialTheme.typography.titleMedium, color = MainText)
                Spacer(Modifier.height(4.dp))
                Text(strings.otpPasteHint, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                if (!authFlow.devPreviewOtp.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    StatusBadge("Oflayn lokal rejim · Kod: ${authFlow.devPreviewOtp}", BadgeTone.WARNING)
                } else if (authFlow.isServerFlow) {
                    Spacer(Modifier.height(10.dp))
                    StatusBadge("DevSMS Universal OTP · ${authFlow.pendingPurpose}", BadgeTone.INFO)
                }
                Spacer(Modifier.height(18.dp))
                OtpSixDigitInput(
                    code = code,
                    onCodeChange = {
                        code = it
                        if (error != null) error = null
                    },
                    isError = error != null,
                    enabled = !isLoading,
                    onComplete = submitCode
                )
                if (statusNotice != null && error == null) {
                    Spacer(Modifier.height(10.dp))
                    Text(statusNotice!!, color = SuccessGreen, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(18.dp))
                PrimaryGradientButton(
                    text = if (isLoading) "Tekshirilmoqda..." else strings.otpVerify,
                    onClick = { submitCode(code) },
                    testTag = "otp_verify_btn"
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                        Spacer(Modifier.width(8.dp))
                    }
                    TextButton(
                        enabled = remainingCooldown == 0 && !isLoading,
                        onClick = {
                            error = null
                            if (authFlow.isServerFlow) {
                                vm.requestOtpOnline(
                                    phone = authFlow.pendingTarget,
                                    purpose = authFlow.pendingPurpose,
                                    fullName = authFlow.pendingFullName,
                                    password = authFlow.pendingPassword
                                ) { ok, msg ->
                                    if (ok) {
                                        code = ""
                                        remainingCooldown = 60
                                        statusNotice = strings.otpCodeSent
                                    } else {
                                        error = msg
                                    }
                                }
                            } else {
                                vm.startOtp(authFlow.pendingTarget, authFlow.pendingPurpose) {
                                    code = ""
                                    remainingCooldown = 60
                                }
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("otp_resend_btn")
                    ) {
                        Text(
                            text = if (remainingCooldown > 0) strings.otpResendIn.format(remainingCooldown) else strings.otpResend,
                            color = if (remainingCooldown > 0) SecondaryText else PrimaryBlue,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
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
