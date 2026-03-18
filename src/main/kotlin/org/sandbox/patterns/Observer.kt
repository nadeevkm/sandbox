package org.sandbox.patterns

interface Observer {
    fun update(state: String)
}

class ConcreteObserver(private val name: String) : Observer {
    override fun update(state: String) {
        println("$name received update: $state")
    }
}

class Subject {
    private val observers = mutableListOf<Observer>()
    private var state: String = ""

    fun addObserver(observer: Observer) {
        observers.add(observer)
    }

    fun removeObserver(observer: Observer) {
        observers.remove(observer)
    }

    fun setState(newState: String) {
        state = newState
        notifyObservers()
    }

    private fun notifyObservers() {
        observers.forEach { it.update(state) }
    }
}

fun main() {
    val subject = Subject()

    val observer1 = ConcreteObserver("Observer 1")
    val observer2 = ConcreteObserver("Observer 2")

    subject.addObserver(observer1)
    subject.addObserver(observer2)

    subject.setState("State 1") // Observer 1 received update: State 1
    // Observer 2 received update: State 1

    subject.setState("State 2") // Observer 1 received update: State 2
    // Observer 2 received update: State 2
}
