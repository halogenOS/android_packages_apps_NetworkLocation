// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.session

import android.content.ComponentName
import android.content.Context
import android.location.Location
import android.location.LocationResult.BadLocationException
import android.util.Log
import custom.networklocation.merge.BackendFix
import kotlin.math.pow
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.microg.nlp.api.LocationBackend
import org.microg.nlp.api.LocationCallback

private const val TAG = "BackendSession"

private val FIRST_RETRY_PAUSE = 1.seconds

internal class BackendSession(
    private val context: Context,
    private val backend: ComponentName,
    private val updateInterval: StateFlow<Duration>,
    private val availability: BackendAvailability,
    private val reportFix: (BackendFix) -> Unit,
) {
    suspend fun run() {
        var failedTries = 0
        while (true) {
            val failure = try {
                BackendConnection.bind(context, backend).use { connection ->
                    pollConnected(connection, onConnected = { failedTries = 0 })
                }
            } catch (failure: BackendSessionFailure) {
                failure
            }
            currentCoroutineContext().ensureActive()
            failedTries++
            Log.w(TAG, "Session of $backend ended, try $failedTries", failure)
            if (!failure.endCause.isTemporary) {
                availability.markUnavailable(backend)
                return
            }
            delay(retryPause(failedTries))
        }
    }

    private suspend fun pollConnected(connection: BackendConnection, onConnected: () -> Unit): Nothing =
        coroutineScope {
            val session = connection.awaitBackend()
            onConnected()
            availability.markAvailable(backend)
            launch { connection.awaitEnd() }
            try {
                connection.call { session.open(fixCallback) }
                updateInterval.collectLatest { interval ->
                    while (true) {
                        connection.call { session.update() }?.let(::publish)
                        delay(interval)
                    }
                }
                awaitCancellation()
            } finally {
                if (connection.isConnected) closeSession(connection, session)
            }
        }

    private fun closeSession(connection: BackendConnection, session: LocationBackend) {
        try {
            connection.call { session.close() }
        } catch (failure: BackendSessionFailure) {
            Log.w(TAG, "Closing the session of $backend failed", failure)
        }
    }

    private val fixCallback = object : LocationCallback.Stub() {
        override fun report(location: Location?) {
            location?.let(::publish)
        }
    }

    private fun publish(location: Location) {
        val fix = try {
            location.toBackendFix()
        } catch (rejected: BadLocationException) {
            Log.w(TAG, "Dropped a fix of $backend: ${rejected.message}")
            return
        }
        reportFix(fix)
    }

    private fun retryPause(failedTries: Int): Duration {
        val longest = (FIRST_RETRY_PAUSE * 2.0.pow(failedTries - 1))
            .coerceAtMost(maxOf(updateInterval.value, FIRST_RETRY_PAUSE))
        return Random.nextLong(longest.inWholeMilliseconds / 2, longest.inWholeMilliseconds + 1).milliseconds
    }
}
