package org.repetition

import java.math.BigDecimal
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

// Please implement the following interface of the ledger service.
// This service should provide an ability to:
// 1) create new account
// 2) transfer funds from one account to another
// 3) get current balance of any account
//
// Please treat this interface as serving some public API,
// thus all necessary data validation checks should be implemented

data class Account(
    val id: Long,
    val name: String,
    var balance: BigDecimal = BigDecimal.ZERO
    // val currency: String,
)


class Ledger {
    private val accounts = ConcurrentHashMap<Long, Account>()
    private val locks = ConcurrentHashMap<Long, ReentrantLock>()
    private val sequencer = AtomicLong()

    fun createAccount(name: String){
        // if name - unique, validate it
        val id = sequencer.incrementAndGet()
        accounts[id] = Account(id, name)
        locks[id] = ReentrantLock()
    }

    fun getBalance(accountId: Long): BigDecimal {
        return accounts.get(accountId)?.balance
            ?: throw LedgerException("Account $accountId not found")
    }

    fun transfer(fromId: Long, toId: Long, amount: BigDecimal){

        // check same accounts
        // check amount is positive, + should permit `0` amount - ?

        val fromLock = locks.get(fromId)
            ?: throw LedgerException("Account $fromId not found")

        val toLock = locks.get(toId)
            ?: throw LedgerException("Account $toId not found")

        val (first, second) = getLockOrder(fromLock, fromId, toLock, toId)

        first.lock()
        second.lock()
        try {
            val from = accounts.get(fromId)!!
            // check sufficient balance
            from.balance.subtract(amount)

            val to = accounts.get(toId)!!
            to.balance.add(amount)
        } finally {
            second.unlock()
            first.unlock()
        }
    }

    private fun getLockOrder(fromLock: ReentrantLock, fromId: Long, toLock: ReentrantLock, toId: Long): Pair<ReentrantLock, ReentrantLock> {
        return if (fromId < toId){
            Pair(fromLock, toLock)
        } else {
            Pair(toLock, fromLock)
        }
    }
}

class LedgerException(override val message: String) : RuntimeException(message)