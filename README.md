# DataForStartups Kotlin SDK

Official Kotlin SDK for the [DataForStartups](https://dataforstartups.io) REST API.

- Artifact: `io.dataforstartups:dataforstartups-kotlin-sdk:0.1.0`
- Package: `io.dataforstartups.sdk`
- Runtime: JVM 17+ (`java.net.http.HttpClient` + `kotlinx.serialization`)

## Installation

### Gradle (Kotlin DSL)

```kotlin
dependencies {
    implementation("io.dataforstartups:dataforstartups-kotlin-sdk:0.1.0")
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

    // 4. Lazily iterate all pages with cursor pagination
    val allNames = client.queryAll(
        dataset = Datasets.STARTUP_DIRECTORIES,
        filters = mapOf("cost" to "free"),
        limit = 50,
    ).mapNotNull { it["name"] as? String }.toList()
    println("Total rows: ${allNames.size}")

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

## Configuration

`DataForStartupsClient` accepts:

- `token` / `apiKey`: Bearer token. Falls back to `DATAFORSTARTUPS_API_KEY`, `DFS_TOKEN`, then `DATAFORSTARTUPS_TOKEN`.
- `baseUrl`: Defaults to `https://api.dataforstartups.io`.
- `timeout`: Request and connect timeout (default: `30s`).
- `maxRetries`: Max automatic retries for safe reads (`GET` and `POST /query`) on `429`, `502`, `503`, `504` (default: `2`). `exportDataset` is never retried automatically.
- `maxRetryDelay`: Maximum `Retry-After` / backoff wait (default: `10s`). If a `Retry-After` header exceeds `maxRetryDelay`, the client fails fast with `RateLimitException` instead of sleeping for a shorter capped duration.

## Error Handling

All API errors inherit from the sealed class `DataForStartupsException`:

- `AuthenticationException` (401 / 403)
- `PaymentRequiredException` (402, includes `checkoutUrl`)
- `RateLimitException` (429, includes `retryAfterSeconds`)
- `NotFoundException` (404)
- `InvalidRequestException` (400)
- `ApiException` (other HTTP / transport errors)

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
