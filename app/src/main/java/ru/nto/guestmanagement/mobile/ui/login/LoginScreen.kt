package ru.nto.guestmanagement.mobile.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel

private val validCode = Regex("^[A-Za-z0-9]{4}$")

private class LoginViewModel(private val container: AppContainer) : ViewModel() {
    private val api = RequestsApi(container.httpClient)

    var code by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set
    var sessionChecked by mutableStateOf(false)
        private set
    var hasSavedCode by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            hasSavedCode = container.session.current() != null
            sessionChecked = true
        }
    }

    val canSubmit: Boolean
        get() = !loading && validCode.matches(code)

    fun updateCode(value: String) {
        code = value
        error = null
    }

    fun submit(onLoggedIn: () -> Unit) {
        if (!canSubmit) return
        error = null
        loading = true
        viewModelScope.launch {
            when (val result = api.auth(code)) {
                is ApiResult.Success -> {
                    container.session.save(code)
                    loading = false
                    onLoggedIn()
                }
                ApiResult.Unauthorized -> {
                    error = R.string.login_error_unknown_code
                    loading = false
                }
                ApiResult.Network -> {
                    error = R.string.login_error_network
                    loading = false
                }
                else -> {
                    error = R.string.login_error_other
                    loading = false
                }
            }
        }
    }
}

/**
 * Экран входа: поле кода, кнопка «Войти», запрос `/api/{code}/auth`,
 * сохранение кода в `container.session`, ошибки, сообщение «Сессия завершена» при [sessionExpired].
 * Если код уже сохранён с прошлого запуска — сразу вызвать [onLoggedIn].
 */
@Composable
fun LoginScreen(container: AppContainer, sessionExpired: Boolean, onLoggedIn: () -> Unit) {
    val vm: LoginViewModel = containerViewModel { LoginViewModel(container) }

    if (!vm.sessionChecked) {
        // Пока читаем сохранённый код, не показываем форму: иначе она мелькнёт перед списком.
        Box(Modifier.fillMaxSize())
        return
    }
    if (vm.hasSavedCode) {
        LaunchedEffect(Unit) { onLoggedIn() }
        Box(Modifier.fillMaxSize())
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.login_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = vm.code,
            onValueChange = vm::updateCode,
            label = { Text(stringResource(R.string.login_code_label)) },
            singleLine = true,
            enabled = !vm.loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TestIds.AUTH_CODE),
        )
        vm.error?.let { message ->
            Text(
                text = stringResource(message),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag(TestIds.AUTH_ERROR),
            )
        }
        if (sessionExpired) {
            Text(
                text = stringResource(R.string.login_session_expired),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag(TestIds.AUTH_SESSION_EXPIRED),
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { vm.submit(onLoggedIn) },
            enabled = vm.canSubmit,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TestIds.AUTH_SUBMIT),
        ) {
            Text(stringResource(R.string.login_submit))
        }
        if (vm.loading) {
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(modifier = Modifier.testTag(TestIds.AUTH_LOADING))
        }
    }
}
