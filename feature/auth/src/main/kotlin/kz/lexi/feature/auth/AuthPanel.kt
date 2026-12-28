package kz.lexi.feature.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.lexi.core.common.*
import kz.lexi.core.designsystem.*

private fun message(error: AppError, codeStep: Boolean) = when (error) {
    NetworkError.Offline -> R.string.offline
    NetworkError.Timeout -> R.string.timeout
    NetworkError.RateLimited -> R.string.limit
    is NetworkError.Server -> R.string.server
    is StorageError -> R.string.storage
    is AuthenticationError -> if (codeStep) R.string.bad_code else R.string.credentials
    is ValidationError -> when (error.field) {
        "email" -> R.string.bad_email
        "password" -> R.string.bad_password
        "otp" -> R.string.bad_code
        else -> R.string.failed
    }
    else -> R.string.failed
}

@Composable
fun AuthPanel(state: AuthUiState, signIn: String, signUp: String, send: (AuthUiAction) -> Unit,
    handleBack: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> }) {
    val step = state.step
    val dark = isSystemInDarkTheme()
    val ink = if (dark) Color.White else Color(0xFF101010)
    val link = if (dark) Color(0xFF80B7FF) else Color(0xFF0062EF)
    val bg = if (dark) Color(0xFF101010) else Color.White
    val focus = LocalFocusManager.current
    // No secret enters SavedStateHandle, navigation arguments, or a persistent store.
    var password by remember(step) { mutableStateOf("") }
    var confirmation by remember(step) { mutableStateOf("") }
    var code by remember(step) { mutableStateOf("") }
    var reset by remember(step) { mutableStateOf(false) }
    var issue by remember(step) { mutableStateOf<String?>(null) }
    val enabled = !state.loading
    val otp = step == AuthStep.Verify || step == AuthStep.Reset && !reset
    val login = step == AuthStep.Login
    val register = step == AuthStep.Register
    fun dispatch(action: AuthUiAction) {
        focus.clearFocus()
        password = ""
        confirmation = ""
        code = ""
        issue = null
        send(action)
    }
    fun open(target: AuthStep) = dispatch(AuthUiAction.Open(target))
    fun back() {
        if (!enabled) return
        if (reset) {
            reset = false
            password = ""
            confirmation = ""
            code = ""
            issue = null
        } else open(when (step) {
            AuthStep.Forgot -> AuthStep.Login
            AuthStep.Reset -> AuthStep.Forgot
            AuthStep.Verify -> AuthStep.Register
            else -> AuthStep.Welcome
        })
    }
    handleBack(step != AuthStep.Welcome) { back() }
    LaunchedEffect(state.error) {
        if (state.error != null && reset) reset = false
    }
    CompositionLocalProvider(LocalContentColor provides ink) {
        BoxWithConstraints(Modifier.fillMaxSize().background(bg).imePadding(), contentAlignment = Alignment.TopCenter) {
            val height = maxHeight
            val width = maxWidth.coerceAtMost(430.dp)
            if (step == AuthStep.Welcome) {
                Welcome(width, height, signIn, { open(AuthStep.Register) }, { open(AuthStep.Login) })
                return@BoxWithConstraints
            }
            val title = when (step) {
                AuthStep.Login -> stringResource(R.string.welcome)
                AuthStep.Register -> signUp
                AuthStep.Verify -> stringResource(R.string.verify)
                AuthStep.Forgot -> stringResource(R.string.recover)
                AuthStep.Reset -> if (reset) stringResource(R.string.new_password) else "Қалпына келтіру коды"
                else -> return@BoxWithConstraints
            }
            val size = when {
                login || register -> 34
                step == AuthStep.Forgot -> 25
                otp && step == AuthStep.Reset -> 27
                else -> 30
            }
            key(step, reset) {
                Column(Modifier.width(width).verticalScroll(rememberScrollState()).heightIn(min = height)) {
                    EntryHeader(enabled = enabled, back = ::back)
                    Column(Modifier.padding(horizontal = 24.dp)) {
                        Spacer(Modifier.height(20.dp))
                        Text(title, Modifier.semantics { heading() }, style = LexiType.display.copy(
                            fontSize = size.sp, lineHeight = (size + 6).sp))
                        Spacer(Modifier.height(if (height < 700.dp) 20.dp else 44.dp))
                        if (otp) {
                            EntryField("Растау коды", code, { code = it.trim(); issue = null }, enabled,
                                KeyboardType.NumberPassword, "–  –  –  –  –  –  –  –")
                            Spacer(Modifier.height(8.dp))
                            Text("Поштаңдағы растау хатын тексер.", style = LexiType.body)
                        } else {
                            if (!reset) EntryField(stringResource(R.string.email), state.email,
                                { send(AuthUiAction.EmailChanged(it)) }, enabled, KeyboardType.Email, "name@example.com")
                            if (login || register || reset) {
                                if (!reset) Spacer(Modifier.height(14.dp))
                                EntryField(if (reset) title else "Құпиясөз", password,
                                    { password = it; issue = null }, enabled, KeyboardType.Password, "••••••••")
                                if (!login) {
                                    Spacer(Modifier.height(14.dp))
                                    EntryField("Құпиясөзді растау", confirmation, { confirmation = it; issue = null },
                                        enabled, KeyboardType.Password, "••••••••")
                                }
                            }
                            if (login) TextButton({ open(AuthStep.Forgot) }, enabled = enabled,
                                contentPadding = PaddingValues(0.dp)) {
                                Text(stringResource(R.string.forgot), color = link, style = LexiType.label)
                            }
                        }
                        val error = issue ?: state.error?.let { stringResource(message(it, otp || reset)) }
                        val notice = state.notice?.takeIf { !otp }?.let { stringResource(it) }
                        (error ?: notice)?.let {
                            Text(it, Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                color = if (error != null) MaterialTheme.colorScheme.error else ink)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val submit = when {
                        otp -> "Растау"
                        reset -> "Сақтау"
                        login -> signIn
                        register -> signUp
                        else -> "Код жіберу"
                    }
                    LexiPrimaryButton(submit, {
                        when {
                            otp && (code.length !in 6..10 || code.any { it !in '0'..'9' }) ->
                                issue = "Кодты тексеріңіз."
                            otp && step == AuthStep.Reset -> {
                                focus.clearFocus()
                                reset = true
                            }
                            (reset || register) && password != confirmation -> issue = "Құпиясөздер сәйкес келмейді."
                            reset -> dispatch(AuthUiAction.Reset(code.toCharArray(), password.toCharArray()))
                            otp -> dispatch(AuthUiAction.Verify(code.toCharArray()))
                            login -> dispatch(AuthUiAction.SignIn(password.toCharArray()))
                            register -> dispatch(AuthUiAction.SignUp(password.toCharArray()))
                            else -> dispatch(AuthUiAction.SendRecovery)
                        }
                    }, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp), loading = state.loading,
                        enabled = step != AuthStep.Forgot || state.resendSeconds == 0,
                        fill = Color(0xFF087FFF), foreground = Color.White)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically) {
                        val prompt = when {
                            login -> "Аккаунтың жоқ па?"
                            register -> "Аккаунтың бар ма?"
                            otp -> "Код келмеді ме?"
                            else -> ""
                        }
                        if (prompt.isNotEmpty()) Text(prompt, Modifier.weight(1f, fill = false), style = LexiType.body)
                        TextButton({
                            when {
                                login -> open(AuthStep.Register)
                                otp -> dispatch(if (step == AuthStep.Reset) AuthUiAction.SendRecovery else AuthUiAction.Resend)
                                else -> open(AuthStep.Login)
                            }
                        }, enabled = enabled && (!otp || state.resendSeconds == 0)) {
                            Text(when {
                                login -> signUp
                                register -> signIn
                                otp -> "Қайта жіберу" + if (state.resendSeconds > 0) " (${state.resendSeconds})" else ""
                                else -> "Кіру бетіне оралу"
                            }, style = LexiType.label, color = ink)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun EntryField(label: String, value: String, change: (String) -> Unit, enabled: Boolean,
    kind: KeyboardType, hint: String) {
    val dark = isSystemInDarkTheme()
    val secret = kind == KeyboardType.Password
    val otp = kind == KeyboardType.NumberPassword
    var visible by remember { mutableStateOf(false) }
    val fill = if (dark) Color(0xFF242424) else Color(0xFFF2F3F5)
    Text(label, style = LexiType.label)
    Spacer(Modifier.height(7.dp))
    TextField(value, change, Modifier.fillMaxWidth().heightIn(min = if (otp) 60.dp else 58.dp)
        .semantics { contentDescription = label }, enabled = enabled, singleLine = true,
        shape = RoundedCornerShape(16.dp), textStyle = LexiType.input,
        placeholder = { Text(hint, style = LexiType.input) },
        keyboardOptions = KeyboardOptions(keyboardType = kind, autoCorrectEnabled = false),
        visualTransformation = if (otp || secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (!secret) null else ({
            TextButton({ visible = !visible }, enabled = enabled) {
                Text(if (visible) "Жасыру" else "Көрсету", style = LexiType.caption)
            }
        }), colors = TextFieldDefaults.colors(
            focusedContainerColor = fill, unfocusedContainerColor = fill, disabledContainerColor = fill,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent))
}

@Composable
private fun Welcome(width: Dp, height: Dp, signIn: String, start: () -> Unit, login: () -> Unit) {
    val ratio = width.value / 393f
    Column(Modifier.width(width).verticalScroll(rememberScrollState()).heightIn(min = height)) {
        Text("lexi.", Modifier.padding(start = 28.dp, top = 28.dp), style = LexiType.display.copy(fontSize = 38.sp))
        Spacer(Modifier.height(48.dp))
        fun bannerStyle() = LexiType.display.copy(fontSize = (36 * ratio).sp)
        Text("Жаңа тіл.", Modifier.padding(start = 28.dp).rotate(-4f).background(Color(0xFFFFC83D))
            .padding(horizontal = 14.dp, vertical = 9.dp), color = Color(0xFF101010), style = bannerStyle())
        Text("Жаңа әлем.", Modifier.padding(start = width * .2f, top = 12.dp).rotate(4f)
            .background(Color(0xFF087FFF)).padding(horizontal = 14.dp, vertical = 9.dp),
            color = Color.White, style = bannerStyle())
        Spacer(Modifier.weight(1f))
        Box {
            LexiMascot(MascotType.Ocean, Modifier.fillMaxWidth().height(width * (502f / 393)).clipToBounds(),
                frame = MascotFrame.Welcome, onTap = null)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xFF0062EF))
                .padding(horizontal = 24.dp, vertical = 16.dp)) {
                LexiPrimaryButton("Бастау", start, fill = Color.White, foreground = Color(0xFF101010))
                Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    Text("Аккаунтың бар ма?", Modifier.weight(1f, false), color = Color.White, style = LexiType.body)
                    TextButton(login) { Text(signIn, color = Color.White) }
                }
            }
        }
    }
}
