# Changelog

All notable changes to this project will be documented in this file.

## [0.1.0] - 2026-12-23

### Added
- Initial release of `io.dataforstartups:dataforstartups-kotlin-sdk`.
- `DataForStartupsClient` supporting `listDatasets`, `describeDataset`, `queryDataset`, `queryAll` (`Sequence<Map<String, Any?>>`), `exportDataset`, `downloadExport`, and `getAuthProviders`.
- Sealed exception hierarchy (`DataForStartupsException`, `AuthenticationException`, `PaymentRequiredException`, `RateLimitException`, `NotFoundException`, `InvalidRequestException`, `ApiException`) with Bearer token redaction.
- Automatic retries on safe reads (`GET` and `/query`) for `429`, `502`, `503`, `504` with `Retry-After` delta-seconds and HTTP-date parsing and fail-fast when `Retry-After` exceeds `maxRetryDelay`.
- Pinned OpenAPI contract (`openapi/openapi.json` and `openapi/contract.sha256`).
