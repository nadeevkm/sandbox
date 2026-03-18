import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.reflect.KClass

/**
 * Токен подписки. Нужен для отписки.
 */
data class SubscriptionToken internal constructor(val id: Long)

/**
 * Thread-safe асинхронный pub-sub (event bus).
 *
 * - publish(event) — публикует событие
 * - subscribe<T> — подписка на события типа T
 * - unsubscribe(token) — отписка
 */
class AsyncEventBus(
    private val executor: Executor = Executors.newCachedThreadPool()
) {
    val idGen = AtomicLong(0)

    // Для каждого типа события — набор подписчиков (tokenId -> handler)
    private val subscribersByType: ConcurrentHashMap<KClass<*>, ConcurrentHashMap<Long, (Any) -> Unit>> =
        ConcurrentHashMap()

    /**
     * Подписка на события конкретного типа.
     * Возвращает токен, по которому можно отписаться.
     */
    fun < T : Any> subscribe(type: KClass<T>, handler: (T) -> Unit): SubscriptionToken {
        //val type = T::class
        val id = idGen.incrementAndGet()

        val mapForType = subscribersByType.computeIfAbsent(type) { ConcurrentHashMap() }

        // Храним как (Any) -> Unit, но вызываем безопасно через приведение
        mapForType[id] = { anyEvent ->
            @Suppress("UNCHECKED_CAST")
            handler(anyEvent as T)
        }

        return SubscriptionToken(id)
    }

    /**
     * Публикация события. Доставка подписчикам происходит асинхронно.
     */
    fun publish(event: Any) {
        val type = event::class
        val mapForType = subscribersByType[type] ?: return

        // Snapshot значений, чтобы не зависеть от конкурентных изменений во время обхода
        val handlers = mapForType.values.toList()
        if (handlers.isEmpty()) return

        for (handler in handlers) {
            executor.execute {
                try {
                    handler(event)
                } catch (t: Throwable) {
                    // В простом варианте просто глотаем/логируем.
                    // Здесь можно подключить onError callback или logger.
                }
            }
        }
    }

    /**
     * Отписка по токену.
     * Возвращает true, если что-то реально удалили.
     */
    fun unsubscribe(token: SubscriptionToken): Boolean {
        val id = token.id
        var removed = false

        // Удаляем из всех типов (простая реализация)
        for ((_, mapForType) in subscribersByType) {
            if (mapForType.remove(id) != null) {
                removed = true
            }
        }

        // Подчистим пустые мапы (опционально)
        subscribersByType.entries.removeIf { it.value.isEmpty() }

        return removed
    }

    /**
     * Опционально: отписать всех (удобно для тестов)
     */
    fun clear() {
        subscribersByType.clear()
    }
}

/*
 Пример использования

 */
interface AppEvent {
    data class UserLoggedIn(val userId: String) : AppEvent
    data class MessageReceived(val text: String) : AppEvent
}

fun main() {
    val bus = AsyncEventBus()

    val token = bus.subscribe (AppEvent.UserLoggedIn::class) { event ->
        println("Async handler: user logged in = ${event.userId} (thread=${Thread.currentThread().name})")
    }

    bus.publish(AppEvent.UserLoggedIn("42"))

    // Отписка
    bus.unsubscribe(token)

    bus.publish(AppEvent.UserLoggedIn("99")) // уже не доставится
}