package org.sandbox

import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

data class Item(
    val itemId: Long,
    val isExclusive: Boolean
)

class StockSystem(
    private val availabilityHandlers: List<AvailabilityHandler>
) {
    private val items = ConcurrentHashMap<Long, Item>();
    private val orders = ConcurrentHashMap<Long, Int>();
    private val locks = ConcurrentHashMap<Long, ReentrantLock>();

    fun addQuantity(itemId: Long, quantity: Int) {
        orders[itemId] = orders.getOrDefault(itemId, 0) + quantity;
    }

    fun reduceStock(itemId: Long, quantity: Int): Boolean {
        val lock = locks.computeIfAbsent(itemId) { ReentrantLock() }
        lock.lock();
        try {
            val item = items[itemId] ?: throw RuntimeException() // not found
            val availableQuantity = orders[itemId] ?: throw RuntimeException() // not found
            val validationErrors = LinkedList<String>()
            for (handler in availabilityHandlers.filter { it.isApplicable(item) }) {
                if (!handler.validate(item, availableQuantity, quantity)) {
                    validationErrors.add(handler.getReason());
                }
            }
            if (!validationErrors.isEmpty()) {
                throw RuntimeException(validationErrors.joinToString(";"))
            }
            orders[itemId] = orders[itemId]!! - quantity
            return true;
        } finally {
            lock.unlock()
        }
    }
}

interface AvailabilityHandler {
    fun isApplicable(item: Item): Boolean
    fun validate(item: Item, availableQuantity: Int, quantity: Int): Boolean
    fun getReason(): String;
}

class GeneralAvailabilityHandler : AvailabilityHandler {
    override fun getReason(): String {
        TODO("Not yet implemented")
    }

    override fun isApplicable(item: Item): Boolean {
        return true
    }

    override fun validate(item: Item, availableQuantity: Int, quantity: Int): Boolean {
        return quantity < availableQuantity
    }
}

class MaxCartAvailabilityHandler(
    private val restriction: Int
) : AvailabilityHandler {
    override fun getReason(): String {
        TODO("Not yet implemented")
    }

    override fun isApplicable(item: Item): Boolean {
        return true
    }

    override fun validate(item: Item, availableQuantity: Int, quantity: Int): Boolean {
        return quantity < restriction;
    }
}