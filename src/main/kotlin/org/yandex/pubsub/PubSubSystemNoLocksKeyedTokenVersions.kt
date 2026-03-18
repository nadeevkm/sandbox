import java.nio.charset.StandardCharsets.UTF_8
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.reflect.KClass

interface SubscriberGeneric<T : Any> {
    fun getId(): String
    fun consume(event: T)
}

class AsyncEventBusKeyedToken(
    // FIFO по publish (асинхронно относительно вызывающего потока)
    private val executor: Executor = Executors.newSingleThreadExecutor()
) {
    private data class Entry(
        val token: String,
        val version: Long,
        val handler: (Any) -> Unit
    )

    private data class TokenPtr(
        val type: KClass<*>,
        val subscriberId: String,
        val version: Long
    )

    // type -> (subscriberId -> Entry(token, version, handler))
    private val subscribersByType =
        ConcurrentHashMap<KClass<*>, ConcurrentHashMap<String, Entry>>()

    // token -> pointer to current "generation"
    private val tokenIndex =
        ConcurrentHashMap<String, TokenPtr>()

    private fun stableToken(type: KClass<*>, subscriberId: String): String {
        val name = "${type.qualifiedName}|$subscriberId"
        return UUID.nameUUIDFromBytes(name.toByteArray(UTF_8)).toString()
    }
    
    fun <T : Any> subscribe(type: KClass<T>, subscriber: SubscriberGeneric<T>): String {
        val sid = subscriber.getId()
        val token = stableToken(type, sid)

        val perType = subscribersByType.computeIfAbsent(type) { ConcurrentHashMap() }

        // атомарно: либо создаём новую, либо заменяем на версию+1
        val newEntry = perType.compute(sid) { _, existing ->
            val nextVersion = (existing?.version ?: 0L) + 1L
            val handler: (Any) -> Unit = { any ->
                @Suppress("UNCHECKED_CAST")
                subscriber.consume(any as T)
            }
            Entry(token = token, version = nextVersion, handler = handler)
        }!!

        // обновляем "текущий указатель" для токена (последняя версия)
        tokenIndex[token] = TokenPtr(type = type, subscriberId = sid, version = newEntry.version)

        return token
    }

    /**
     * Доставка подписчикам точного типа event::class (без иерархии).
     * Вызовы publish обрабатываются в порядке FIFO.
     */
    fun publish(event: Any) {
        executor.execute {
            val perType = subscribersByType[event::class] ?: return@execute
            val handlers = perType.values.map { it.handler } // snapshot
            for (h in handlers) {
                try { h(event) } catch (_: Throwable) {}
            }
        }
    }

    /**
     * O(1) по токену + version-safe.
     *
     * Если параллельно произошёл новый subscribe (version увеличилась),
     * то старая unsubscribe не удалит новую подписку.
     */
    fun unsubscribe(token: String): Boolean {
        // 1) читаем текущий ptr (какую версию считаем активной)
        val ptr = tokenIndex[token] ?: return false

        // 2) CAS: убираем ptr только если он всё ещё тот же (иначе уже подписали заново)
        if (!tokenIndex.remove(token, ptr)) return false

        // 3) CAS: убираем entry из perType, но только если версия совпадает
        val perType = subscribersByType[ptr.type] ?: return false

        while (true) {
            val current = perType[ptr.subscriberId] ?: break

            // если версия уже другая (подписали заново) — ничего не трогаем
            if (current.version != ptr.version) break

            // compare-and-remove по значению
            if (perType.remove(ptr.subscriberId, current)) {
                if (perType.isEmpty()) subscribersByType.remove(ptr.type, perType)
                return true
            }
            // если remove не прошёл — кто-то поменял запись, повторим
        }

        // Мы уже удалили tokenIndex ptr, но entry не удалили (потому что подписали заново).
        // Тогда нужно восстановить корректный ptr, иначе новая подписка потеряет unsubscribe по token.
        // Восстановим, если в perType есть более новая версия.
        val latest = perType[ptr.subscriberId]
        if (latest != null) {
            tokenIndex[token] = TokenPtr(ptr.type, ptr.subscriberId, latest.version)
        }

        return false
    }

    fun clear() {
        subscribersByType.clear()
        tokenIndex.clear()
    }
}