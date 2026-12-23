package io.dataforstartups.sdk

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Known dataset slugs in the DataForStartups catalog. */
object Datasets {
    const val STARTUP_DIRECTORIES = "startup-directories"
    const val MCP_DIRECTORIES = "mcp-directories"
    const val DESIGN_DIRECTORIES = "design-directories"
    const val MAC_APP_DIRECTORIES = "mac-app-directories"
    const val X_LAUNCHES = "x-launches"
    const val STARTUP_CREDITS = "startup-credits"
    const val OSS_PERKS = "oss-perks"
}

/** Known schema families in the DataForStartups catalog. */
object SchemaFamilies {
    const val DIRECTORY = "directory"
    const val X_LAUNCH = "x_launch"
    const val PERK = "perk"
}

@Serializable
data class DatasetSummary(
    val id: String,
    val title: String,
    val description: String,
    @SerialName("schema_family")
    val schemaFamily: String,
    val fields: List<String>,
    @SerialName("updated_at")
    val updatedAt: String,
)

@Serializable
internal data class ListDatasetsResponse(
    val datasets: List<DatasetSummary>,
)

@Serializable
data class FieldDescriptor(
    val name: String,
    val type: String,
    val description: String,
    val values: List<String>? = null,
)

@Serializable
data class DatasetDescription(
    val dataset: String,
    val title: String,
    val description: String,
    @SerialName("schema_family")
    val schemaFamily: String,
    @SerialName("updated_at")
    val updatedAt: String,
    val fields: List<FieldDescriptor>,
)

data class QueryRequest(
    val filters: Map<String, Any?>? = null,
    val sort: String? = null,
    val limit: Int? = null,
    val cursor: String? = null,
)

data class QueryResponse(
    val rows: List<Map<String, Any?>>,
    val nextCursor: String? = null,
)

enum class ExportFormat(val value: String) {
    CSV("csv"),
    JSON("json"),
}

data class ExportRequest(
    val format: ExportFormat = ExportFormat.CSV,
    val filters: Map<String, Any?>? = null,
)

@Serializable
data class ExportResponse(
    val url: String,
    @SerialName("expires_at")
    val expiresAt: String,
)

@Serializable
data class AuthProviders(
    @SerialName("email_otp")
    val emailOtp: Boolean,
    val google: Boolean,
    val github: Boolean,
)

@Serializable
internal data class ErrorBody(
    val error: String? = null,
    val message: String? = null,
    @SerialName("checkout_url")
    val checkoutUrl: String? = null,
)
