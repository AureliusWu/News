package com.aureliuswu.news

import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NewsRepositoryTest {
    @get:Rule val temporary = TemporaryFolder()
    private val clock = Clock.fixed(reference, ZoneOffset.UTC)

    private fun repository(feed: () -> ByteArray) =
        NewsRepository(EditionCache(temporary.root), feed, clock)

    @Test fun successfulResponseSurvivesAColdStartWithoutNetwork() {
        val state = repository { fixture().toByteArray() }.refresh(ReadingState())
        assertFalse(state.fromDisk)
        assertNull(state.problem)
        val offline = repository { throw IOException("no connection") }
        val cached = offline.cached()
        assertTrue(cached.fromDisk)
        assertEquals(state.edition, cached.edition)
        val refreshed = offline.refresh(cached)
        assertEquals(Problem.OFFLINE, refreshed.problem)
        assertEquals(state.edition, refreshed.edition)
        assertTrue(refreshed.fromDisk)
        assertFalse(refreshed.refreshing)
    }

    @Test fun invalidEmptyOrOlderResponsesCannotReplaceGoodData() {
        repository { fixture().toByteArray() }.refresh(ReadingState())
        val inputs = listOf(
            "not json" to Problem.INVALID,
            fixture(articles = "", count = 0) to Problem.EMPTY,
            fixture(reference.minusSeconds(60)) to Problem.OLDER,
        )
        for ((body, reason) in inputs) {
            val repo = repository { body.toByteArray() }
            val before = repo.cached()
            assertNotNull(before.edition)
            val after = repo.refresh(before)
            assertEquals(reason, after.problem)
            assertEquals(before.edition, after.edition)
            assertEquals(before, repo.cached())
        }
    }

    @Test fun identicalResponseDoesNotRewriteDiskButSameTimeAndSizeIsNotEnough() {
        val original = fixture().toByteArray()
        val repo = repository { original }
        val live = repo.refresh(ReadingState())
        val file = File(temporary.root, "news-v1.json")
        assertTrue(file.setLastModified(1_600_000_000_000L))
        val marker = file.lastModified()
        val unchanged = repo.refresh(repo.cached())
        assertNull(unchanged.problem)
        assertFalse(unchanged.fromDisk)
        assertEquals(live.edition, unchanged.edition)
        assertEquals(marker, file.lastModified())

        val revised = fixture().replace("世界 AI 报道", "世界 AI 快讯").toByteArray()
        assertEquals(original.size, revised.size)
        val updated = repository { revised }.refresh(unchanged)
        assertNull(updated.problem)
        assertTrue(revised.contentEquals(file.readBytes()))
        assertEquals("世界 AI 快讯", repo.cached().edition?.articles?.first()?.title)
    }

    @Test fun cacheComparisonChecksTheTailOfMultiBlockResponses() {
        // Serve the same edition twice, with only the final byte of a long
        // unconsumed metadata value changed. Compare raw data, not decoded fields.
        val prefix = "a".repeat(48 * 1024 + 12)
        val first = fixture().replace("accepted", prefix + "b").toByteArray()
        val next = fixture().replace("accepted", prefix + "c").toByteArray()
        assertEquals(first.size, next.size)
        assertTrue(first.size > 48 * 1024)
        val original = repository { first }.refresh(ReadingState())
        assertNull(original.problem)
        val revised = repository { next }.refresh(original)
        assertNull(revised.problem)
        assertEquals(original.edition, revised.edition)
        assertTrue(EditionCache(temporary.root).read().contentEquals(next))
    }

    @Test fun slowResponseCannotRollBackANewerEditionSavedByAnotherReader() {
        val initial = repository { fixture(reference.minusSeconds(120)).toByteArray() }
            .refresh(ReadingState())
        val slow = repository {
            // The other reader completes after the first request started, before its response.
            repository { fixture().toByteArray() }.refresh(initial)
            fixture(reference.minusSeconds(60)).toByteArray()
        }
        val result = slow.refresh(initial.copy(refreshing = true))
        val cold = repository { throw IOException() }
        val restarted = cold.refresh(cold.cached())
        assertEquals(reference, restarted.edition?.generatedAt)
        assertEquals(Problem.OFFLINE, restarted.problem)
        assertEquals(Problem.OLDER, result.problem)
        assertEquals(restarted.edition, result.edition)
        assertTrue(result.fromDisk)
        assertFalse(result.refreshing)
    }

    @Test fun failedRefreshUsesTheNewestUsableEditionOnDiskOrInMemory() {
        val initial = repository { fixture(reference.minusSeconds(120)).toByteArray() }
            .refresh(ReadingState())
        val current = repository { fixture().toByteArray() }.refresh(initial)
        val offline = repository { throw IOException() }.refresh(initial)
        assertTrue(offline.fromDisk)
        assertEquals(current.edition, offline.edition)
        assertEquals(Problem.OFFLINE, offline.problem)
        val invalid = repository { "broken".toByteArray() }.refresh(ReadingState())
        assertEquals(current.edition, invalid.edition)
        assertTrue(invalid.fromDisk)
        assertEquals(Problem.INVALID, invalid.problem)

        // A failed save may leave the latest live edition only in memory.
        EditionCache(temporary.root).replace(fixture(reference.minusSeconds(60)).toByteArray())
        val retained = repository { throw IOException() }.refresh(current)
        assertEquals(current.edition, retained.edition)
        assertFalse(retained.fromDisk)
    }

    @Test fun corruptOrExpiredDiskDataDoesNotPreventRecovery() {
        val cache = EditionCache(temporary.root)
        val repo = repository { fixture().toByteArray() }
        cache.replace("broken".toByteArray())
        assertNull(repo.cached().edition)
        cache.replace(fixture(reference.minusSeconds(72 * 3600 + 1)).toByteArray())
        assertEquals(Problem.EXPIRED, repo.cached().problem)
        val updated = repo.refresh(repo.cached())
        assertEquals(reference, updated.edition?.generatedAt)
        assertEquals(updated.edition, repo.cached().edition)
    }

    @Test fun storageFailureDoesNotSuppressLiveReading() {
        val unwritable = EditionCache(temporary.newFile("not-a-directory"))
        val repo = NewsRepository(unwritable, { fixture().toByteArray() }, clock)
        val result = repo.refresh(repo.cached())
        assertEquals(Problem.NOT_SAVED, result.problem)
        assertNotNull(result.edition)
    }

    @Test fun noCacheOfflineAndExpirationOfAnOpenScreenAreExplicit() {
        val offline = repository { throw IOException() }
        val state = offline.refresh(offline.cached())
        assertNull(state.edition)
        assertEquals(Problem.OFFLINE, state.problem)
        val loaded = repository { fixture().toByteArray() }.refresh(ReadingState())
        val expired = loaded.at(reference.plusSeconds(72 * 3600 + 1))
        assertNull(expired.edition)
        assertEquals(Problem.EXPIRED, expired.problem)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun viewModelSerializesRepeatedRefreshAndAllowsRetry() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            var calls = 0
            val vm = ReaderViewModel(repository {
                calls++
                if (calls == 1) throw IOException()
                fixture().toByteArray()
            }, dispatcher)
            assertTrue(vm.state.value.refreshing)
            vm.refresh()
            advanceUntilIdle()
            assertEquals(1, calls)
            assertEquals(Problem.OFFLINE, vm.state.value.problem)
            vm.refresh()
            vm.refresh()
            advanceUntilIdle()
            assertEquals(2, calls)
            assertNull(vm.state.value.problem)
            assertEquals(2, vm.state.value.edition?.articles?.size)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
