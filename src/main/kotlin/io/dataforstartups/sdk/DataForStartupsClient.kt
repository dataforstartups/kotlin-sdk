package io.dataforstartups.sdk

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Duration

/**
 * Official Kotlin client for the DataForStartups REST API.
 *
 * Token resolution order:
 * 1. Explicit [token]
 * 2. Explicit [apiKey]
 * 3. `DATAFORSTARTUPS_API_KEY` environment variable
 * 4. `DFS_TOKEN` environment variable
 * 5. `DATAFORSTARTUPS_TOKEN` environment variable
 */
class DataForStartupsClient(
    token: String? = null,
    apiKey: String? = null,
    baseUrl: String = DEFAULT_BASE_URL,
    private val timeout: Duration = DEFAULT_TIMEOUT,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
    private val maxRetryDelay: Duration = DEFAULT_MAX_RETRY_DELAY,
    httpClient: HttpClient? = null,
    private val clock: Clock = Clock.systemUTC(),
    private val sleeper: (Duration) -> Unit = { duration ->
        val millis = duration.toMillis()
        if (millis > 0L) {
            Thread.sleep(millis)
        }
    },
    envProvider: (String) -> String? = System::getenv,
) {
    private val resolvedToken: String? = resolveToken(token, apiKey, envProvider)
    private val normalizedBaseUrl: String = baseUrl.trimEnd('/')
    private val client: HttpClient = httpClient ?: HttpClient.newBuilder()
        .connectTimeout(timeout)
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        explicitNulls = false
    }

    init {
        require(normalizedBaseUrl.isNotBlank()) { "baseUrl must not be blank" }
        require(maxRetries >= 0) { "maxRetries must be >= 0" }
        require(!maxRetryDelay.isNegative) { "maxRetryDelay must not be negative" }
        require(!timeout.isNegative && !timeout.isZero) { "timeout must be positive" }
    }

    /** `GET /v1/datasets` — Lists all available datasets in the catalog. */
    fun listDatasets(): List<DatasetSummary> {
        val body = executeRequest(
            method = "GET",
            path = "/v1/datasets",
            jsonBody = null,
            includeAuth = true,
            retryable = true,
            accept = APPLICATION_JSON,
        )
        return json.decodeFromString<ListDatasetsResponse>(body).datasets
    }

    /** `GET /v1/datasets/{dataset}` — Describes a single dataset's schema and allowed enum values. */
    fun describeDataset(dataset: String): DatasetDescription {
        require(dataset.isNotBlank()) { "dataset must not be blank" }
        val body = executeRequest(
            method = "GET",
            path = "/v1/datasets/${encodePathSegment(dataset)}",
            jsonBody = null,
            includeAuth = true,
            retryable = true,
            accept = APPLICATION_JSON,
        )
        return json.decodeFromString<DatasetDescription>(body)
    }

    /** `POST /v1/datasets/{dataset}/query` — Queries a single page of rows from a dataset. */
    fun queryDataset(
        dataset: String,
        request: QueryRequest = QueryRequest(),
    ): QueryResponse {
        require(dataset.isNotBlank()) { "dataset must not be blank" }
        val payload = buildMap<String, kotlinx.serialization.json.JsonElement> {
            request.filters?.let { put("filters", JsonHelpers.toJsonElement(it)) }
            request.sort?.let { put("sort", JsonPrimitive(it)) }
            request.limit?.let { put("limit", JsonPrimitive(it)) }
            request.cursor?.let { put("cursor", JsonPrimitive(it)) }
        }
        val body = executeRequest(
            method = "POST",
            path = "/v1/datasets/${encodePathSegment(dataset)}/query",
            jsonBody = json.encodeToString(JsonObject(payload)),
            includeAuth = true,
            retryable = true,
            accept = APPLICATION_JSON,
        )
        val root = json.parseToJsonElement(body).jsonObject
        val rows = root["rows"]?.jsonArray?.map { element ->
            JsonHelpers.toMap(element.jsonObject)
        } ?: emptyList()
        val nextCursorElement = root["next_cursor"]
        val nextCursor = if (nextCursorElement == null || nextCursorElement is kotlinx.serialization.json.JsonNull) {
            null
        } else {
            nextCursorElement.jsonPrimitive.content
        }
        val previewLimited = (root["preview_limited"] as? JsonPrimitive)?.booleanOrNull ?: false
        return QueryResponse(rows = rows, nextCursor = nextCursor, previewLimited = previewLimited)
    }

    /** Convenience overload for [queryDataset]. */
    fun queryDataset(
        dataset: String,
        filters: Map<String, Any?>? = null,
        sort: String? = null,
        limit: Int? = null,
        cursor: String? = null,
    ): QueryResponse = queryDataset(
        dataset = dataset,
        request = QueryRequest(
            filters = filters,
            sort = sort,
            limit = limit,
            cursor = cursor,
        ),
    )

    /**
     * Lazily iterates through all pages of a dataset query using cursor pagination.
     *
     * Continues paging whenever `next_cursor` is non-empty and differs from the previous cursor,
     * even if the current page's `rows` list is empty.
     *
     * Every row counts towards your month. Keep each row as it arrives: when a later page fails,
     * `toList()` throws and drops the rows it had collected, while a loop has already handed them to you.
     */
    fun queryAll(
        dataset: String,
        request: QueryRequest = QueryRequest(),
    ): Sequence<Map<String, Any?>> = sequence {
        var currentCursor: String? = request.cursor
        while (true) {
            val page = queryDataset(
                dataset = dataset,
                request = request.copy(cursor = currentCursor),
            )
            for (row in page.rows) {
                yield(row)
            }
            val next = page.nextCursor
            if (next.isNullOrEmpty() || next == currentCursor) {
                break
            }
            currentCursor = next
        }
    }

    /** Convenience overload for [queryAll]. */
    fun queryAll(
        dataset: String,
        filters: Map<String, Any?>? = null,
        sort: String? = null,
        limit: Int? = null,
        cursor: String? = null,
    ): Sequence<Map<String, Any?>> = queryAll(
        dataset = dataset,
        request = QueryRequest(
            filters = filters,
            sort = sort,
            limit = limit,
            cursor = cursor,
        ),
    )

    /**
     * `POST /v1/datasets/{dataset}/export` — Creates a CSV or JSON export.
     *
     * This operation is NEVER retried automatically to avoid creating duplicate exports.
     */
    fun exportDataset(
        dataset: String,
        request: ExportRequest = ExportRequest(),
    ): ExportResponse {
        require(dataset.isNotBlank()) { "dataset must not be blank" }
        val payload = buildMap<String, kotlinx.serialization.json.JsonElement> {
            put("format", JsonPrimitive(request.format.value))
            request.filters?.let { put("filters", JsonHelpers.toJsonElement(it)) }
        }
        val body = executeRequest(
            method = "POST",
            path = "/v1/datasets/${encodePathSegment(dataset)}/export",
            jsonBody = json.encodeToString(JsonObject(payload)),
            includeAuth = true,
            retryable = false,
            accept = APPLICATION_JSON,
        )
        return json.decodeFromString<ExportResponse>(body)
    }

    /** Convenience overload for [exportDataset]. */
    fun exportDataset(
        dataset: String,
        format: ExportFormat = ExportFormat.CSV,
        filters: Map<String, Any?>? = null,
    ): ExportResponse = exportDataset(
        dataset = dataset,
        request = ExportRequest(format = format, filters = filters),
    )

    /**
     * `GET /v1/exports/{exportId}` — Downloads a generated CSV or JSON export as raw text.
     *
     * The link works for 15 minutes and 3 downloads.
     */
    fun downloadExport(exportId: String): String {
        require(exportId.isNotBlank()) { "exportId must not be blank" }
        return executeRequest(
            method = "GET",
            path = "/v1/exports/${encodePathSegment(exportId)}",
            jsonBody = null,
            includeAuth = false,
            retryable = true,
            accept = "*/*",
        )
    }

    /** `GET /v1/auth/providers` — Lists enabled authentication providers. */
    fun getAuthProviders(): AuthProviders {
        val body = executeRequest(
            method = "GET",
            path = "/v1/auth/providers",
            jsonBody = null,
            includeAuth = false,
            retryable = true,
            accept = APPLICATION_JSON,
        )
        return json.decodeFromString<AuthProviders>(body)
    }

    private fun executeRequest(
        method: String,
        path: String,
        jsonBody: String?,
        includeAuth: Boolean,
        retryable: Boolean,
        accept: String,
    ): String {
        val uri = URI.create("$normalizedBaseUrl$path")
        var attempt = 0

        while (true) {
            val requestBuilder = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(timeout)
                .header("Accept", accept)
                .header("User-Agent", USER_AGENT)

            if (includeAuth && !resolvedToken.isNullOrBlank()) {
                requestBuilder.header("Authorization", "Bearer $resolvedToken")
            }

            when (method) {
                "GET" -> requestBuilder.GET()
                "POST" -> {
                    requestBuilder.header("Content-Type", APPLICATION_JSON)
                    requestBuilder.POST(
                        HttpRequest.BodyPublishers.ofString(jsonBody ?: "{}", StandardCharsets.UTF_8),
                    )
                }
                else -> error("Unsupported HTTP method: $method")
            }

            val response = try {
                client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ApiException(
                    message = SensitiveDataRedactor.redact("Request interrupted: ${e.message ?: "interrupted"}", resolvedToken),
                    statusCode = 0,
                    cause = e,
                )
            } catch (e: IOException) {
                throw ApiException(
                    message = SensitiveDataRedactor.redact("Network error: ${e.message ?: e::class.simpleName}", resolvedToken),
                    statusCode = 0,
                    cause = e,
                )
            }

            val status = response.statusCode()
            if (status in 200..299) {
                return response.body()
            }

            val retryAfterHeader = response.headers().firstValue("Retry-After").orElse(null)
            val retryAfterDuration = RetryAfterParser.parse(retryAfterHeader, clock)

            if (retryable && status in RETRYABLE_STATUS_CODES && attempt < maxRetries) {
                if (retryAfterDuration != null && retryAfterDuration > maxRetryDelay) {
                    // Fail fast rather than sleeping for a shorter capped duration and firing early.
                    throw mapError(status, response.body(), retryAfterDuration)
                }

                val delay = retryAfterDuration ?: computeBackoff(attempt)
                try {
                    sleeper(delay)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw ApiException(
                        message = "Retry sleep interrupted",
                        statusCode = status,
                        cause = e,
                    )
                }
                attempt++
                continue
            }

            throw mapError(status, response.body(), retryAfterDuration)
        }
    }

    private fun computeBackoff(attempt: Int): Duration {
        val multiplier = 1L shl attempt.coerceAtMost(10)
        val candidateMillis = INITIAL_BACKOFF_MILLIS * multiplier
        val maxMillis = maxRetryDelay.toMillis()
        return Duration.ofMillis(candidateMillis.coerceAtMost(maxMillis))
    }

    private fun mapError(
        status: Int,
        rawBody: String,
        retryAfterDuration: Duration?,
    ): DataForStartupsException {
        val parsed = try {
            if (rawBody.isNotBlank()) json.decodeFromString<ErrorBody>(rawBody) else null
        } catch (_: Exception) {
            null
        }

        val rawMessage = parsed?.message?.takeIf { it.isNotBlank() }
            ?: rawBody.trim().takeIf { it.isNotEmpty() }
            ?: "HTTP $status error"
        val safeMessage = SensitiveDataRedactor.redact(rawMessage, resolvedToken)
        val errorCode = parsed?.error?.takeIf { it.isNotBlank() }?.let {
            SensitiveDataRedactor.redact(it, resolvedToken)
        }
        val retryAfterSeconds = RetryAfterParser.toCeilingSeconds(retryAfterDuration)

        return when (status) {
            400 -> InvalidRequestException(
                message = safeMessage,
                statusCode = status,
                errorCode = errorCode ?: "invalid_request",
            )
            401, 403 -> AuthenticationException(
                message = safeMessage,
                statusCode = status,
                errorCode = errorCode ?: if (status == 401) "unauthorized" else "insufficient_scope",
            )
            402 -> PaymentRequiredException(
                message = safeMessage,
                checkoutUrl = parsed?.checkoutUrl?.let { SensitiveDataRedactor.redact(it, resolvedToken) },
                statusCode = status,
                errorCode = errorCode ?: "payment_required",
                resetsAt = parsed?.resetsAt?.let { SensitiveDataRedactor.redact(it, resolvedToken) },
            )
            404 -> NotFoundException(
                message = safeMessage,
                statusCode = status,
                errorCode = errorCode ?: "not_found",
            )
            429 -> RateLimitException(
                message = safeMessage,
                retryAfterSeconds = retryAfterSeconds,
                statusCode = status,
                errorCode = errorCode ?: "rate_limited",
            )
            else -> ApiException(
                message = safeMessage,
                statusCode = status,
                errorCode = errorCode,
            )
        }
    }

    private fun encodePathSegment(segment: String): String =
        URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20")

    companion object {
        const val VERSION = "0.2.0"
        const val DEFAULT_BASE_URL = "https://api.dataforstartups.io"
        const val DEFAULT_MAX_RETRIES = 2
        val DEFAULT_TIMEOUT: Duration = Duration.ofSeconds(30)
        val DEFAULT_MAX_RETRY_DELAY: Duration = Duration.ofSeconds(10)

        private const val APPLICATION_JSON = "application/json"
        private const val USER_AGENT = "dataforstartups-kotlin-sdk/$VERSION"
        private const val INITIAL_BACKOFF_MILLIS = 200L
        private val RETRYABLE_STATUS_CODES = setOf(429, 502, 503, 504)
        private val ENV_TOKEN_NAMES = listOf(
            "DATAFORSTARTUPS_API_KEY",
            "DFS_TOKEN",
            "DATAFORSTARTUPS_TOKEN",
        )

        private fun resolveToken(
            token: String?,
            apiKey: String?,
            envProvider: (String) -> String?,
        ): String? {
            token?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            apiKey?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            for (name in ENV_TOKEN_NAMES) {
                envProvider(name)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            }
            return null
        }
    }
}
