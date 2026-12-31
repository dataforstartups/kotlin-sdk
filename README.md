# DataForStartups Kotlin SDK

Official Kotlin SDK for the [DataForStartups](https://dataforstartups.io) REST API.

- Artifact: `io.dataforstartups:dataforstartups-kotlin-sdk:0.2.0`
- Package: `io.dataforstartups.sdk`
- Runtime: JVM 17+ (`java.net.http.HttpClient` + `kotlinx.serialization`)

## Installation

The SDK is not on Maven Central yet. Build it from source with JDK 17 or 21:

```bash
git clone https://github.com/dataforstartups/kotlin-sdk.git
cd kotlin-sdk
./gradlew publishToMavenLocal
```

Then add it to your `build.gradle.kts`:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("io.dataforstartups:dataforstartups-kotlin-sdk:0.2.0")
}
```

## Quick Start

```kotlin
import io.dataforstartups.sdk.DataForStartupsClient
import io.dataforstartups.sdk.Datasets
import io.dataforstartups.sdk.ExportFormat

fun main() {
    // Reads DATAFORSTARTUPS_API_KEY, DFS_TOKEN, or DATAFORSTARTUPS_TOKEN by default,
    // or pass token / apiKey explicitly.
    val client = DataForStartupsClient(token = System.getenv("DATAFORSTARTUPS_API_KEY"))

    // 1. Discover datasets
    val datasets = client.listDatasets()
    println("Available datasets: ${datasets.map { it.id }}")

    // 2. Inspect schema and allowed enum values
    val schema = client.describeDataset(Datasets.MAC_APP_DIRECTORIES)
    println("Fields: ${schema.fields.map { it.name }}")

    // 3. Query a single page
    val page = client.queryDataset(
        dataset = Datasets.MAC_APP_DIRECTORIES,
        filters = mapOf("cost" to "free", "status" to "live", "requires_backlink" to false),
        sort = "last_verified",
        limit = 10,
    )
    println("First page rows: ${page.rows.size}, nextCursor=${page.nextCursor}")

    // 4. Lazily iterate all pages. Each row counts towards your month
    val rows = mutableListOf<Map<String, Any?>>()
    for (row in client.queryAll(
        dataset = Datasets.STARTUP_DIRECTORIES,
        filters = mapOf("cost" to "free"),
        limit = 50,
    )) {
        rows += row
    }
    println("Total rows: ${rows.size}")

    // 5. Export and download (paid plans)
    val export = client.exportDataset(Datasets.STARTUP_CREDITS, ExportFormat.CSV)
    val exportId = export.url.substringAfterLast('/')
    val csv = client.downloadExport(exportId)
    println(csv.lineSequence().take(5).joinToString("\n"))

    // 6. Inspect enabled auth providers
    val providers = client.getAuthProviders()
    println("Providers: $providers")
}
```

## Datasets and rows

There are 11 datasets: `startup-directories`, `mcp-directories`, `design-directories`, `mac-app-directories`, `startup-credits`, `oss-perks`, `angel-investors`, `ambassador-programs`, `founder-posts`, `ugc-posts` and `x-launches`. A new dataset works without a new version of this SDK.

| Plan | Rows a month |
| --- | --- |
| Free | 300 |
| Founder, Lifetime | 3,000 |
| Team | 10,000 |

- Every row you get counts, also one you got before. The rows of an export count too.
- The Free plan gets 25 rows each of `founder-posts` and `ugc-posts`. Keep `limit` at 25 or lower for these two. `previewLimited` is then true.
- Exports need a paid plan. A download link works for 15 minutes and 3 downloads.
- When fewer rows are left than you asked for, you get those. The next call fails with `row_limit_reached`.

## Configuration

`DataForStartupsClient` accepts:

- `token` / `apiKey`: Bearer token. Falls back to `DATAFORSTARTUPS_API_KEY`, `DFS_TOKEN`, then `DATAFORSTARTUPS_TOKEN`.
- `baseUrl`: Defaults to `https://api.dataforstartups.io`.
- `timeout`: Request and connect timeout (default: `30s`).
- `maxRetries`: Max automatic retries for safe reads (`GET` and `POST /query`) on `429`, `502`, `503`, `504` (default: `2`). `exportDataset` is never retried automatically.
- `maxRetryDelay`: Maximum `Retry-After` / backoff wait (default: `10s`). If a `Retry-After` header exceeds `maxRetryDelay`, the client fails fast with `RateLimitException` instead of sleeping for a shorter capped duration.
- The API answers too many calls with `Retry-After: 60`. That is longer than the default `maxRetryDelay`, so you get `RateLimitException` right away. Set `maxRetryDelay` to 60 seconds or more to wait instead.

## Error Handling

All API errors inherit from the sealed class `DataForStartupsException`:

- `AuthenticationException` (401 / 403)
- `PaymentRequiredException` (402, includes `checkoutUrl` and `resetsAt`). `errorCode` is `payment_required` when your plan does not include it, or `row_limit_reached` when you used the rows of this month or a file needs more than you have left.
- `RateLimitException` (429, includes `retryAfterSeconds`)
- `NotFoundException` (404)
- `InvalidRequestException` (400)
- `ApiException` (other HTTP / transport errors)

`errorCode` is always the code the API sent, also one this SDK does not know.

`queryAll` fetches a page only when you need it. Loop over it and keep each row, as above. `toList()` throws when a later page fails, and the rows it already got are lost.

Exceptions never include the `Authorization` header or Bearer token in messages, properties, or `toString()`.

## Development

```bash
# Verify pinned OpenAPI contract digest
(cd openapi && sha256sum -c contract.sha256)

# Run tests
./gradlew test
```

## License

MIT — see [LICENSE](LICENSE).
