package org.sandbox.patterns

interface PaymentStrategy {
    fun pay(amount: Double)
}

class CreditCardPayment : PaymentStrategy {
    override fun pay(amount: Double) {
        println("Paid $$amount using Credit Card")
    }
}

class PayPalPayment : PaymentStrategy {
    override fun pay(amount: Double) {
        println("Paid $$amount using PayPal")
    }
}

class PaymentContext(var strategy: PaymentStrategy) {
    fun executePayment(amount: Double) {
        strategy.pay(amount)
    }
}

fun main() {
    val paymentContext = PaymentContext(CreditCardPayment())
    paymentContext.executePayment(100.0) // Paid $100.0 using Credit Card

    paymentContext.strategy = PayPalPayment()
    paymentContext.executePayment(200.0) // Paid $200.0 using PayPal
}
