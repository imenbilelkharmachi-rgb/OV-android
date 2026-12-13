package com.ovigest.core.common.result

import kotlinx.coroutines.CancellationException

/**
 * Résultat métier explicite. Aucune exception ne traverse les couches silencieusement.
 * [AppError.messageKey] est une clé de traduction (jamais de donnée sensible dans les logs).
 */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>

    fun getOrNull(): T? = (this as? Success)?.data

    companion object {
        fun <T> success(data: T): AppResult<T> = Success(data)
        fun failure(error: AppError): AppResult<Nothing> = Failure(error)
    }
}

/** Erreur métier normalisée : code stable, clé i18n, détails non sensibles. */
data class AppError(
    val code: String,
    val messageKey: String,
    val details: Map<String, String> = emptyMap(),
    val cause: Throwable? = null,
)

/** Exception métier : annule la transaction Room en cours et devient un AppResult.Failure. */
class AppException(val error: AppError) : Exception(error.code)

fun appError(code: String, messageKey: String, vararg details: Pair<String, String>): AppError =
    AppError(code = code, messageKey = messageKey, details = details.toMap())

/** Enveloppe une opération suspendue : capture les exceptions, respecte l'annulation coroutine. */
suspend fun <T> appResultOf(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (ce: CancellationException) {
    throw ce
} catch (ae: AppException) {
    AppResult.Failure(ae.error)
} catch (t: Throwable) {
    AppResult.Failure(AppError(code = "unexpected", messageKey = "error_unexpected", cause = t))
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(data))
    is AppResult.Failure -> this
}

inline fun <T, R> AppResult<T>.fold(
    onSuccess: (T) -> R,
    onFailure: (AppError) -> R,
): R = when (this) {
    is AppResult.Success -> onSuccess(data)
    is AppResult.Failure -> onFailure(error)
}