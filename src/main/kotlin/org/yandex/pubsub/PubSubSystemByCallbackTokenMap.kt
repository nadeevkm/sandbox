import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.reflect.KClass

class AsyncEventBus(
    // Один поток => порядок доставки по publish сохраняется
    private val executor: Executor = Executors.newSingleThreadExecutor()
) {
    // type -> (token -> handler)
    private val subscribersByType =
        ConcurrentHashMap<KClass<*>, ConcurrentHashMap<String, (Any) -> Unit>>()

    // token -> type (для O(1) unsubscribe)
    private val tokenToType =
        ConcurrentHashMap<String, KClass<*>>()

//    inline fun <reified T : Any> subscribe(noinline handler: (T) -> Unit): String =
//        subscribeByType(T::class, handler)
//
//    fun <T : Any> subscribe(type: KClass<T>, handler: (T) -> Unit): String =
//        subscribeByType(type, handler)

    @PublishedApi
    internal fun <T : Any> subscribeByType(type: KClass<T>, handler: (T) -> Unit): String {
        val token = UUID.randomUUID().toString()

        val mapForType = subscribersByType.computeIfAbsent(type) { ConcurrentHashMap() }
        mapForType[token] = { e ->
            @Suppress("UNCHECKED_CAST")
            handler(e as T)
        }

        tokenToType[token] = type
        return token
    }

    /**
     * Асинхронно доставляет событие подписчикам ТОЧНОГО типа event::class.
     * Порядок publish сохраняется (FIFO).
     */
    fun publish(event: Any) {
        executor.execute {
            val perType = subscribersByType[event::class] ?: return@execute
            val handlers = perType.values.toList() // snapshot для предсказуемости рассылки
            for (handler in handlers) {
                try {
                    handler(event)
                } catch (_: Throwable) {
                    // TODO
                }
            }
        }
    }

    /**
     * ~O(1): token -> type -> remove(token)
     */
    fun unsubscribe(token: String): Boolean {
        val type = tokenToType.remove(token) ?: return false
        val perType = subscribersByType[type] ?: return false

        val removed = perType.remove(token) != null

        if (perType.isEmpty()) {
            subscribersByType.remove(type, perType)
        }
        return removed
    }

    fun clear() {
        subscribersByType.clear()
        tokenToType.clear()
    }
}

/** ===== пример ===== */
data class UserLoggedIn(val userId: String)

fun main() {
    val bus = AsyncEventBus()

//    val token = bus.subscribe<UserLoggedIn> { println("login: ${it.userId}") }
    val token = bus.subscribeByType(UserLoggedIn::class) { println("login: ${it.userId}") }
    bus.publish(UserLoggedIn("42"))

    bus.unsubscribe(token)
    bus.publish(UserLoggedIn("99")) // уже не придёт
}