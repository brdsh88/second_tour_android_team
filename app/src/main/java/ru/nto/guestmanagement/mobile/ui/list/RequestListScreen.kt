package ru.nto.guestmanagement.mobile.ui.list

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestSummary
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.formatDate
import ru.nto.guestmanagement.mobile.data.formatInterval
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

private class RequestListViewModel(
    private val container: AppContainer,
    private val onSessionExpired: () -> Unit,
) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private val refreshGate = RefreshGate()

    var filter by mutableStateOf<RequestStatus?>(null)
        private set
    var requests by mutableStateOf<List<RequestSummary>>(emptyList())
        private set
    var firstLoadDone by mutableStateOf(false)
        private set
    var initialLoading by mutableStateOf(false)
        private set
    var initialError by mutableStateOf(false)
        private set
    var offline by mutableStateOf(false)
        private set

    fun onResume() {
        load()
    }

    fun refresh() {
        load()
    }

    fun selectFilter(value: RequestStatus?) {
        if (filter == value) return
        filter = value
        refreshGate.cancel()
        requests = emptyList()
        firstLoadDone = false
        initialLoading = false
        initialError = false
        offline = false
        load()
    }

    private fun load() {
        val requestedFilter = filter
        refreshGate.launch(viewModelScope) {
            if (!firstLoadDone) initialLoading = true
            val code = container.session.current()
            if (code == null) {
                initialLoading = false
                onSessionExpired()
                return@launch
            }
            when (val result = api.list(code, requestedFilter)) {
                is ApiResult.Success -> {
                    if (filter != requestedFilter) return@launch
                    requests = result.value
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
                    if (filter != requestedFilter) return@launch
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
}

/**
 * Список заявок: фильтры, порядок как отдаёт API, пустое состояние, ошибки и «Нет связи»,
 * ручное обновление, перечитывание при возврате на экран, выход.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RequestListScreen(
    container: AppContainer,
    onOpenDetails: (Long) -> Unit,
    onAddRequest: () -> Unit,
    onLogout: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val vm: RequestListViewModel = containerViewModel {
        RequestListViewModel(container, onSessionExpired)
    }
    val scope = rememberCoroutineScope()

    ResumeEffect { vm.onResume() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.list_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { vm.refresh() },
                modifier = Modifier.testTag(TestIds.REQUESTS_REFRESH),
            ) {
                Text(stringResource(R.string.action_refresh))
            }
            TextButton(
                onClick = {
                    scope.launch {
                        container.session.clear()
                        onLogout()
                    }
                },
                modifier = Modifier.testTag(TestIds.REQUESTS_LOGOUT),
            ) {
                Text(stringResource(R.string.action_logout))
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = vm.filter == null,
                onClick = { vm.selectFilter(null) },
                label = { Text(stringResource(R.string.filter_all)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_ALL),
            )
            FilterChip(
                selected = vm.filter == RequestStatus.PENDING,
                onClick = { vm.selectFilter(RequestStatus.PENDING) },
                label = { Text(stringResource(R.string.filter_pending)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_PENDING),
            )
            FilterChip(
                selected = vm.filter == RequestStatus.APPROVED,
                onClick = { vm.selectFilter(RequestStatus.APPROVED) },
                label = { Text(stringResource(R.string.filter_approved)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_APPROVED),
            )
            FilterChip(
                selected = vm.filter == RequestStatus.REJECTED,
                onClick = { vm.selectFilter(RequestStatus.REJECTED) },
                label = { Text(stringResource(R.string.filter_rejected)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_REJECTED),
            )
            FilterChip(
                selected = vm.filter == RequestStatus.CANCELLED,
                onClick = { vm.selectFilter(RequestStatus.CANCELLED) },
                label = { Text(stringResource(R.string.filter_cancelled)) },
                modifier = Modifier.testTag(TestIds.REQUESTS_FILTER_CANCELLED),
            )
        }

        if (vm.offline) {
            Text(
                text = stringResource(R.string.offline),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .testTag(TestIds.REQUESTS_OFFLINE),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                vm.requests.isNotEmpty() -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(vm.requests, key = { _, item -> item.id }) { index, request ->
                            RequestCard(
                                request = request,
                                index = index,
                                onOpen = { onOpenDetails(request.id) },
                            )
                        }
                    }
                }

                vm.initialError -> {
                    Text(
                        text = stringResource(R.string.list_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp)
                            .testTag(TestIds.REQUESTS_ERROR),
                    )
                }

                vm.firstLoadDone && vm.requests.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.list_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp)
                            .testTag(TestIds.REQUESTS_EMPTY),
                    )
                }

                vm.initialLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
            }
        }

        Button(
            onClick = onAddRequest,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag(TestIds.REQUESTS_ADD),
        ) {
            Text(stringResource(R.string.action_add))
        }
    }
}

@Composable
private fun RequestCard(
    request: RequestSummary,
    index: Int,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestIds.requestsPos(index))
            .semantics { onClick { onOpen(); true } }
            .pointerInput(request.id) { detectTapGestures { onOpen() } },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = request.fullName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(TestIds.REQUEST_NAME),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatDate(request.validFrom),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(TestIds.REQUEST_DATE),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatInterval(request.validFrom, request.validTo),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(TestIds.REQUEST_TIME),
                )
            }
            StatusLabel(
                status = request.status,
                tag = TestIds.REQUEST_STATUS,
            )
        }
    }
}
