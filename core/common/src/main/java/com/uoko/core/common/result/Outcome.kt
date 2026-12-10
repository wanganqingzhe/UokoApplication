package com.uoko.core.common.result

sealed interface Outcome<out T> {

    data class Success<T>(val data: T) : Outcome<T>

    data class Failure(val error: AppError, val cause: Throwable? = null) : Outcome<Nothing>

    val isSuccess: Boolean get() = this is Success

    fun dataOrNull(): T? = (this as? Success)?.data

    fun <R> map(transform: (T) -> R): Outcome<R> = when (this) {
        is Success -> Success(transform(data))
        is Failure -> this
    }

    companion object {
        fun <T> of(block: () -> T): Outcome<T> = try {
            Success(block())
        } catch (t: Throwable) {
            Failure(AppError.from(t), t)
        }
    }
}

enum class AppError {
    PERMISSION_DENIED,

    NOT_SUPPORTED,

    NOT_PROVIDED,

    IO,

    EMPTY,

    UNKNOWN;

    companion object {
        fun from(t: Throwable): AppError = when (t) {
            is SecurityException -> PERMISSION_DENIED
            is UnsupportedOperationException -> NOT_SUPPORTED
            is java.io.IOException -> IO
            else -> UNKNOWN
        }
    }
}
