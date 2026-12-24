package com.example.util

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(
        val code: String,
        val message: String,
        val cause: Throwable? = null
    ) : AppResult<Nothing>
}
