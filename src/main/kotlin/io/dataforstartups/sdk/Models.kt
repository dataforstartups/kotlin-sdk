package io.dataforstartups.sdk

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Known dataset slugs in the DataForStartups catalog. A slug that is not listed here works too. */
object Datasets {
    const val STARTUP_DIRECTORIES = "startup-directories"
    const val MCP_DIRECTORIES = "mcp-directories"
    const val DESIGN_DIRECTORIES = "design-directories"
    const val MAC_APP_DIRECTORIES = "mac-app-directories"
    const val X_LAUNCHES = "x-launches"
    const val STARTUP_CREDITS = "startup-credits"
    const val OSS_PERKS = "oss-perks"
    const val AMBASSADOR_PROGRAMS = "ambassador-programs"
    const val FOUNDER_POSTS = "founder-posts"
    const val UGC_POSTS = "ugc-posts"
    const val ANGEL_INVESTORS = "angel-investors"
}

/** Known schema families in the DataForStartups catalog. The API can add new ones. */
object SchemaFamilies {
    const val DIRECTORY = "directory"
    const val X_LAUNCH = "x_launch"
    const val PERK = "perk"
    const val AMBASSADOR = "ambassador"
    const val POST = "post"
    const val UGC = "ugc"
    const val ANGEL = "angel"
}

/** [access] is `free`, or `paid` when the Free plan gets only 25 rows of the dataset. */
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
    val access: String? = null,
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

/** [access] is `free`, or `paid` when the Free plan gets only 25 rows of the dataset. */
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
    val access: String? = null,
)

data class QueryRequest(
    val filters: Map<String, Any?>? = null,
    val sort: String? = null,
    val limit: Int? = null,
    val cursor: String? = null,
)

/** [previewLimited] is true when the Free plan sees only 25 rows of the dataset. */
data class QueryResponse(
    val rows: List<Map<String, Any?>>,
    val nextCursor: String? = null,
    val previewLimited: Boolean = false,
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
    @SerialName("resets_at")
    val resetsAt: String? = null,
)
