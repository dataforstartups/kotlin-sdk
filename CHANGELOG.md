# Changelog

All notable changes to this project will be documented in this file.

## [0.2.0] - 2026-12-31

Works with version 1.1.0 of the API.

### Added
- `Datasets` and `SchemaFamilies` have the four new datasets, `ambassador-programs`, `founder-posts`, `ugc-posts` and `angel-investors`, and their families.
- `access` on `DatasetSummary` and `DatasetDescription`, and `previewLimited` on `QueryResponse`.
- `PaymentRequiredException.resetsAt` says when you get new rows after `row_limit_reached`.
- A daily check that the bundled API contract still matches the live API.

### Changed
- The README explains the rows a month of each plan, the 15 minutes and 3 downloads of an export link, how to keep rows when a later page fails, and how to install from source.

## [0.1.0] - 2026-12-23

### Added
- Initial release of `io.dataforstartups:dataforstartups-kotlin-sdk`.
- `DataForStartupsClient` supporting `listDatasets`, `describeDataset`, `queryDataset`, `queryAll` (`Sequence<Map<String, Any?>>`), `exportDataset`, `downloadExport`, and `getAuthProviders`.
- Sealed exception hierarchy (`DataForStartupsException`, `AuthenticationException`, `PaymentRequiredException`, `RateLimitException`, `NotFoundException`, `InvalidRequestException`, `ApiException`) with Bearer token redaction.
- Automatic retries on safe reads (`GET` and `/query`) for `429`, `502`, `503`, `504` with `Retry-After` delta-seconds and HTTP-date parsing and fail-fast when `Retry-After` exceeds `maxRetryDelay`.
- Pinned OpenAPI contract (`openapi/openapi.json` and `openapi/contract.sha256`).
