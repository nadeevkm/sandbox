package org.enhancements

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max

/**
 * Иммутабельная нода (без @Volatile полей и мутаций).
 */
data class Node(
    val id: String,
    val weight: Int = 1,
    val up: Boolean = true
)

/**
 * Lock-free (для чтений) взвешенный round-robin:
 * - Чтения: без блокировок, из immtuable-кольца (AtomicReference<List<Node>>).
 * - Записи: CAS-цикл по базе уникальных нод (AtomicReference<Map<String, Node>>)
 *   + пересборка иммутабельного кольца (copy-on-write).
 */
class LoadBalancerWeighted(initialNodes: List<Node>) {

    private val baseRef = AtomicReference<Map<String, Node>>(normalize(initialNodes))
    private val ringRef = AtomicReference<List<Node>>(buildRing(baseRef.get().values.toList()))
    private val seq = AtomicLong(0L)

    /**
     * Следующая нода по взвешенному round-robin.
     * Бросает NoSuchElementException, если доступных нод нет.
     */
    fun next(): Node {
        val ring = ringRef.get()
        if (ring.isEmpty()) throw NoSuchElementException("Нет доступных нод")
        val idx = Math.floorMod(seq.getAndIncrement(), ring.size.toLong()).toInt()
        return ring[idx]
    }

    /**
     * Полная замена пула.
     */
    fun replaceAll(nodes: List<Node>) {
        val normalized = normalize(nodes)
        baseRef.set(normalized)
        ringRef.set(buildRing(normalized.values.toList()))
    }

    /**
     * Вставить/обновить ноду по id (меняем вес/флаг up).
     */
    fun upsert(node: Node) {
        casUpdateBase { cur ->
            val next = cur.toMutableMap()
            val existing = next[node.id]
            next[node.id] = if (existing == null) {
                node.copy(weight = max(1, node.weight))
            } else {
                existing.copy(
                    weight = max(1, node.weight),
                    up = node.up
                )
            }
            next
        }
    }

//    /**
//     * Пометить ноду как up/down.
//     */
//    fun setHealth(id: String, up: Boolean) {
//        casUpdateBase { cur ->
//            val n = cur[id] ?: return@casUpdateBase null
//            val next = cur.toMutableMap()
//            next[id] = n.copy(up = up)
//            next
//        }
//    }

    fun setHealth(id: String, up: Boolean) {
        casUpdateBase { cur ->
            cur[id]?.let { n ->
                cur.toMutableMap().apply { this[id] = n.copy(up = up) }
            }
        } // если cur[id] == null, лямбда вернёт null — всё ок
    }

    /**
     * Удалить ноду.
     */
    fun remove(id: String) {
        casUpdateBase { cur ->
            if (!cur.containsKey(id)) return@casUpdateBase null
            val next = cur.toMutableMap()
            next.remove(id)
            next
        }
    }

    /**
     * Снимок текущего пула (уникальные ноды).
     */
    fun snapshot(): List<Node> = baseRef.get().values.toList()

    // --- Внутренности ---

    private fun casUpdateBase(mutator: (Map<String, Node>) -> MutableMap<String, Node>?) {
        while (true) {
            val cur = baseRef.get()
            val mutated = mutator(cur) ?: return  // ничего не изменили
            val newBase = mutated.toMap()
            if (baseRef.compareAndSet(cur, newBase)) {
                // Пересобираем иммутабельное кольцо НА ОСНОВЕ новой базы
                ringRef.set(buildRing(newBase.values.toList()))
                return
            }
            // CAS не прошёл — пробуем снова
        }
    }

    private fun normalize(nodes: List<Node>): Map<String, Node> {
        val m = LinkedHashMap<String, Node>()
        for (n in nodes) {
            if (n.id.isBlank()) continue
            m[n.id] = n.copy(weight = max(1, n.weight))
        }
        return m
    }

    private fun buildRing(nodes: List<Node>): List<Node> {
        val healthy = nodes.filter { it.up && it.weight > 0 }
        if (healthy.isEmpty()) return emptyList()
        // Простое взвешивание: дублируем ссылку на ноду weight раз
        return healthy.flatMap { n -> List(n.weight) { n } }
    }
}