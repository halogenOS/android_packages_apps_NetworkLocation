// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.merge

import kotlin.time.Duration.Companion.seconds

// SWITCH_ON_FRESHNESS_CLIFF_MS of LocationFuser.LocationComparator in UnifiedNlp
// 38a857f034d688fe19bcf41030d31478d90668a0, service/src/main/kotlin/org/microg/nlp/service/LocationFuser.kt
private val FRESHNESS_STEP = 30.seconds

fun preferredFix(first: BackendFix, second: BackendFix): BackendFix {
    val secondNewerBy = second.elapsedRealtime - first.elapsedRealtime
    return when {
        secondNewerBy > FRESHNESS_STEP -> second
        -secondNewerBy > FRESHNESS_STEP -> first
        second.accuracyMeters < first.accuracyMeters -> second
        else -> first
    }
}
