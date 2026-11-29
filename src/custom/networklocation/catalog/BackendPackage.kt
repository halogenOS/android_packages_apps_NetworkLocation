// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.catalog

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import java.time.Instant

class BackendPackage internal constructor(
    val identity: PackageIdentity,
    val requestedPermissions: Set<String>,
    val grantedPermissions: Set<String>,
)

fun PackageManager.readBackendPackage(packageName: String): BackendPackage? {
    val packageInfo = try {
        getPackageInfo(
            packageName,
            PackageManager.PackageInfoFlags.of(
                (PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES or
                    PackageManager.MATCH_DISABLED_COMPONENTS).toLong(),
            ),
        )
    } catch (notInstalled: NameNotFoundException) {
        return null
    }
    val signingInfo = packageInfo.signingInfo ?: return null
    val requestFlags = packageInfo.requestFlagsByPermission()
    return BackendPackage(
        identity = readPackageIdentity(signingInfo, Instant.ofEpochMilli(packageInfo.firstInstallTime)),
        requestedPermissions = requestFlags.keys,
        grantedPermissions = requestFlags.filterValues { it and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }.keys,
    )
}

private fun PackageInfo.requestFlagsByPermission(): Map<String, Int> =
    requestedPermissions.orEmpty().zip(requestedPermissionsFlags?.asList().orEmpty()).toMap()
