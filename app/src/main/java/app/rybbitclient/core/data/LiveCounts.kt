package app.rybbitclient.core.data

import app.rybbitclient.core.network.ApiException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** How often the live visitor count refreshes while something is collecting it. */
const val LIVE_POLL_MILLIS = 30_000L

/**
 * Visitors online now, polled while collected. A failed poll emits nothing, so the collector keeps showing
 * the last good count, also across the app being backgrounded and resumed.
 */
fun AnalyticsRepository.liveCounts(siteId: String, pollMillis: Long = LIVE_POLL_MILLIS): Flow<Int> = flow {
    while (true) {
        try {
            emit(liveUserCount(siteId))
        } catch (error: ApiException) {
            // Transient: the next poll tries again.
        }
        delay(pollMillis)
    }
}
