import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors

interface Subscriber {
    fun getId(): String
    fun consume(message: String)
}

class AsyncEventBus(
    // 1) глобальный FIFO (всё последовательно)
    private val orderedExecutor: Executor = Executors.newSingleThreadExecutor(),

    // 4) двухуровневый: очередь (FIFO) -> пул воркеров
    private val dispatchExecutor: Executor = Executors.newSingleThreadExecutor(),
    private val workerExecutor: Executor = Executors.newFixedThreadPool(
        Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    ),

    // 2) FIFO по ключу (шардинг)
    shardCount: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(2),

    // 3) полностью параллельно
    private val parallelExecutor: Executor = Executors.newFixedThreadPool(
        Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    )
) {

    private val shardExecutors: Array<Executor> =
        Array(shardCount.coerceAtLeast(1)) { Executors.newSingleThreadExecutor() }

    private fun shardFor(key: Any): Executor {
        val h = key.hashCode() and Int.MAX_VALUE
        return shardExecutors[h % shardExecutors.size]
    }

    private data class SubscriptionEntry(val token: String, val subscriber: Subscriber)
    private data class TokenEntry(val event: String, val subscriberId: String, val entry: SubscriptionEntry)

    // type -> (subscriberId -> SubscriptionEntry(token, handler))
    private val subscribersByEvent =
        ConcurrentHashMap<String, ConcurrentHashMap<String, SubscriptionEntry>>()

    // token -> (type, subscriberId, entry)  (чтобы unsubscribe был O(1) и мог сравнивать entry)
    private val tokenIndex =
        ConcurrentHashMap<String, TokenEntry>()

    @PublishedApi
    internal fun <T : Any> subscribeByType(event: String, subscriber: Subscriber): String {
        val subId = subscriber.getId()
        val perEvent = subscribersByEvent.computeIfAbsent(event) { ConcurrentHashMap() }

        // Атомарно: если уже есть entry для этого subId — возвращаем его token (dedup).
        val subcrEntry = perEvent.compute(subId) { _, existing ->
            existing
                ?: SubscriptionEntry(UUID.randomUUID().toString(), subscriber)
        }!!  // similar to computeIfAbsent, but extends better

        // Важно: если entry уже был, он вернул существующий token.
        // Если entry новый — нужно добавить его в tokenIndex.
        // PutIfAbsent безопасен (на повторных подписках ничего не меняет).
        tokenIndex.putIfAbsent(subcrEntry.token, TokenEntry(event, subId, subcrEntry))

        return subcrEntry.token
    }

    /**
     * ~O(1) и race-safe:
     * удаляем только если (sid -> entry) всё ещё равно тому entry, которое соответствует token.
     * Это не даст "старой" отписке снести "новую" подписку.
     */
    fun unsubscribe(token: String): Boolean {
        val tokenEntry = tokenIndex.remove(token) ?: return false
        val perEvent = subscribersByEvent[tokenEntry.event] ?: return false

        val removed = perEvent.remove(tokenEntry.subscriberId, tokenEntry.entry) // compare-and-remove
        if (!removed) {
            // Значит, под этим sid уже другой Entry (новая подписка) — её НЕ трогаем.
            return false
        }

//        if (perEvent.isEmpty()) {
//            subscribersByEvent.remove(tokenEntry.event, perEvent)
//        }
        return true
    }


    /**
     * Внутренняя последовательная доставка (в рамках вызывающего executor'а).
     */
    private fun deliverSequential(event: Any, message: String) {
        val perType = subscribersByEvent[event] ?: return
        val subscribers = perType.values.map { it.subscriber } // snapshot
        for (s in subscribers) {
            try {
                s.consume(message)
            } catch (_: Throwable) {
                // TODO
            }
        }
    }

    /**
     * 1) Глобальный FIFO: publish'и обрабатываются строго по порядку, handlers вызываются последовательно.
     * Минус: один медленный handler блокирует всё.
     */
    fun publishOrdered(event: Any, message: String) {
        orderedExecutor.execute { deliverSequential(event, message) }
    }

    /**
     * 4) Два уровня: FIFO очередь диспетчеризации + параллельные воркеры.
     * Порядок:
     * - порядок постановки задач на воркеры соответствует FIFO по publish,
     * - но фактическое завершение handler'ов НЕ упорядочено (параллельное выполнение).
     */
    fun publishOrderedQueued(event: Any, message: String) {
        dispatchExecutor.execute {
            val perType = subscribersByEvent[event] ?: return@execute
            val subscribers = perType.values.map { it.subscriber } // snapshot фиксируем в FIFO-очереди
            for (s in subscribers) {
                workerExecutor.execute {
                    try {
                        s.consume(message)
                    } catch (_: Throwable) {
                        // TODO
                    }
                }
            }
        }
    }

    /**
     * 2) FIFO по ключу: порядок сохраняется внутри одного key, но разные key могут идти параллельно.
     */
    fun publishOrderedByKey(event: Any, message: String) {
        shardFor(event).execute { deliverSequential(event, message) }
    }

    /**
     * 3) Полностью параллельно: каждый handler в пуле, порядок не гарантируется.
     */
    fun publishParallel(event: Any, message: String) {
        val perType = subscribersByEvent[event] ?: return
        val subscribers = perType.values.map { it.subscriber } // snapshot
        for (s in subscribers) {
            parallelExecutor.execute {
                try {
                    s.consume(message)
                } catch (_: Throwable) {
                    // TODO
                }
            }
        }
    }


}