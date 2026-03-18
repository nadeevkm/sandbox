package org.sandbox.patterns

interface Coffee {
    fun cost(): Double
}

class SimpleCoffee : Coffee {
    override fun cost() = 5.0
}

class MilkDecorator(private val coffee: Coffee) : Coffee {
    override fun cost() = coffee.cost() + 2.0
}

class SugarDecorator(private val coffee: Coffee) : Coffee {
    override fun cost() = coffee.cost() + 1.0
}

fun main() {
    val simpleCoffee = SimpleCoffee()
    println("Cost of simple coffee: ${simpleCoffee.cost()}") // 5.0

    val milkCoffee = MilkDecorator(simpleCoffee)
    println("Cost of coffee with milk: ${milkCoffee.cost()}") // 7.0

    val milkSugarCoffee = SugarDecorator(milkCoffee)
    println("Cost of coffee with milk and sugar: ${milkSugarCoffee.cost()}") // 8.0
}
