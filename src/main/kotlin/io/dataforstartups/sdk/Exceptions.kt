package io.dataforstartups.sdk

/**
 * Base exception for all errors returned by the DataForStartups API or SDK.
 *
 * Security guarantee: exceptions never include the `Authorization` header or
 * Bearer token in messages, properties, or string representations.
 */
sealed class DataForStartupsException(
    message: String,
    val statusCode: Int,
    val errorCode: String? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {
    override fun toString(): String {
        val codePart = errorCode?.let { ", errorCode=$it" } ?: ""
        return "${this::class.simpleName}(statusCode=$statusCode$codePart, message=$message)"
    }
}

/** Raised on HTTP 401 (`unauthorized`) or 403 (`insufficient_scope`). */
class AuthenticationException(
    message: String,
    statusCode: Int = 401,
    errorCode: String? = null,
) : DataForStartupsException(message, statusCode, errorCode)

/**
 * Raised on HTTP 402. [errorCode] says why: `payment_required` when the plan does not include it,
 * `row_limit_reached` when the rows of the month are used up or a file needs more than are left.
 *
 * [checkoutUrl] is where to upgrade, if that helps. [resetsAt] is when you get new rows, as an
 * ISO 8601 date-time. It comes with `row_limit_reached`.
 */
class PaymentRequiredException(
    message: String,
    val checkoutUrl: String? = null,
    statusCode: Int = 402,
    errorCode: String? = "payment_required",
    val resetsAt: String? = null,
) : DataForStartupsException(message, statusCode, errorCode) {
    override fun toString(): String {
        val checkoutPart = checkoutUrl?.let { ", checkoutUrl=$it" } ?: ""
        val resetsPart = resetsAt?.let { ", resetsAt=$it" } ?: ""
        val codePart = errorCode?.let { ", errorCode=$it" } ?: ""
        return "PaymentRequiredException(statusCode=$statusCode$codePart$checkoutPart$resetsPart, message=$message)"
    }
}

/** Raised on HTTP 429 (`rate_limited`) with optional [retryAfterSeconds] parsed from `Retry-After`. */
class RateLimitException(
    message: String,
    val retryAfterSeconds: Long? = null,
    statusCode: Int = 429,
    errorCode: String? = "rate_limited",
) : DataForStartupsException(message, statusCode, errorCode) {
    override fun toString(): String {
        val retryPart = retryAfterSeconds?.let { ", retryAfterSeconds=$it" } ?: ""
        val codePart = errorCode?.let { ", errorCode=$it" } ?: ""
        return "RateLimitException(statusCode=$statusCode$codePart$retryPart, message=$message)"
    }
}

/** Raised on HTTP 404 (`not_found`). */
class NotFoundException(
    message: String,
    statusCode: Int = 404,
    errorCode: String? = "not_found",
) : DataForStartupsException(message, statusCode, errorCode)

/** Raised on HTTP 400 (`invalid_filter` or `invalid_request`). */
class InvalidRequestException(
    message: String,
    statusCode: Int = 400,
    errorCode: String? = "invalid_request",
) : DataForStartupsException(message, statusCode, errorCode)

/** Raised on other non-2xx HTTP status codes (e.g. 5xx) or unexpected transport failures. */
class ApiException(
    message: String,
    statusCode: Int,
    errorCode: String? = null,
    cause: Throwable? = null,
) : DataForStartupsException(message, statusCode, errorCode, cause)

internal object SensitiveDataRedactor {
    private val bearerRegex = Regex("(?i)Bearer\\s+\\S+")
    private val authHeaderRegex = Regex("(?i)Authorization\\s*[:=]\\s*[^,;\\r\\n]+")

    fun redact(text: String, token: String?): String {
        var result = text
        if (!token.isNullOrEmpty()) {
            result = result.replace(token, "[REDACTED]")
        }
        result = bearerRegex.replace(result, "Bearer [REDACTED]")
        result = authHeaderRegex.replace(result, "Authorization: [REDACTED]")
        return result
    }
}
