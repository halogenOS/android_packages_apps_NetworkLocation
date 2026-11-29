// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.session

import android.location.Location
import android.location.LocationManager
import android.location.LocationResult
import android.os.SystemClock
import custom.networklocation.merge.BackendFix
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds

internal fun Location.toBackendFix(): BackendFix {
    val checked = Location(this).apply {
        provider = LocationManager.NETWORK_PROVIDER
        isMock = false
        if (elapsedRealtimeNanos == 0L) elapsedRealtimeNanos = elapsedRealtimeNanosAt(time)
    }
    LocationResult.wrap(checked).validate()
    return BackendFix(
        latitude = checked.latitude,
        longitude = checked.longitude,
        accuracyMeters = checked.accuracy,
        elapsedRealtime = checked.elapsedRealtimeNanos.nanoseconds,
        time = Instant.ofEpochMilli(checked.time),
    )
}

private fun elapsedRealtimeNanosAt(wallClockMillis: Long): Long =
    SystemClock.elapsedRealtimeNanos() - (System.currentTimeMillis() - wallClockMillis).milliseconds.inWholeNanoseconds
