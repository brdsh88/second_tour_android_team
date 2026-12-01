package ru.nto.guestmanagement.mobile.ui.refresh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Защита от повторных обновлений: пока запущенное через [launch] обновление выполняется, новый запуск игнорируется
 * (возвращает `null`), второй запрос не создаётся. [cancel] прерывает текущее обновление (например, при смене фильтра).
 */
class RefreshGate {
    private val lock = Any()
    private var active: Job? = null

    fun launch(scope: CoroutineScope, block: suspend () -> Unit): Job? {
        synchronized(lock) {
            if (active?.isActive == true) return null

            val job = scope.launch(start = CoroutineStart.LAZY) { block() }
            active = job
            job.invokeOnCompletion {
                synchronized(lock) {
                    if (active === job) active = null
                }
            }
            job.start()
            return job
        }
    }

    fun cancel() {
        synchronized(lock) {
            val job = active
            active = null
            job?.cancel()
        }
    }
}
