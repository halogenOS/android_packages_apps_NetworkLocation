// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.switching

import android.content.pm.PackageManager
import android.content.pm.PackageManager.FLAG_PERMISSION_WHITELIST_INSTALLER
import android.content.pm.PackageManager.FLAG_PERMISSION_WHITELIST_SYSTEM
import android.content.pm.PackageManager.FLAG_PERMISSION_WHITELIST_UPGRADE
import android.util.Log

private const val TAG = "BackgroundLocationExemption"

// Background location is hard restricted: a grant does nothing unless one of these allowlists exempts the package.
private const val ANY_EXEMPTION =
    FLAG_PERMISSION_WHITELIST_SYSTEM or FLAG_PERMISSION_WHITELIST_INSTALLER or FLAG_PERMISSION_WHITELIST_UPGRADE

internal fun PackageManager.isBackgroundLocationExempt(packageName: String) =
    LocationPermission.BACKGROUND.manifestName in getWhitelistedRestrictedPermissions(packageName, ANY_EXEMPTION)

internal fun PackageManager.exemptBackgroundLocation(packageName: String) {
    val added = addWhitelistedRestrictedPermission(
        packageName,
        LocationPermission.BACKGROUND.manifestName,
        FLAG_PERMISSION_WHITELIST_SYSTEM,
    )
    if (!added) Log.w(TAG, "Allowlisting background location of $packageName changed nothing")
}

internal fun PackageManager.withdrawBackgroundLocationExemption(packageName: String) {
    val removed = removeWhitelistedRestrictedPermission(
        packageName,
        LocationPermission.BACKGROUND.manifestName,
        FLAG_PERMISSION_WHITELIST_SYSTEM,
    )
    if (!removed) Log.w(TAG, "Removing the background location allowlisting of $packageName changed nothing")
}
