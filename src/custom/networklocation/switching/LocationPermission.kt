// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.switching

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import custom.networklocation.catalog.BackendPackage

enum class LocationPermission(val manifestName: String, val isBackground: Boolean) {
    COARSE(ACCESS_COARSE_LOCATION, isBackground = false),
    FINE(ACCESS_FINE_LOCATION, isBackground = false),
    BACKGROUND(ACCESS_BACKGROUND_LOCATION, isBackground = true),
    ;

    companion object {
        fun fromManifestName(name: String) = entries.firstOrNull { it.manifestName == name }
    }
}

internal val BackendPackage.requestedLocationPermissions
    get() = LocationPermission.entries.filter { it.manifestName in requestedPermissions }.toSet()

internal val BackendPackage.grantedLocationPermissions
    get() = LocationPermission.entries.filter { it.manifestName in grantedPermissions }.toSet()
