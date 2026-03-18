package org.enhancements

import java.time.Duration
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicReference

class CircuitBreaker(
    private val failureThreshold: Int = 5,              // сколько подряд ошибок, чтобы "открыться"
    private val openDuration: Duration = Duration.ofSeconds(30), // как долго оставаться OPEN
    private val halfOpenMaxProbes: Int = 1              // сколько одновременных проб в HALF_OPEN
) {

    // --- Состояния автомата ---
    private sealed interface Mode {
        data class Closed(val consecutiveFailures: Int) : Mode
        data class Open(val reopenAtMillis: Long) : Mode
        data class HalfOpen(
            val inFlight: Int,  // текущее число пробных вызовов
            val successes: Int, // успешных проб
            val failures: Int   // неудачных проб
        ) : Mode
    }

    private val state = AtomicReference<Mode>(Mode.Closed(consecutiveFailures = 0))

    /**
     * Выполнить операцию под управлением Circuit Breaker.
     * Любое брошенное исключение считается ошибкой целевого сервиса.
     */
    fun <T> execute(action: () -> T): T {
        // Быстрый предзахват/проверка состояния
        while (true) {
            when (val curState = state.get()) {
                is Mode.Open -> {
                    val now = System.currentTimeMillis()
                    if (now < curState.reopenAtMillis) {
                        throw RejectedExecutionException("Circuit is OPEN")
                    }
                    // Время истекло — пытаемся перейти в HALF_OPEN
                    val halfOpen = Mode.HalfOpen(inFlight = 0, successes = 0, failures = 0)
                    if (state.compareAndSet(curState, halfOpen)) {
                        // переходим к логике HALF_OPEN
                        break
                    }
                    // иначе — переоцениваем состояние в следующей итерации
                }
                is Mode.HalfOpen -> {
                    // Разрешаем ограниченное число параллельных "проб"
                    if (curState.inFlight >= halfOpenMaxProbes) {
                        throw RejectedExecutionException("Circuit is HALF_OPEN (probe limit reached)")
                    }
                    val newState = curState.copy(inFlight = curState.inFlight + 1)
                    if (state.compareAndSet(curState, newState)) {
                        return runProbe(action)
                    }
                }

                is Mode.Closed -> {
                    // В CLOSED просто выполняем действие — учтём результат ниже
                    break
                }
            }
        }

        // Мы точно или в CLOSED, или только что вышли из OPEN → HALF_OPEN (но без увеличения inFlight).
        // Если всё ещё в HALF_OPEN, значит нужен пробный вызов.
        val mode = state.get()
        return when (mode) {
            is Mode.HalfOpen -> {
                // зарезервируем слот пробы
                while (true) {
                    val cur = state.get() as Mode.HalfOpen
                    if (cur.inFlight >= halfOpenMaxProbes) {
                        throw RejectedExecutionException("Circuit is HALF_OPEN (probe limit reached)")
                    }
                    val ns = cur.copy(inFlight = cur.inFlight + 1)
                    if (state.compareAndSet(cur, ns)) {
                        runProbe(action)
                    }
                }
            }
            else -> runClosed(action) // CLOSED путь (обычная попытка)
        } as T
    }

    // --- Логика CLOSED: считаем подряд и открываемся при пороге ---
    private fun <T> runClosed(action: () -> T): T {
        return try {
            val result = action()
            // успех сбрасывает счётчик подряд идущих ошибок
            updateClosedFailures(resetToZero = true)
            result
        } catch (t: Throwable) {
            val openNow = updateClosedFailures(resetToZero = false)
            if (openNow) throw RejectedExecutionException("Circuit switched to OPEN", t)
            throw t
        }
    }

    // Возвращает true, если переход осуществлён в OPEN прямо сейчас
    private fun updateClosedFailures(resetToZero: Boolean): Boolean {
        while (true) {
            val s = state.get()
            if (s !is Mode.Closed) return false
            val newFailures = if (resetToZero) 0 else (s.consecutiveFailures + 1)
            // Проверим порог
            if (!resetToZero && newFailures >= failureThreshold) {
                val reopenAt = System.currentTimeMillis() + openDuration.toMillis()
                if (state.compareAndSet(s, Mode.Open(reopenAt))) {
                    return true
                }
            } else {
                val ns = Mode.Closed(newFailures)
                if (state.compareAndSet(s, ns)) {
                    return false
                }
            }
        }
    }

    // --- Логика HALF_OPEN: ограниченные «пробы» ---
    private fun <T> runProbe(action: () -> T): T {
        try {
            val result = action()
            onProbeSuccess()
            return result
        } catch (t: Throwable) {
            onProbeFailure()
            throw t
        }
    }

    private fun onProbeSuccess() {
        while (true) {
            val s = state.get()
            if (s !is Mode.HalfOpen) return
            val ns = s.copy(
                inFlight = (s.inFlight - 1).coerceAtLeast(0),
                successes = s.successes + 1
            )
            // Если не было ни одной ошибки, и больше нет активных проб — считаем, что сервис ожил → CLOSED
            val shouldClose = ns.failures == 0 && ns.inFlight == 0
            if (shouldClose) {
                if (state.compareAndSet(s, Mode.Closed(consecutiveFailures = 0))) return
            } else {
                if (state.compareAndSet(s, ns)) return
            }
        }
    }

    private fun onProbeFailure() {
        while (true) {
            val s = state.get()
            if (s !is Mode.HalfOpen) return
            val ns = s.copy(
                inFlight = (s.inFlight - 1).coerceAtLeast(0),
                failures = s.failures + 1
            )
            // Любая ошибка в HALF_OPEN переводит обратно в OPEN
            val reopenAt = System.currentTimeMillis() + openDuration.toMillis()
            if (state.compareAndSet(s, Mode.Open(reopenAt))) return
        }
    }
}