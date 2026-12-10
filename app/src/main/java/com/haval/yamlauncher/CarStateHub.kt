package com.haval.yamlauncher

object CarStateHub {
    @Volatile
    var values: CarValues? = null
        private set

    private val listeners = LinkedHashSet<(CarValues) -> Unit>()

    fun publish(values: CarValues) {
        this.values = values
        listeners.toList().forEach { it(values) }
    }

    fun addListener(listener: (CarValues) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (CarValues) -> Unit) {
        listeners.remove(listener)
    }
}
