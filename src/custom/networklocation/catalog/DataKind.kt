// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.catalog

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.ACCESS_WIFI_STATE

enum class DataKind(val requiredPermissions: Set<String>) {
    WIFI_NETWORKS(setOf(ACCESS_WIFI_STATE, ACCESS_FINE_LOCATION)),
    MOBILE_NETWORK_CELLS(setOf(ACCESS_FINE_LOCATION)),
    GPS_POSITIONS(setOf(ACCESS_FINE_LOCATION)),
}
