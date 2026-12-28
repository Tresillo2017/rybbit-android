package app.rybbitclient.core.data

import app.rybbitclient.feature.overview.FakeOverviewAnalytics
import app.rybbitclient.core.network.Server
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveCountsTest {

    @Test
    fun `polls every 30 seconds and stops when collection stops`() = runTest {
        val analytics = FakeOverviewAnalytics()
        val job = launch { analytics.liveCounts("1").toList(mutableListOf()) }

        runCurrent()
        advanceTimeBy(29_999)
        val beforeInterval = analytics.liveCalls
        advanceTimeBy(2)
        job.cancel()
        advanceTimeBy(120_000)

        assertEquals(1, beforeInterval)
        assertEquals(2, analytics.liveCalls)
    }

    @Test
    fun `a failed poll emits nothing`() = runTest {
        var fail = true
        val analytics = FakeOverviewAnalytics().apply {
            liveHandler = { if (fail) throw serverError() else 42 }
        }
        val counts = mutableListOf<Int>()
        val job = launch { analytics.liveCounts("1").toList(counts) }

        runCurrent()
        fail = false
        advanceTimeBy(30_001)
        fail = true
        advanceTimeBy(30_000)
        job.cancel()

        assertEquals(listOf(42), counts)
    }

    private fun serverError() = Server(status = 500, code = null, serverMessage = null, resolution = null)
}
