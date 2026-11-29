// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.provider

import android.content.ComponentName
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.provider.LocationProviderBase
import android.location.provider.ProviderProperties
import android.location.provider.ProviderRequest
import android.os.Bundle
import custom.networklocation.merge.BackendFix
import custom.networklocation.session.BackendSessions
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val TAG = "BackendLocationProvider"

private val PROPERTIES = ProviderProperties.Builder()
    .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
    .setAccuracy(ProviderProperties.ACCURACY_COARSE)
    .build()

internal class BackendLocationProvider(context: Context) : LocationProviderBase(context, TAG, PROPERTIES) {
    private val request = MutableStateFlow(ProviderRequest.EMPTY_REQUEST)

    override fun onSetRequest(request: ProviderRequest) {
        this.request.value = request
    }

    override fun onFlush(callback: OnFlushCompleteCallback) = callback.onFlushComplete()

    override fun onSendExtraCommand(command: String, extras: Bundle?) = Unit

    suspend fun reportBestFixes(switchedOnBackends: Flow<List<ComponentName>>, sessions: BackendSessions) =
        coroutineScope {
            launch { switchedOnBackends.collect { isAllowed = it.isNotEmpty() } }
            launch { request.collect { sessions.requestInterval(it.intervalMillis.milliseconds) } }
            launch { sessions.bestFixes.collect { reportLocation(it.toNetworkLocation()) } }
            combine(request, switchedOnBackends) { request, backends -> if (request.isActive) backends else emptyList() }
                .distinctUntilChanged()
                .collect(sessions::runOnly)
        }
}

private fun BackendFix.toNetworkLocation() = Location(LocationManager.NETWORK_PROVIDER).also {
    it.latitude = latitude
    it.longitude = longitude
    it.accuracy = accuracyMeters
    it.elapsedRealtimeNanos = elapsedRealtime.inWholeNanoseconds
    it.time = time.toEpochMilli()
}
