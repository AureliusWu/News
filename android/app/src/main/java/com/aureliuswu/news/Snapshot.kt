package com.aureliuswu.news

import java.io.IOException
import java.net.URI
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val MAX_SNAPSHOT_BYTES = 8 * 1024 * 1024

internal data class Article(
    val id: Long,
    val title: String,
    val summary: String?,
    val url: String,
    val publisher: String,
    val region: String,
    val language: String,
    val category: String,
    val publishedAt: Instant,
)

internal data class Edition(
    val generatedAt: Instant,
    val healthy: Int,
    val configured: Int,
    val articles: List<Article>,
) {
    fun isDelayed(now: Instant) = Duration.between(generatedAt, now) > Duration.ofHours(2)
    fun isUsable(now: Instant) = generatedAt <= now.plusSeconds(300) &&
        Duration.between(generatedAt, now) <= Duration.ofHours(72)
}

internal data class Filters(
    val query: String = "",
    val category: String = "",
    val language: String = "",
    val region: String = "",
    val publisher: String = "",
) {
    fun applyTo(articles: List<Article>): List<Article> {
        val needle = query.trim()
        return articles.filter { article ->
            (category.isEmpty() || category == article.category) &&
                (language.isEmpty() || language == article.language) &&
                (region.isEmpty() || region == article.region) &&
                (publisher.isEmpty() || publisher == article.publisher) &&
                (needle.isEmpty() || article.title.contains(needle, ignoreCase = true) ||
                    article.publisher.contains(needle, ignoreCase = true))
        }
    }
}

internal enum class Problem {
    OFFLINE, INVALID, EXPIRED, EMPTY, OLDER, NOT_SAVED
}

internal class Rejected(val problem: Problem) : IOException(problem.name)

// Keep validation in step with frontend/src/snapshot/transport.ts. Only parse the fields
// used by this reader. Preview and compact snapshots cannot be promoted to full editions.
@Serializable
private data class WireSnapshot(
    @SerialName("schema_version") val schemaVersion: Int,
    @SerialName("generated_at") val generatedAt: String,
    @SerialName("content_sha256") val contentHash: String,
    val articles: List<WireArticle>,
    val sources: List<WireSource>,
    val health: WireHealth,
    val meta: WireMeta,
)

@Serializable
private data class WireHealth(
    val configured: Int,
    val healthy: Int,
    @SerialName("gate_pass") val gatePass: Boolean,
)

@Serializable
private data class WireMeta(
    @SerialName("publication_mode") val mode: String,
    @SerialName("article_count") val count: Int,
)

@Serializable
private data class WireSource(val slug: String, val name: String)

@Serializable
private data class WireArticle(
    val id: Long,
    val title: String,
    val summary: String?,
    val url: String,
    @SerialName("image_url") val imageUrl: String?,
    val source: WireSource,
    val region: String,
    val language: String,
    val category: String,
    @SerialName("published_at") val publishedAt: String,
)

internal fun safeOriginalUrl(value: String): Boolean {
    if (value.length > 8192 || value.any { it == '\\' || it.isISOControl() }) return false
    val parsed = try { URI(value) } catch (_: java.net.URISyntaxException) { return false }
    return (parsed.scheme.equals("https", true) || parsed.scheme.equals("http", true)) &&
        parsed.rawUserInfo == null && !parsed.host.isNullOrBlank() &&
        (parsed.port == -1 || parsed.port in 1..65535)
}

internal object SnapshotCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val digest = Regex("[a-f0-9]{64}")

    fun decode(bytes: ByteArray, now: Instant): Edition {
        try {
            require(bytes.size in 1..MAX_SNAPSHOT_BYTES)
            val value = json.decodeFromString<WireSnapshot>(bytes.decodeToString(throwOnInvalidSequence = true))
            require(value.schemaVersion == 1 && value.meta.mode == "snapshot")
            require(digest.matches(value.contentHash))
            val generated = Instant.parse(value.generatedAt)
            require(generated <= now.plusSeconds(300))
            if (Duration.between(generated, now) > Duration.ofHours(72)) throw Rejected(Problem.EXPIRED)
            require(value.articles.size == value.meta.count && value.articles.size <= 5000)
            if (value.articles.isEmpty()) throw Rejected(Problem.EMPTY)
            require(value.health.gatePass)
            require(value.health.configured > 0 && value.health.healthy in 0..value.health.configured)
            val sources = value.sources.associateBy { it.slug }
            require(sources.size == value.sources.size)
            val ids = hashSetOf<Long>()
            val urls = hashSetOf<String>()
            val rows = value.articles.map { item ->
                require(item.id in 1..9_007_199_254_740_991L && ids.add(item.id))
                require(safeOriginalUrl(item.url) && urls.add(item.url))
                require(item.imageUrl == null || safeOriginalUrl(item.imageUrl))
                require(item.title.isNotBlank() && item.title.codePointCount(0, item.title.length) <= 500)
                require(item.summary == null || item.summary.codePointCount(0, item.summary.length) <= 280)
                require(item.source.slug.isNotBlank() && item.source.name.isNotBlank())
                require(sources[item.source.slug]?.name == item.source.name)
                val published = Instant.parse(item.publishedAt)
                require(published <= now.plusSeconds(3600))
                Article(
                    item.id, item.title.trim(), item.summary?.trim()?.takeIf { it.isNotEmpty() },
                    item.url, item.source.name, item.region, item.language, item.category, published,
                )
            }
            return Edition(generated, value.health.healthy, value.health.configured, rows)
        } catch (failure: Rejected) {
            throw failure
        } catch (_: IllegalArgumentException) {
            throw Rejected(Problem.INVALID)
        } catch (_: java.time.DateTimeException) {
            throw Rejected(Problem.INVALID)
        } catch (_: java.nio.charset.CharacterCodingException) {
            throw Rejected(Problem.INVALID)
        }
    }
}
