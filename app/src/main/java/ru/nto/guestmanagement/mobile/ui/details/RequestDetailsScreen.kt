package ru.nto.guestmanagement.mobile.ui.details

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestDetails
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.formatDateTime
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

private class RequestDetailsViewModel(
    private val container: AppContainer,
    private val requestId: Long,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private val refreshGate = RefreshGate()

    var details by mutableStateOf<RequestDetails?>(null)
        private set
    var firstLoadDone by mutableStateOf(false)
        private set
    var initialLoading by mutableStateOf(false)
        private set
    var initialError by mutableStateOf(false)
        private set
    var offline by mutableStateOf(false)
        private set
    var cancelError by mutableStateOf<Int?>(null)
        private set
    var cancelling by mutableStateOf(false)
        private set

    fun onResume() {
        load()
    }

    fun refresh() {
        load()
    }

    fun retry() {
        load()
    }

    private fun load() {
        refreshGate.launch(viewModelScope) {
            if (!firstLoadDone) initialLoading = true
            val code = container.session.current()
            if (code == null) {
                initialLoading = false
                onSessionExpired()
                return@launch
            }
            when (val result = api.get(code, requestId)) {
                is ApiResult.Success -> {
                    details = result.value
                    firstLoadDone = true
                    initialLoading = false
                    initialError = false
                    offline = false
                }
                ApiResult.Unauthorized -> {
                    container.session.clear()
                    onSessionExpired()
                }
                else -> {
                    initialLoading = false
                    if (firstLoadDone) {
                        offline = true
                        initialError = false
                    } else {
                        initialError = true
                        offline = false
                    }
                }
            }
        }
    }

    fun cancel() {
        if (cancelling) return
        cancelling = true
        viewModelScope.launch {
            try {
                val code = container.session.current()
                if (code == null) {
                    onSessionExpired()
                    return@launch
                }
                when (val result = api.cancel(code, requestId)) {
                    is ApiResult.Success -> {
                        details = result.value
                        cancelError = null
                    }
                    ApiResult.Unauthorized -> {
                        container.session.clear()
                        onSessionExpired()
                    }
                    is ApiResult.Conflict -> {
                        cancelError = R.string.details_cancel_conflict
                        refreshGate.cancel()
                        load()
                    }
                    ApiResult.Network -> {
                        cancelError = R.string.details_cancel_network
                    }
                    else -> {
                        cancelError = R.string.details_cancel_other
                    }
                }
            } finally {
                cancelling = false
            }
        }
    }
}

/**
 * Детали заявки [requestId]: все поля, комментарий охраны, отмена с подтверждением,
 * обработка `409`, обновление и повтор при ошибке, возврат.
 */
@Composable
fun RequestDetailsScreen(
    container: AppContainer,
    requestId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: RequestDetailsViewModel = containerViewModel {
        RequestDetailsViewModel(container, requestId, onSessionExpired)
    }
    var showConfirm by rememberSaveable { mutableStateOf(false) }

    ResumeEffect { vm.onResume() }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag(TestIds.DETAILS_BACK),
            ) {
                Text(stringResource(R.string.action_back))
            }
            Text(
                text = stringResource(R.string.details_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { vm.refresh() },
                modifier = Modifier.testTag(TestIds.DETAILS_REFRESH),
            ) {
                Text(stringResource(R.string.action_refresh))
            }
        }

        if (vm.offline) {
            Text(
                text = stringResource(R.string.offline),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag(TestIds.DETAILS_OFFLINE),
            )
        }

        val current = vm.details
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    vm.initialError -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.details_error),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.testTag(TestIds.DETAILS_ERROR),
                            )
                            TextButton(
                                onClick = { vm.retry() },
                                modifier = Modifier.testTag(TestIds.DETAILS_RETRY),
                            ) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                    vm.initialLoading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DetailField(
                    label = R.string.details_label_id,
                    value = current.id.toString(),
                    tag = TestIds.DETAILS_ID,
                )
                DetailField(
                    label = R.string.details_label_name,
                    value = current.fullName,
                    tag = TestIds.DETAILS_NAME,
                )
                DetailField(
                    label = R.string.details_label_phone,
                    value = current.phone,
                    tag = TestIds.DETAILS_PHONE,
                )
                current.organization?.takeIf { it.isNotBlank() }?.let { organization ->
                    DetailField(
                        label = R.string.details_label_organization,
                        value = organization,
                        tag = TestIds.DETAILS_ORGANIZATION,
                    )
                }
                DetailField(
                    label = R.string.details_label_purpose,
                    value = current.purpose,
                    tag = TestIds.DETAILS_PURPOSE,
                )
                DetailField(
                    label = R.string.details_label_from,
                    value = formatDateTime(current.validFrom),
                    tag = TestIds.DETAILS_VALID_FROM,
                )
                DetailField(
                    label = R.string.details_label_to,
                    value = formatDateTime(current.validTo),
                    tag = TestIds.DETAILS_VALID_TO,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.details_label_status),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    StatusLabel(
                        status = current.status,
                        tag = TestIds.DETAILS_STATUS,
                    )
                }
                DetailField(
                    label = R.string.details_label_created,
                    value = formatDateTime(current.createdAt),
                    tag = TestIds.DETAILS_CREATED_AT,
                )
                DetailField(
                    label = R.string.details_label_updated,
                    value = formatDateTime(current.updatedAt),
                    tag = TestIds.DETAILS_UPDATED_AT,
                )
                if (current.status == RequestStatus.REJECTED) {
                    DetailField(
                        label = R.string.details_label_comment,
                        value = current.comment.orEmpty(),
                        tag = TestIds.DETAILS_COMMENT,
                    )
                }
            }
        }

        vm.cancelError?.let { message ->
            Text(
                text = stringResource(message),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag(TestIds.DETAILS_CANCEL_ERROR),
            )
        }

        if (current?.status == RequestStatus.PENDING) {
            Button(
                onClick = { showConfirm = true },
                enabled = !vm.cancelling,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .testTag(TestIds.DETAILS_CANCEL),
            ) {
                Text(stringResource(R.string.details_cancel))
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(stringResource(R.string.details_cancel_title)) },
            text = { Text(stringResource(R.string.details_cancel_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirm = false
                        vm.cancel()
                    },
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_CONFIRM),
                ) {
                    Text(stringResource(R.string.details_cancel))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirm = false },
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_DISMISS),
                ) {
                    Text(stringResource(R.string.action_back))
                }
            },
        )
    }
}

@Composable
private fun DetailField(
    @StringRes label: Int,
    value: String,
    tag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(tag),
        )
    }
}
