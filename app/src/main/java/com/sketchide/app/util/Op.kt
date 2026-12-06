package com.sketchide.app.util

/** Result of an operation that can fail with a user-presentable message. */
sealed class Op<out T> {
    data class Ok<T>(val value: T) : Op<T>()
    data class Err(val message: String) : Op<Nothing>()

    val isOk: Boolean get() = this is Ok

    fun getOrNull(): T? = (this as? Ok)?.value
    fun errorOrNull(): String? = (this as? Err)?.message

    inline fun <R> map(transform: (T) -> R): Op<R> = when (this) {
        is Ok -> Ok(transform(value))
        is Err -> this
    }
}
