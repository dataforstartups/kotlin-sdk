package io.dataforstartups.sdk

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DataForStartupsClientTest {

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val json = Json { ignoreUnknownKeys = true }

    @BeforeEach
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    private fun respond(
        exchange: HttpExchange,
        status: Int,
        body: String,
        contentType: String = "application/json",
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", contentType)
        extraHeaders.forEach { (k, v) -> exchange.responseHeaders.add(k, v) }
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun readRequestBody(exchange: HttpExchange): String =
        exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }

    @Test
    fun `listDatasets sends Bearer auth header and parses all 11 datasets`() {
        var capturedAuth: String? = null
        var capturedUserAgent: String? = null
        server.createContext("/v1/datasets") { exchange ->
            capturedAuth = exchange.requestHeaders.getFirst("Authorization")
            capturedUserAgent = exchange.requestHeaders.getFirst("User-Agent")
            respond(
                exchange,
                200,
                """
                {
                  "datasets": [
                    {"id": "startup-directories", "title": "Startup Directories", "description": "Startup dirs", "schema_family": "directory", "fields": ["id", "name"], "updated_at": "2026-12-21"},
                    {"id": "mcp-directories", "title": "MCP Directories", "description": "MCP dirs", "schema_family": "directory", "fields": ["id", "name"], "updated_at": "2026-12-21"},
                    {"id": "design-directories", "title": "Design Directories", "description": "Design dirs", "schema_family": "directory", "fields": ["id", "name"], "updated_at": "2026-12-21"},
                    {"id": "mac-app-directories", "title": "Mac App Directories", "description": "Mac dirs", "schema_family": "directory", "fields": ["id", "name"], "updated_at": "2026-12-21"},
                    {"id": "x-launches", "title": "X Launches", "description": "Launches on X", "schema_family": "x_launch", "fields": ["id", "likes"], "updated_at": "2026-12-21"},
                    {"id": "startup-credits", "title": "Startup Credits", "description": "Cloud credits", "schema_family": "perk", "fields": ["id", "provider"], "updated_at": "2026-12-21"},
                    {"id": "oss-perks", "title": "OSS Perks", "description": "Open source perks", "schema_family": "perk", "fields": ["id", "provider"], "updated_at": "2026-12-21"},
                    {"id": "ambassador-programs", "title": "Ambassador Programs", "description": "Programs", "schema_family": "ambassador", "access": "free", "fields": ["id", "company"], "updated_at": "2026-12-21"},
                    {"id": "founder-posts", "title": "Founder Posts", "description": "Posts", "schema_family": "post", "access": "paid", "fields": ["id", "hook"], "updated_at": "2026-12-21"},
                    {"id": "ugc-posts", "title": "UGC Posts", "description": "Videos", "schema_family": "ugc", "access": "paid", "fields": ["id", "brand"], "updated_at": "2026-12-21"},
                    {"id": "angel-investors", "title": "Angel Investors", "description": "Angels", "schema_family": "angel", "access": "free", "fields": ["id", "name"], "updated_at": "2026-12-21"}
                  ]
                }
                """.trimIndent(),
            )
        }

        val client = DataForStartupsClient(token = "dfs_test_secret_123", baseUrl = "$baseUrl/")
        val datasets = client.listDatasets()

        assertEquals("Bearer dfs_test_secret_123", capturedAuth)
        assertEquals("dataforstartups-kotlin-sdk/${DataForStartupsClient.VERSION}", capturedUserAgent)
        assertEquals(11, datasets.size)
        assertEquals(Datasets.STARTUP_DIRECTORIES, datasets[0].id)
        assertEquals(SchemaFamilies.DIRECTORY, datasets[0].schemaFamily)
        assertEquals(SchemaFamilies.X_LAUNCH, datasets[4].schemaFamily)
        assertEquals(SchemaFamilies.PERK, datasets[6].schemaFamily)
        assertEquals(
            listOf(
                Datasets.AMBASSADOR_PROGRAMS to SchemaFamilies.AMBASSADOR,
                Datasets.FOUNDER_POSTS to SchemaFamilies.POST,
                Datasets.UGC_POSTS to SchemaFamilies.UGC,
                Datasets.ANGEL_INVESTORS to SchemaFamilies.ANGEL,
            ),
            datasets.drop(7).map { it.id to it.schemaFamily },
        )
        assertEquals(listOf("free", "paid", "paid", "free"), datasets.drop(7).map { it.access })
    }

    @Test
    fun `datasets, families, access and error codes it does not know are kept`() {
        server.createContext("/v1/datasets") { exchange ->
            respond(
                exchange,
                200,
                """{"datasets": [{"id": "moon-landings", "title": "Moon Landings", "description": "Not real", "schema_family": "lunar", "access": "invite_only", "fields": ["id"], "updated_at": "2026-12-31"}]}""",
            )
        }
        server.createContext("/v1/datasets/moon-landings") { exchange ->
            respond(
                exchange,
                200,
                """{"dataset": "moon-landings", "title": "Moon Landings", "description": "Not real", "schema_family": "lunar", "access": "invite_only", "updated_at": "2026-12-31", "fields": [{"name": "crater", "type": "geo_shape", "description": "Where"}]}""",
            )
        }
        server.createContext("/v1/datasets/moon-landings/query") { exchange ->
            respond(exchange, 200, """{"rows": [{"id": "m1"}], "next_cursor": null, "preview_limited": true}""")
        }
        server.createContext("/v1/datasets/moon-landings/export") { exchange ->
            respond(exchange, 409, """{"error": "moon_closed", "message": "Come back later."}""")
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)

        val summary = client.listDatasets().single()
        assertEquals("moon-landings", summary.id)
        assertEquals("lunar", summary.schemaFamily)
        assertEquals("invite_only", summary.access)

        val description = client.describeDataset(summary.id)
        assertEquals("lunar", description.schemaFamily)
        assertEquals("invite_only", description.access)
        assertEquals("geo_shape", description.fields.single().type)

        val page = client.queryDataset(summary.id)
        assertEquals("m1", page.rows.single()["id"])
        assertTrue(page.previewLimited)

        val ex = assertFailsWith<ApiException> { client.exportDataset(summary.id, ExportFormat.CSV) }
        assertEquals("moon_closed", ex.errorCode)
        assertEquals("Come back later.", ex.message)
    }

    @Test
    fun `queryAll hands over earlier rows before row_limit_reached with resetsAt`() {
        server.createContext("/v1/datasets/angel-investors/query") { exchange ->
            if ("c2" in readRequestBody(exchange)) {
                respond(
                    exchange,
                    402,
                    """{"error": "row_limit_reached", "message": "You used the 10,000 rows of this month.", "resets_at": "2027-01-01T00:00:00.000Z"}""",
                )
            } else {
                respond(exchange, 200, """{"rows": [{"id": "a1"}, {"id": "a2"}], "next_cursor": "c2"}""")
            }
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)
        val ids = mutableListOf<Any?>()
        val ex = assertFailsWith<PaymentRequiredException> {
            for (row in client.queryAll(Datasets.ANGEL_INVESTORS)) {
                ids += row["id"]
            }
        }

        assertEquals(listOf<Any?>("a1", "a2"), ids)
        assertEquals("row_limit_reached", ex.errorCode)
        assertEquals("You used the 10,000 rows of this month.", ex.message)
        assertEquals("2027-01-01T00:00:00.000Z", ex.resetsAt)
        assertNull(ex.checkoutUrl)
    }

    @Test
    fun `token resolution honors token, apiKey, DATAFORSTARTUPS_API_KEY, DFS_TOKEN, DATAFORSTARTUPS_TOKEN`() {
        val capturedAuths = CopyOnWriteArrayList<String?>()
        server.createContext("/v1/datasets") { exchange ->
            capturedAuths.add(exchange.requestHeaders.getFirst("Authorization"))
            respond(exchange, 200, """{"datasets": []}""")
        }

        val envAll = mapOf(
            "DATAFORSTARTUPS_API_KEY" to "env_api_key",
            "DFS_TOKEN" to "env_dfs_token",
            "DATAFORSTARTUPS_TOKEN" to "env_dfs_token_2",
        )
        DataForStartupsClient(token = "explicit_token", apiKey = "explicit_key", baseUrl = baseUrl, envProvider = envAll::get).listDatasets()
        DataForStartupsClient(apiKey = "explicit_key", baseUrl = baseUrl, envProvider = envAll::get).listDatasets()
        DataForStartupsClient(baseUrl = baseUrl, envProvider = envAll::get).listDatasets()
        DataForStartupsClient(baseUrl = baseUrl, envProvider = mapOf("DFS_TOKEN" to "env_dfs_token")::get).listDatasets()
        DataForStartupsClient(baseUrl = baseUrl, envProvider = mapOf("DATAFORSTARTUPS_TOKEN" to "env_dfs_token_2")::get).listDatasets()

        assertEquals(
            listOf<String?>(
                "Bearer explicit_token",
                "Bearer explicit_key",
                "Bearer env_api_key",
                "Bearer env_dfs_token",
                "Bearer env_dfs_token_2",
            ),
            capturedAuths.toList(),
        )
    }

    @Test
    fun `describeDataset parses schema fields and enum values`() {
        server.createContext("/v1/datasets/mac-app-directories") { exchange ->
            assertEquals("GET", exchange.requestMethod)
            respond(
                exchange,
                200,
                """
                {
                  "dataset": "mac-app-directories",
                  "title": "Mac App Directories",
                  "description": "Verified Mac app directories",
                  "schema_family": "directory",
                  "updated_at": "2026-12-21",
                  "fields": [
                    {"name": "cost", "type": "enum", "values": ["free", "paid", "freemium"], "description": "Submission cost"},
                    {"name": "domain_rating", "type": "integer", "description": "Ahrefs DR"}
                  ]
                }
                """.trimIndent(),
            )
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)
        val desc = client.describeDataset(Datasets.MAC_APP_DIRECTORIES)

        assertEquals("mac-app-directories", desc.dataset)
        assertEquals("directory", desc.schemaFamily)
        assertEquals(2, desc.fields.size)
        assertEquals(listOf("free", "paid", "freemium"), desc.fields[0].values)
        assertNull(desc.fields[1].values)
    }

    @Test
    fun `queryDataset sends request body and handles empty page`() {
        var receivedBody = ""
        server.createContext("/v1/datasets/startup-directories/query") { exchange ->
            assertEquals("POST", exchange.requestMethod)
            assertEquals("application/json", exchange.requestHeaders.getFirst("Content-Type"))
            receivedBody = readRequestBody(exchange)
            respond(exchange, 200, """{"rows": [], "next_cursor": null}""")
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)
        val response = client.queryDataset(
            dataset = Datasets.STARTUP_DIRECTORIES,
            filters = mapOf("cost" to "free", "requires_backlink" to false),
            sort = "last_verified",
            limit = 10,
        )

        assertTrue(response.rows.isEmpty())
        assertNull(response.nextCursor)

        val parsedReq = json.parseToJsonElement(receivedBody).jsonObject
        assertEquals("last_verified", parsedReq["sort"]?.jsonPrimitive?.content)
        assertEquals("10", parsedReq["limit"]?.jsonPrimitive?.content)
        val filtersObj = parsedReq["filters"]!!.jsonObject
        assertEquals("free", filtersObj["cost"]?.jsonPrimitive?.content)
        assertEquals("false", filtersObj["requires_backlink"]?.jsonPrimitive?.content)
    }

    @Test
    fun `queryAll pages through multiple cursors including an empty intermediate page with next_cursor`() {
        val seenCursors = CopyOnWriteArrayList<String?>()
        server.createContext("/v1/datasets/startup-directories/query") { exchange ->
            val req = json.parseToJsonElement(readRequestBody(exchange)).jsonObject
            val cursor = req["cursor"]?.jsonPrimitive?.content
            seenCursors.add(cursor)
            when (cursor) {
                null -> respond(
                    exchange,
                    200,
                    """{"rows": [{"id": "row-1", "domain_rating": 90, "active": true}], "next_cursor": "c2"}""",
                )
                "c2" -> respond(
                    exchange,
                    200,
                    // Empty rows with non-empty next_cursor MUST continue paging!
                    """{"rows": [], "next_cursor": "c3"}""",
                )
                "c3" -> respond(
                    exchange,
                    200,
                    """{"rows": [{"id": "row-2", "notes": null, "score": 4.5}], "next_cursor": null}""",
                )
                else -> respond(exchange, 400, """{"error": "invalid_request", "message": "Unexpected cursor"}""")
            }
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)
        val rows = client.queryAll(Datasets.STARTUP_DIRECTORIES, limit = 1).toList()

        assertEquals(listOf(null, "c2", "c3"), seenCursors)
        assertEquals(2, rows.size)
        assertEquals("row-1", rows[0]["id"])
        assertEquals(90L, rows[0]["domain_rating"])
        assertEquals(true, rows[0]["active"])
        assertEquals("row-2", rows[1]["id"])
        assertNull(rows[1]["notes"])
        assertEquals(4.5, rows[1]["score"])
    }

    @Test
    fun `queryAll stops if next_cursor repeats previous cursor`() {
        val calls = AtomicInteger(0)
        server.createContext("/v1/datasets/oss-perks/query") { exchange ->
            calls.incrementAndGet()
            respond(exchange, 200, """{"rows": [{"id": "p1"}], "next_cursor": "same-cursor"}""")
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)
        val rows = client.queryAll(Datasets.OSS_PERKS, cursor = "same-cursor").toList()

        assertEquals(1, calls.get())
        assertEquals(1, rows.size)
    }

    @Test
    fun `exportDataset, downloadExport, and getAuthProviders work end to end`() {
        server.createContext("/v1/datasets/startup-credits/export") { exchange ->
            assertEquals("POST", exchange.requestMethod)
            val body = json.parseToJsonElement(readRequestBody(exchange)).jsonObject
            assertEquals("csv", body["format"]?.jsonPrimitive?.content)
            respond(
                exchange,
                200,
                """{"url": "$baseUrl/v1/exports/exp-123", "expires_at": "2026-12-23T02:00:00.000Z"}""",
            )
        }
        server.createContext("/v1/exports/exp-123") { exchange ->
            assertEquals("GET", exchange.requestMethod)
            assertNull(exchange.requestHeaders.getFirst("Authorization"))
            respond(exchange, 200, "id,provider\n1,AWS\n", contentType = "text/csv")
        }
        server.createContext("/v1/auth/providers") { exchange ->
            assertEquals("GET", exchange.requestMethod)
            respond(exchange, 200, """{"email_otp": true, "google": true, "github": false}""")
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)

        val export = client.exportDataset(Datasets.STARTUP_CREDITS, ExportFormat.CSV)
        assertEquals("$baseUrl/v1/exports/exp-123", export.url)
        assertEquals("2026-12-23T02:00:00.000Z", export.expiresAt)

        val csv = client.downloadExport("exp-123")
        assertEquals("id,provider\n1,AWS\n", csv)

        val providers = client.getAuthProviders()
        assertTrue(providers.emailOtp)
        assertTrue(providers.google)
        assertFalse(providers.github)
    }

    @Test
    fun `401 and 403 throw AuthenticationException and never leak token or Authorization header`() {
        val secretToken = "dfs_super_secret_token_987654321"
        server.createContext("/v1/datasets") { exchange ->
            // Simulate even a misbehaving server echoing the Authorization header/token back
            respond(
                exchange,
                401,
                """{"error": "unauthorized", "message": "Rejected Authorization: Bearer $secretToken"}""",
            )
        }
        server.createContext("/v1/datasets/oss-perks/export") { exchange ->
            respond(
                exchange,
                403,
                """{"error": "insufficient_scope", "message": "Token $secretToken lacks datasets:export"}""",
            )
        }

        val client = DataForStartupsClient(token = secretToken, baseUrl = baseUrl)

        val ex401 = assertFailsWith<AuthenticationException> { client.listDatasets() }
        assertEquals(401, ex401.statusCode)
        assertEquals("unauthorized", ex401.errorCode)
        assertFalse(ex401.message!!.contains(secretToken))
        assertFalse(ex401.toString().contains(secretToken))
        assertFalse(ex401.message!!.contains("Bearer $secretToken"))

        val ex403 = assertFailsWith<AuthenticationException> {
            client.exportDataset(Datasets.OSS_PERKS, ExportFormat.JSON)
        }
        assertEquals(403, ex403.statusCode)
        assertEquals("insufficient_scope", ex403.errorCode)
        assertFalse(ex403.message!!.contains(secretToken))
        assertFalse(ex403.toString().contains(secretToken))
    }

    @Test
    fun `402 throws PaymentRequiredException with checkoutUrl, 400 and 404 throw typed exceptions`() {
        server.createContext("/v1/datasets/x-launches/query") { exchange ->
            respond(
                exchange,
                402,
                """{"error": "payment_required", "message": "Free plan limit reached", "checkout_url": "https://checkout.dodopayments.com/pay_123"}""",
            )
        }
        server.createContext("/v1/datasets/design-directories/query") { exchange ->
            respond(
                exchange,
                400,
                """{"error": "invalid_filter", "message": "Unknown filter key foo"}""",
            )
        }
        server.createContext("/v1/datasets/does-not-exist") { exchange ->
            respond(
                exchange,
                404,
                """{"error": "not_found", "message": "Dataset not found"}""",
            )
        }

        val client = DataForStartupsClient(token = "tok", baseUrl = baseUrl)

        val ex402 = assertFailsWith<PaymentRequiredException> { client.queryDataset(Datasets.X_LAUNCHES) }
        assertEquals(402, ex402.statusCode)
        assertEquals("payment_required", ex402.errorCode)
        assertEquals("https://checkout.dodopayments.com/pay_123", ex402.checkoutUrl)

        val ex400 = assertFailsWith<InvalidRequestException> { client.queryDataset(Datasets.DESIGN_DIRECTORIES) }
        assertEquals(400, ex400.statusCode)
        assertEquals("invalid_filter", ex400.errorCode)

        val ex404 = assertFailsWith<NotFoundException> { client.describeDataset("does-not-exist") }
        assertEquals(404, ex404.statusCode)
        assertEquals("not_found", ex404.errorCode)
    }

    @Test
    fun `safe reads retry on 429 honoring delta-seconds and HTTP-date Retry-After, and on 503`() {
        val fixedNow = Instant.parse("2026-12-23T10:00:00Z")
        val fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC)
        val sleeps = CopyOnWriteArrayList<Duration>()
        val calls = AtomicInteger(0)

        val httpDateRetry = DateTimeFormatter.RFC_1123_DATE_TIME.format(
            ZonedDateTime.ofInstant(fixedNow.plusSeconds(3), ZoneOffset.UTC),
        )

        server.createContext("/v1/datasets") { exchange ->
            when (calls.incrementAndGet()) {
                1 -> respond(
                    exchange,
                    429,
                    """{"error": "rate_limited", "message": "Slow down"}""",
                    extraHeaders = mapOf("Retry-After" to "2"),
                )
                2 -> respond(
                    exchange,
                    429,
                    """{"error": "rate_limited", "message": "Still busy"}""",
                    extraHeaders = mapOf("Retry-After" to httpDateRetry),
                )
                else -> respond(exchange, 200, """{"datasets": []}""")
            }
        }

        val client = DataForStartupsClient(
            token = "tok",
            baseUrl = baseUrl,
            maxRetries = 2,
            maxRetryDelay = Duration.ofSeconds(10),
            clock = fixedClock,
            sleeper = { sleeps.add(it) },
        )

        val result = client.listDatasets()
        assertTrue(result.isEmpty())
        assertEquals(3, calls.get())
        assertEquals(listOf(Duration.ofSeconds(2), Duration.ofSeconds(3)), sleeps)

        // Also verify 503 retry on POST /query
        val queryCalls = AtomicInteger(0)
        val querySleeps = CopyOnWriteArrayList<Duration>()
        server.createContext("/v1/datasets/mcp-directories/query") { exchange ->
            if (queryCalls.incrementAndGet() == 1) {
                respond(exchange, 503, """{"error": "unavailable", "message": "Try again"}""")
            } else {
                respond(exchange, 200, """{"rows": [{"id": "m1"}], "next_cursor": null}""")
            }
        }
        val queryClient = DataForStartupsClient(
            token = "tok",
            baseUrl = baseUrl,
            maxRetries = 2,
            sleeper = { querySleeps.add(it) },
        )
        val page = queryClient.queryDataset(Datasets.MCP_DIRECTORIES)
        assertEquals(2, queryCalls.get())
        assertEquals(1, querySleeps.size)
        assertEquals(1, page.rows.size)
    }

    @Test
    fun `429 fails fast without sleeping when Retry-After exceeds maxRetryDelay`() {
        val fixedNow = Instant.parse("2026-12-23T10:00:00Z")
        val fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC)
        val sleeps = CopyOnWriteArrayList<Duration>()
        val deltaCalls = AtomicInteger(0)

        server.createContext("/v1/datasets") { exchange ->
            deltaCalls.incrementAndGet()
            respond(
                exchange,
                429,
                """{"error": "rate_limited", "message": "Too many requests"}""",
                extraHeaders = mapOf("Retry-After" to "60"),
            )
        }

        val httpDateCalls = AtomicInteger(0)
        val farHttpDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
            ZonedDateTime.ofInstant(fixedNow.plusSeconds(45), ZoneOffset.UTC),
        )
        server.createContext("/v1/datasets/x-launches") { exchange ->
            httpDateCalls.incrementAndGet()
            respond(
                exchange,
                429,
                """{"error": "rate_limited", "message": "Too many requests"}""",
                extraHeaders = mapOf("Retry-After" to farHttpDate),
            )
        }

        val client = DataForStartupsClient(
            token = "tok",
            baseUrl = baseUrl,
            maxRetries = 2,
            maxRetryDelay = Duration.ofSeconds(10),
            clock = fixedClock,
            sleeper = { sleeps.add(it) },
        )

        val exDelta = assertFailsWith<RateLimitException> { client.listDatasets() }
        assertEquals(429, exDelta.statusCode)
        assertEquals(60L, exDelta.retryAfterSeconds)
        assertEquals(1, deltaCalls.get())
        assertTrue(sleeps.isEmpty())

        val exDate = assertFailsWith<RateLimitException> { client.describeDataset(Datasets.X_LAUNCHES) }
        assertEquals(429, exDate.statusCode)
        assertEquals(45L, exDate.retryAfterSeconds)
        assertEquals(1, httpDateCalls.get())
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun `exportDataset is NEVER retried automatically on 429 or 503`() {
        val sleeps = CopyOnWriteArrayList<Duration>()
        val calls429 = AtomicInteger(0)
        val calls503 = AtomicInteger(0)

        server.createContext("/v1/datasets/startup-directories/export") { exchange ->
            calls429.incrementAndGet()
            respond(
                exchange,
                429,
                """{"error": "rate_limited", "message": "Rate limited"}""",
                extraHeaders = mapOf("Retry-After" to "1"),
            )
        }
        server.createContext("/v1/datasets/oss-perks/export") { exchange ->
            calls503.incrementAndGet()
            respond(exchange, 503, """{"error": "unavailable", "message": "Upstream error"}""")
        }

        val client = DataForStartupsClient(
            token = "tok",
            baseUrl = baseUrl,
            maxRetries = 3,
            maxRetryDelay = Duration.ofSeconds(10),
            sleeper = { sleeps.add(it) },
        )

        val ex429 = assertFailsWith<RateLimitException> {
            client.exportDataset(Datasets.STARTUP_DIRECTORIES, ExportFormat.CSV)
        }
        assertEquals(1L, ex429.retryAfterSeconds)
        assertEquals(1, calls429.get())
        assertTrue(sleeps.isEmpty())

        val ex503 = assertFailsWith<ApiException> {
            client.exportDataset(Datasets.OSS_PERKS, ExportFormat.JSON)
        }
        assertEquals(503, ex503.statusCode)
        assertEquals(1, calls503.get())
        assertTrue(sleeps.isEmpty())
    }
}
