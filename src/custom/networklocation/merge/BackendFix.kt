// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.merge

import java.time.Instant
import kotlin.time.Duration

data class BackendFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val elapsedRealtime: Duration,
    val time: Instant,
)
