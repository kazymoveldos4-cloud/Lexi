package kz.lexi.feature.auth

import androidx.compose.foundation.layout.*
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
fun AuthPanel(state: AuthUiState, signIn: String, signUp: String, send: (AuthUiAction) -> Unit) {
    val step = state.step
    // Retain only in composition. Never store credentials in saved state or route arguments.
    var password by remember(step) { mutableStateOf("") }
    var code by remember(step) { mutableStateOf("") }
    var visible by remember(step) { mutableStateOf(false) }
    val enabled = !state.loading
    val login = step == AuthStep.Login
    val codeStep = step == AuthStep.Verify || step == AuthStep.Reset
    val focus = LocalFocusManager.current
    fun dispatch(action: AuthUiAction) {
        focus.clearFocus()
        password = ""
        code = ""
        visible = false
        send(action)
    }
    val title = when (step) {
        AuthStep.Login -> stringResource(R.string.welcome)
        AuthStep.Register -> signUp
        AuthStep.Verify -> stringResource(R.string.verify)
        AuthStep.Forgot -> stringResource(R.string.recover)
        AuthStep.Reset -> stringResource(R.string.new_password)
    }
    val submit = when (step) {
        AuthStep.Login -> signIn
        AuthStep.Register -> stringResource(R.string.create)
        AuthStep.Verify -> stringResource(R.string.confirm)
        AuthStep.Forgot -> stringResource(R.string.send_code)
        AuthStep.Reset -> stringResource(R.string.change)
    }
    key(step) {
        BoxWithConstraints(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            val viewport = maxHeight
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = viewport).padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s32),
            ) {
                Text(stringResource(R.string.v4_auth_panel_brand), style = LexiType.display.copy(fontSize = 32.sp, lineHeight = 42.sp))
                Spacer(Modifier.height(LexiSpace.s24))
                Text(title, Modifier.semantics { heading() },
                    style = LexiType.display.copy(fontSize = 32.sp, lineHeight = 42.sp))
                Spacer(Modifier.height(LexiSpace.s8))
                Text(state.notice?.let { stringResource(it) } ?: stringResource(when (step) {
                    AuthStep.Login -> R.string.tagline
                    AuthStep.Register -> R.string.password_hint
                    AuthStep.Forgot -> R.string.recovery_hint
                    AuthStep.Verify, AuthStep.Reset -> R.string.code_hint
                }), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Adaptive.supporting)
                val spacious = login && viewport >= 720.dp
                if (spacious) Spacer(Modifier.height(LexiSpace.s20))
                LexiMascot(LocalCompanion.current.type, Modifier.align(Alignment.End)
                    .size(if (viewport < 600.dp) 64.dp else 105.dp))
                if (spacious) Spacer(Modifier.height(LexiSpace.s8))
                LexiTextField(
                    state.email, { send(AuthUiAction.EmailChanged(it)) }, stringResource(R.string.email),
                    placeholder = if (codeStep) null else stringResource(R.string.v4_auth_panel_example),
                    enabled = enabled && !codeStep, keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = if (step == AuthStep.Forgot) ImeAction.Done else ImeAction.Next,
                    ),
                )
                if (codeStep) {
                    Spacer(Modifier.height(LexiSpace.s20))
                    LexiTextField(
                        code, { code = it.trim() }, stringResource(R.string.code), enabled = enabled,
                        transformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword,
                            imeAction = if (step == AuthStep.Reset) ImeAction.Next else ImeAction.Done),
                    )
                }
                if (step != AuthStep.Forgot && step != AuthStep.Verify) {
                    Spacer(Modifier.height(LexiSpace.s20))
                    LexiPasswordField(password, { password = it }, visible, { visible = it }, enabled = enabled)
                }
                if (login) {
                    TextButton(enabled = enabled, onClick = { dispatch(AuthUiAction.Open(AuthStep.Forgot)) }) {
                        Text(stringResource(R.string.forgot))
                    }
                }
                (state.error ?: state.validation)?.let { problem ->
                    val text = stringResource(message(problem, codeStep))
                    LexiCard(Modifier.fillMaxWidth(), color = Adaptive.errorContainer) {
                        Text(text, Modifier.semantics { error(text); liveRegion = LiveRegionMode.Polite })
                    }
                }
                Spacer(Modifier.height(if (spacious && state.error == null) 52.dp else LexiSpace.s24))
                LexiPrimaryButton(submit, loading = state.loading, onClick = {
                    dispatch(when (step) {
                        AuthStep.Login -> AuthUiAction.SignIn(password.toCharArray())
                        AuthStep.Register -> AuthUiAction.SignUp(password.toCharArray())
                        AuthStep.Verify -> AuthUiAction.Verify(code.toCharArray())
                        AuthStep.Forgot -> AuthUiAction.SendRecovery
                        AuthStep.Reset -> AuthUiAction.Reset(code.toCharArray(), password.toCharArray())
                    })
                })
                Spacer(Modifier.height(LexiSpace.s8))
                if (login) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.no_account), Modifier.weight(1f, fill = false), style = LexiType.label)
                        TextButton(enabled = enabled, onClick = { dispatch(AuthUiAction.Open(AuthStep.Register)) }) {
                            Text(signUp)
                        }
                    }
                } else {
                    if (codeStep) TextButton(enabled = enabled, onClick = {
                        dispatch(if (step == AuthStep.Reset) AuthUiAction.SendRecovery else AuthUiAction.Resend)
                    }) { Text(stringResource(R.string.resend)) }
                    TextButton(enabled = enabled, onClick = { dispatch(AuthUiAction.Open(AuthStep.Login)) }) {
                        Text(signIn)
                    }
                }
            }
        }
    }
}
