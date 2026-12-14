package com.aureliuswu.news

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
