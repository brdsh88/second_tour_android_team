package ru.nto.guestmanagement.mobile.ui.form

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.CreateRequestBody
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.toApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel

private val phonePattern = Regex("^\\+7\\d{10}$")
private val datePattern = Regex("^\\d{2}\\.\\d{2}\\.\\d{4}$")
private val timePattern = Regex("^\\d{2}:\\d{2}$")
private val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

private fun parseDate(value: String): LocalDate? =
    if (datePattern.matches(value)) runCatching { LocalDate.parse(value, dateFormatter) }.getOrNull() else null

private fun parseTime(value: String): LocalTime? =
    if (timePattern.matches(value)) runCatching { LocalTime.parse(value, timeFormatter) }.getOrNull() else null

private data class ClientErrors(
    @StringRes val fullName: Int? = null,
    @StringRes val phone: Int? = null,
    @StringRes val organization: Int? = null,
    @StringRes val purpose: Int? = null,
    @StringRes val date: Int? = null,
    @StringRes val validFrom: Int? = null,
    @StringRes val validTo: Int? = null,
) {
    val hasAny: Boolean
        get() = fullName != null || phone != null || organization != null || purpose != null ||
            date != null || validFrom != null || validTo != null
}

private class RequestFormViewModel(private val container: AppContainer) : ViewModel() {
    private val api = RequestsApi(container.httpClient)

    var fullName by mutableStateOf("")
        private set
    var phone by mutableStateOf("")
        private set
    var organization by mutableStateOf("")
        private set
    var purpose by mutableStateOf("")
        private set
    var date by mutableStateOf("")
        private set
    var timeFrom by mutableStateOf("")
        private set
    var timeTo by mutableStateOf("")
        private set
    var submitting by mutableStateOf(false)
        private set
    var clientErrors by mutableStateOf(ClientErrors())
        private set
    var serverErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var commonError by mutableStateOf<Int?>(null)
        private set

    private var attempted = false

    fun updateFullName(value: String) {
        fullName = value
        serverErrors = serverErrors - "fullName"
        revalidate()
    }

    fun updatePhone(value: String) {
        phone = value
        serverErrors = serverErrors - "phone"
        revalidate()
    }

    fun updateOrganization(value: String) {
        organization = value
        serverErrors = serverErrors - "organization"
        revalidate()
    }

    fun updatePurpose(value: String) {
        purpose = value
        serverErrors = serverErrors - "purpose"
        revalidate()
    }

    fun updateDate(value: String) {
        date = value
        // Ошибки validFrom/validTo с сервера относятся ко времени, а не к дате: правка даты их не сбрасывает.
        revalidate()
    }

    fun updateTimeFrom(value: String) {
        timeFrom = value
        serverErrors = serverErrors - "validFrom"
        revalidate()
    }

    fun updateTimeTo(value: String) {
        timeTo = value
        serverErrors = serverErrors - "validTo"
        revalidate()
    }

    private fun revalidate() {
        if (attempted) clientErrors = validate()
    }

    private fun validate(): ClientErrors {
        val now = container.timeProvider.now()
        val name = fullName.trim()
        val phoneValue = phone.trim()
        val organizationValue = organization.trim()
        val purposeValue = purpose.trim()
        val dateValue = date.trim()
        val fromValue = timeFrom.trim()
        val toValue = timeTo.trim()

        val parsedDate = parseDate(dateValue)
        val parsedFrom = parseTime(fromValue)
        val parsedTo = parseTime(toValue)

        var errors = ClientErrors(
            fullName = if (name.length !in 5..150) R.string.form_error_full_name else null,
            phone = if (!phonePattern.matches(phoneValue)) R.string.form_error_phone else null,
            organization = if (organizationValue.length > 150) R.string.form_error_organization else null,
            purpose = if (purposeValue.length !in 5..200) R.string.form_error_purpose else null,
            date = if (parsedDate == null) R.string.form_error_date else null,
            validFrom = if (parsedFrom == null) R.string.form_error_time_from_format else null,
            validTo = if (parsedTo == null) R.string.form_error_time_to_format else null,
        )

        if (parsedDate != null && parsedFrom != null) {
            val from = parsedDate.atTime(parsedFrom)
            if (from.isBefore(now)) {
                errors = errors.copy(validFrom = R.string.form_error_time_from_past)
            }
            if (parsedTo != null) {
                val to = parsedDate.atTime(parsedTo)
                if (!to.isAfter(from) || to.toLocalDate() != from.toLocalDate()) {
                    errors = errors.copy(validTo = R.string.form_error_time_to_order)
                }
            }
        }
        return errors
    }

    fun submit(onCreated: () -> Unit, onSessionExpired: () -> Unit) {
        if (submitting) return
        attempted = true
        serverErrors = emptyMap()
        commonError = null
        clientErrors = validate()
        if (clientErrors.hasAny) return

        submitting = true
        viewModelScope.launch {
            val code = container.session.current()
            if (code == null) {
                submitting = false
                onSessionExpired()
                return@launch
            }
            when (val result = api.create(code, buildRequest())) {
                is ApiResult.Success -> {
                    submitting = false
                    onCreated()
                }
                ApiResult.Unauthorized -> {
                    container.session.clear()
                    submitting = false
                    onSessionExpired()
                }
                is ApiResult.FieldErrors -> {
                    serverErrors = result.errors
                    submitting = false
                }
                is ApiResult.Conflict -> {
                    commonError = R.string.form_error_duplicate
                    submitting = false
                }
                ApiResult.Network -> {
                    commonError = R.string.form_error_network
                    submitting = false
                }
                else -> {
                    commonError = R.string.form_error_other
                    submitting = false
                }
            }
        }
    }

    private fun buildRequest(): CreateRequestBody {
        val parsedDate = parseDate(date.trim()) ?: error("validated date")
        val from: LocalDateTime = parsedDate.atTime(parseTime(timeFrom.trim()) ?: error("validated time"))
        val to: LocalDateTime = parsedDate.atTime(parseTime(timeTo.trim()) ?: error("validated time"))
        return CreateRequestBody(
            fullName = fullName.trim(),
            phone = phone.trim(),
            organization = organization.trim().ifEmpty { null },
            purpose = purpose.trim(),
            validFrom = from.toApi(),
            validTo = to.toApi(),
        )
    }
}

/**
 * Форма новой заявки: поля, клиентская валидация (время «сейчас» — `container.timeProvider`),
 * ошибки сервера, защита от повторной отправки. После успеха вызвать [onCreated].
 */
@Composable
fun RequestFormScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: RequestFormViewModel = containerViewModel { RequestFormViewModel(container) }

    val fullNameError = vm.clientErrors.fullName?.let { stringResource(it) } ?: vm.serverErrors["fullName"]
    val phoneError = vm.clientErrors.phone?.let { stringResource(it) } ?: vm.serverErrors["phone"]
    val organizationError = vm.clientErrors.organization?.let { stringResource(it) } ?: vm.serverErrors["organization"]
    val purposeError = vm.clientErrors.purpose?.let { stringResource(it) } ?: vm.serverErrors["purpose"]
    val dateError = vm.clientErrors.date?.let { stringResource(it) }
    val validFromError = vm.clientErrors.validFrom?.let { stringResource(it) } ?: vm.serverErrors["validFrom"]
    val validToError = vm.clientErrors.validTo?.let { stringResource(it) } ?: vm.serverErrors["validTo"]
    val commonError = vm.commonError?.let { stringResource(it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag(TestIds.FORM_BACK),
            ) {
                Text(stringResource(R.string.action_back))
            }
            Text(
                text = stringResource(R.string.form_title),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        FormField(
            value = vm.fullName,
            onValueChange = vm::updateFullName,
            label = R.string.form_full_name,
            tag = TestIds.FORM_FULL_NAME,
            errorTag = TestIds.FORM_ERROR_FULL_NAME,
            error = fullNameError,
            enabled = !vm.submitting,
        )
        FormField(
            value = vm.phone,
            onValueChange = vm::updatePhone,
            label = R.string.form_phone,
            tag = TestIds.FORM_PHONE,
            errorTag = TestIds.FORM_ERROR_PHONE,
            error = phoneError,
            enabled = !vm.submitting,
        )
        FormField(
            value = vm.organization,
            onValueChange = vm::updateOrganization,
            label = R.string.form_organization,
            tag = TestIds.FORM_ORGANIZATION,
            errorTag = TestIds.FORM_ERROR_ORGANIZATION,
            error = organizationError,
            enabled = !vm.submitting,
        )
        FormField(
            value = vm.purpose,
            onValueChange = vm::updatePurpose,
            label = R.string.form_purpose,
            tag = TestIds.FORM_PURPOSE,
            errorTag = TestIds.FORM_ERROR_PURPOSE,
            error = purposeError,
            enabled = !vm.submitting,
        )
        FormField(
            value = vm.date,
            onValueChange = vm::updateDate,
            label = R.string.form_date,
            tag = TestIds.FORM_DATE,
            errorTag = TestIds.FORM_ERROR_DATE,
            error = dateError,
            enabled = !vm.submitting,
        )
        FormField(
            value = vm.timeFrom,
            onValueChange = vm::updateTimeFrom,
            label = R.string.form_time_from,
            tag = TestIds.FORM_TIME_FROM,
            errorTag = TestIds.FORM_ERROR_VALID_FROM,
            error = validFromError,
            enabled = !vm.submitting,
        )
        FormField(
            value = vm.timeTo,
            onValueChange = vm::updateTimeTo,
            label = R.string.form_time_to,
            tag = TestIds.FORM_TIME_TO,
            errorTag = TestIds.FORM_ERROR_VALID_TO,
            error = validToError,
            enabled = !vm.submitting,
        )

        commonError?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.FORM_ERROR_COMMON),
            )
        }

        if (vm.submitting) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.testTag(TestIds.FORM_LOADING))
            }
        }

        Button(
            onClick = { vm.submit(onCreated, onSessionExpired) },
            enabled = !vm.submitting,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TestIds.FORM_SUBMIT),
        ) {
            Text(stringResource(R.string.form_submit))
        }
    }
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    tag: String,
    errorTag: String,
    error: String?,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource(label)) },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag),
        )
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(errorTag),
            )
        }
    }
}
