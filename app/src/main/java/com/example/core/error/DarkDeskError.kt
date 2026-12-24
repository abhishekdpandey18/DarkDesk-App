package com.example.core.error

import androidx.compose.runtime.Immutable
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException

/**
 * Typed domain failure hierarchy matching the reliability contract of the Rust desktop host.
 * Avoids raw uncaught exceptions and `!!` assertions on network, I/O, security, and bundle paths.
 */
@Immutable
sealed class DarkDeskError(
    open val userLabel: String,
    open val detail: String,
    open val recoverable: Boolean = true,
    open val causeRef: Throwable? = null
) {
    @Immutable
    data class Transport(
        override val userLabel: String = "Link Offline",
        override val detail: String,
        val timedOut: Boolean = false,
        override val recoverable: Boolean = true,
        override val causeRef: Throwable? = null
    ) : DarkDeskError(userLabel, detail, recoverable, causeRef)

    @Immutable
    data class Security(
        override val userLabel: String = "TLS Pin Mismatch",
        override val detail: String,
        val pinMismatch: Boolean = false,
        override val recoverable: Boolean = false,
        override val causeRef: Throwable? = null
    ) : DarkDeskError(userLabel, detail, recoverable, causeRef)

    @Immutable
    data class Protocol(
        override val userLabel: String = "Frame Error",
        override val detail: String,
        val packetType: Int? = null,
        override val recoverable: Boolean = true,
        override val causeRef: Throwable? = null
    ) : DarkDeskError(userLabel, detail, recoverable, causeRef)

    @Immutable
    data class Bundle(
        override val userLabel: String = "Bundle Invalid",
        override val detail: String,
        val pathViolation: Boolean = false,
        override val recoverable: Boolean = true,
        override val causeRef: Throwable? = null
    ) : DarkDeskError(userLabel, detail, recoverable, causeRef)

    @Immutable
    data class Permission(
        override val userLabel: String = "Permission Needed",
        override val detail: String,
        val permissionName: String = "",
        override val recoverable: Boolean = true
    ) : DarkDeskError(userLabel, detail, recoverable, null)

    @Immutable
    data class Io(
        override val userLabel: String = "Storage Error",
        override val detail: String,
        override val recoverable: Boolean = true,
        override val causeRef: Throwable? = null
    ) : DarkDeskError(userLabel, detail, recoverable, causeRef)

    companion object {
        /**
         * Maps an arbitrary exception into a typed [DarkDeskError] with a concise One UI 7 label.
         */
        fun fromThrowable(throwable: Throwable): DarkDeskError = when (throwable) {
            is SSLException -> Security(
                userLabel = "TLS Error",
                detail = throwable.message ?: "Mutual TLS verification failed",
                pinMismatch = throwable.message?.contains("pin", ignoreCase = true) == true,
                causeRef = throwable
            )
            is SocketTimeoutException -> Transport(
                userLabel = "Host Timeout",
                detail = throwable.message ?: "Connection timed out",
                timedOut = true,
                causeRef = throwable
            )
            is EOFException -> Protocol(
                userLabel = "Stream Ended",
                detail = throwable.message ?: "Unexpected end of frame stream",
                causeRef = throwable
            )
            is IllegalArgumentException -> Protocol(
                userLabel = "Invalid Input",
                detail = throwable.message ?: "Malformed payload or parameter",
                causeRef = throwable
            )
            is SecurityException -> Security(
                userLabel = "Access Denied",
                detail = throwable.message ?: "Security policy rejected operation",
                causeRef = throwable
            )
            is IOException -> Io(
                userLabel = "I/O Error",
                detail = throwable.message ?: "Read or write failed",
                causeRef = throwable
            )
            else -> Transport(
                userLabel = "Unexpected Error",
                detail = throwable.message ?: throwable::class.java.simpleName,
                causeRef = throwable
            )
        }
    }
}

/**
 * Lightweight typed result wrapper for DarkDesk operations that must never throw across layers.
 */
sealed class DarkDeskResult<out T> {
    data class Ok<out T>(val value: T) : DarkDeskResult<T>()
    data class Err(val error: DarkDeskError) : DarkDeskResult<Nothing>()

    val isOk: Boolean get() = this is Ok
    val isErr: Boolean get() = this is Err

    fun getOrNull(): T? = (this as? Ok)?.value
    fun errorOrNull(): DarkDeskError? = (this as? Err)?.error

    inline fun <R> map(transform: (T) -> R): DarkDeskResult<R> = when (this) {
        is Ok -> Ok(transform(value))
        is Err -> this
    }

    inline fun <R> fold(onOk: (T) -> R, onErr: (DarkDeskError) -> R): R = when (this) {
        is Ok -> onOk(value)
        is Err -> onErr(error)
    }

    companion object {
        inline fun <T> catching(block: () -> T): DarkDeskResult<T> = try {
            Ok(block())
        } catch (t: Throwable) {
            Err(DarkDeskError.fromThrowable(t))
        }
    }
}
