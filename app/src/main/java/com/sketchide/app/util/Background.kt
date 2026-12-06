package com.sketchide.app.util

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Runs work off the main thread and delivers the result on the main thread. */
object Background {
    private val executor = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun <T> run(work: () -> T, onDone: (Result<T>) -> Unit) {
        executor.execute {
            val result = runCatching(work)
            main.post { onDone(result) }
        }
    }
}
