package org.sandbox.patterns

interface Animal {
    fun speak(): String
}

class Dog : Animal {
    override fun speak() = "Woof!"
}

class Cat : Animal {
    override fun speak() = "Meow!"
}

class AnimalFactory {
    fun createAnimal(type: Type): Animal {
        return when(type) {
            Type.DOG -> Dog()
            Type.CAT -> Cat()
            else -> throw IllegalArgumentException("Unknown animal type")
        }
    }

    enum class Type{DOG, CAT}
}

fun main() {
    val factory = AnimalFactory()
    val dog = factory.createAnimal(AnimalFactory.Type.DOG)
    println(dog.speak()) // Woof!
}

