package kz.lexi.feature.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import kz.lexi.core.common.*

private fun message(error: AppError): String = when (error) {
    NetworkError.Offline -> "Интернет байланысын тексеріңіз."
    NetworkError.Timeout -> "Жауап күту уақыты аяқталды."
    NetworkError.RateLimited -> "Тым көп сұрау жіберілді. Кейінірек қайталаңыз."
    is NetworkError.Server -> "Сервер уақытша қолжетімсіз."
    is StorageError -> "Сеансты сақтау мүмкін болмады."
    is ValidationError -> when (error.field) {
        "email" -> "Электрондық пошта мекенжайын тексеріңіз."
        "password" -> "Кемінде 8 таңбадан тұратын қауіпсіз құпиясөз енгізіңіз."
        "otp" -> "Соңғы хаттағы кодты тексеріңіз (6–10 цифр)."
        else -> "Сұрауды орындау мүмкін болмады."
    }
    else -> "Деректерді тексеріңіз немесе кейінірек қайталаңыз."
}

@Composable
fun AuthPanel(state: AuthUiState, signIn: String, signUp: String, send: (AuthUiAction) -> Unit) {
    val step = state.step
    var password by remember(step) { mutableStateOf("") }
    var code by remember(step) { mutableStateOf("") }
    var visible by remember(step) { mutableStateOf(false) }
    val enabled = !state.loading
    fun dispatch(action: AuthUiAction) {
        password = ""
        code = ""
        visible = false
        send(action)
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val title = when (step) {
            AuthStep.Login -> signIn
            AuthStep.Register -> signUp
            AuthStep.Verify -> "Поштаны растау"
            AuthStep.Forgot -> "Құпиясөзді қалпына келтіру"
            AuthStep.Reset -> "Жаңа құпиясөз"
        }
        Text(title, style = MaterialTheme.typography.headlineMedium)
        state.notice?.let { Text(it) }
        OutlinedTextField(state.email, { send(AuthUiAction.EmailChanged(it)) },
            Modifier.fillMaxWidth(), enabled = enabled && step !in listOf(AuthStep.Verify, AuthStep.Reset),
            singleLine = true, label = { Text("Электрондық пошта") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        if (step == AuthStep.Verify || step == AuthStep.Reset) {
            OutlinedTextField(code, { code = it.trim() },
                Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                label = { Text("Растау коды") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        }
        if (step != AuthStep.Forgot && step != AuthStep.Verify) {
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = enabled,
                singleLine = true, label = { Text("Құпиясөз") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton(enabled = enabled, onClick = { visible = !visible }) {
                    Text(if (visible) "Жасыру" else "Көрсету")
                } })
        }
        state.error?.let { Text(message(it), color = MaterialTheme.colorScheme.error) }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(enabled = enabled, modifier = Modifier.fillMaxWidth(), onClick = {
            dispatch(when (step) {
                AuthStep.Login -> AuthUiAction.SignIn(password.toCharArray())
                AuthStep.Register -> AuthUiAction.SignUp(password.toCharArray())
                AuthStep.Verify -> AuthUiAction.Verify(code.toCharArray())
                AuthStep.Forgot -> AuthUiAction.SendRecovery
                AuthStep.Reset -> AuthUiAction.Reset(code.toCharArray(), password.toCharArray())
            })
        }) { Text(when (step) {
            AuthStep.Login -> "Жүйеге кіру"
            AuthStep.Register -> "Тіркелгіні жасау"
            AuthStep.Forgot -> "Код жіберу"
            AuthStep.Verify -> "Растау"
            AuthStep.Reset -> "Құпиясөзді өзгерту"
        }) }
        if (step == AuthStep.Login) {
            TextButton(enabled = enabled, onClick = { dispatch(AuthUiAction.Open(AuthStep.Register)) }) { Text(signUp) }
            TextButton(enabled = enabled, onClick = { dispatch(AuthUiAction.Open(AuthStep.Forgot)) }) { Text("Құпиясөзді ұмыттыңыз ба?") }
        } else {
            if (step == AuthStep.Verify || step == AuthStep.Reset) {
                TextButton(enabled = enabled, onClick = {
                    dispatch(if (step == AuthStep.Reset) AuthUiAction.SendRecovery else AuthUiAction.Resend)
                }) { Text("Кодты қайта жіберу") }
            }
            TextButton(enabled = enabled, onClick = { dispatch(AuthUiAction.Open(AuthStep.Login)) }) { Text(signIn) }
        }
    }
}
