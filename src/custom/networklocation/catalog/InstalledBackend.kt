// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.catalog

import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Drawable

class InstalledBackend internal constructor(
    val component: ComponentName,
    val identity: PackageIdentity,
    val label: CharSequence,
    val summary: String?,
    val dataKinds: Set<DataKind>,
    private val service: ServiceInfo,
) {
    fun loadIcon(packageManager: PackageManager): Drawable = service.loadIcon(packageManager)
}
