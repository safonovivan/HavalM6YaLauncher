package com.haval.yamlauncher

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

object Bg {
    val pool: ExecutorService = Executors.newFixedThreadPool(3) { r ->
        Thread(r, "mt-bg").apply { isDaemon = true }
    }
}

class TaskScope {

    private val futures = ArrayList<Future<*>>()

    @Synchronized
    fun launch(task: () -> Unit) {
        val future = Bg.pool.submit {
            try {
                task()
            } catch (t: Throwable) {
                RadioLog.d("bg: " + t.javaClass.simpleName + " " + t.message)
            }
        }
        futures.removeAll { it.isDone }
        futures.add(future)
    }

    @Synchronized
    fun cancelAll() {
        futures.forEach { it.cancel(true) }
        futures.clear()
    }
}
