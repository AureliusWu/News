package com.aureliuswu.news

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Instant
import javax.net.ssl.HttpsURLConnection

internal const val SNAPSHOT_ENDPOINT = "https://aureliuswu.github.io/News/data/news.json"

internal fun InputStream.readLimited(limit: Int = MAX_SNAPSHOT_BYTES): ByteArray {
    val buffer = ByteArray(16 * 1024)
    val out = ByteArrayOutputStream()
    while (true) {
        val n = read(buffer)
        if (n == -1) return out.toByteArray()
        if (n > limit - out.size()) throw Rejected(Problem.INVALID)
        out.write(buffer, 0, n)
    }
}

// No account, cookies, background polling, backend or app-embedded browser.
internal fun fetchPublishedSnapshot(): ByteArray {
    val connection = URL(SNAPSHOT_ENDPOINT).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 12_000
        connection.useCaches = false
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        if (connection.responseCode != 200) throw IOException("HTTP response was not 200")
        if (connection.contentLengthLong > MAX_SNAPSHOT_BYTES) throw Rejected(Problem.INVALID)
        return connection.inputStream.use { it.readLimited() }
    } finally {
        connection.disconnect()
    }
}

internal class EditionCache(private val directory: File) {
    private val destination = File(directory, "news-v1.json")

    fun read(): ByteArray = destination.inputStream().buffered().use { it.readLimited() }

    fun replace(bytes: ByteArray) {
        // The temporary file lives on the same filesystem. A failed save leaves the old file intact.
        val temp = File.createTempFile("news-", ".tmp", directory)
        try {
            temp.outputStream().use {
                it.write(bytes)
                it.fd.sync()
            }
            Files.move(
                temp.toPath(), destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            temp.delete()
        }
    }
}

internal data class ReadingState(
    val edition: Edition? = null,
    val refreshing: Boolean = false,
    val fromDisk: Boolean = false,
    val problem: Problem? = null,
) {
    fun at(now: Instant): ReadingState =
        if (edition == null || edition.isUsable(now)) this
        else ReadingState(refreshing = refreshing, problem = Problem.EXPIRED)
}

// A ViewModel serializes its own refreshes, but another reader can share the app's cache.
// Keep network requests outside this process-wide compare-and-replace section.
private val editionCommitLock = Any()

internal class NewsRepository(
    private val cache: EditionCache,
    private val fetch: () -> ByteArray = ::fetchPublishedSnapshot,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun cached(): ReadingState = try {
        ReadingState(SnapshotCodec.decode(cache.read(), clock.instant()), fromDisk = true)
    } catch (failure: Rejected) {
        ReadingState(problem = failure.problem)
    } catch (_: IOException) {
        ReadingState()
    } catch (_: SecurityException) {
        ReadingState()
    }

    fun refresh(previous: ReadingState): ReadingState {
        fun fallback(problem: Problem): ReadingState {
            val valid = previous.at(clock.instant())
            val saved = cached()
            val retained = if (saved.edition != null &&
                (valid.edition == null || saved.edition.generatedAt > valid.edition.generatedAt)
            ) saved else valid
            val reason = if (retained.edition == null && problem == Problem.OFFLINE &&
                (valid.problem == Problem.EXPIRED || saved.problem == Problem.EXPIRED)
            ) {
                Problem.EXPIRED
            } else {
                problem
            }
            return retained.copy(refreshing = false, problem = reason)
        }
        val bytes: ByteArray
        val edition: Edition
        try {
            bytes = fetch()
            edition = SnapshotCodec.decode(bytes, clock.instant())
        } catch (failure: Rejected) {
            return fallback(failure.problem)
        } catch (_: IOException) {
            return fallback(Problem.OFFLINE)
        } catch (_: SecurityException) {
            return fallback(Problem.OFFLINE)
        }
        val prior = previous.at(clock.instant()).edition
        if (prior != null && edition.generatedAt < prior.generatedAt) return fallback(Problem.OLDER)
        return synchronized(editionCommitLock) { save(bytes, edition) }
    }

    private fun save(bytes: ByteArray, edition: Edition): ReadingState {
        val saved = try {
            cache.read()
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
        if (saved != null) {
            // Equal timestamps and lengths can still contain editorial corrections.
            if (bytes.contentEquals(saved)) return ReadingState(edition)
            val other = try {
                SnapshotCodec.decode(saved, clock.instant())
            } catch (_: Rejected) {
                null // Invalid or expired files must not block recovery.
            }
            if (other != null && other.generatedAt > edition.generatedAt) {
                return ReadingState(other, fromDisk = true, problem = Problem.OLDER)
            }
        }
        val problem = try {
            cache.replace(bytes)
            null
        } catch (_: IOException) {
            Problem.NOT_SAVED
        } catch (_: SecurityException) {
            Problem.NOT_SAVED
        }
        return ReadingState(edition, problem = problem)
    }
}
