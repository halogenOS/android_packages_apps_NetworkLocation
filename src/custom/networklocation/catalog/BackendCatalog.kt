// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.catalog

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.icu.text.Collator
import custom.networklocation.BackendProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.stateIn

class BackendCatalog(context: Context, scope: CoroutineScope) {
    private val packageManager = context.packageManager
    private val packageChanges = MutableSharedFlow<String>(extraBufferCapacity = Channel.UNLIMITED)

    init {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                intent.data?.schemeSpecificPart?.let(packageChanges::tryEmit)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    }

    val changedPackages: SharedFlow<String> = packageChanges.asSharedFlow()

    val installedBackends: StateFlow<List<InstalledBackend>> =
        channelFlow {
            changedPackages
                .onSubscription { send(queryInstalledBackends()) }
                .collect { send(queryInstalledBackends()) }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.Eagerly, queryInstalledBackends())

    private fun queryInstalledBackends(): List<InstalledBackend> = packageManager
        .queryIntentServices(
            Intent(BackendProtocol.ACTION_LOCATION_BACKEND),
            PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
        )
        .mapNotNull { readBackend(it.serviceInfo) }
        .sortedWith(
            compareBy<InstalledBackend, String>(Collator.getInstance()) { it.label.toString() }
                .thenBy { it.component.flattenToString() },
        )

    private fun readBackend(service: ServiceInfo): InstalledBackend? {
        val backendPackage = packageManager.readBackendPackage(service.packageName) ?: return null
        return InstalledBackend(
            component = service.componentName,
            identity = backendPackage.identity,
            label = service.loadLabel(packageManager),
            summary = service.metaData?.getString(BackendProtocol.META_DATA_BACKEND_SUMMARY),
            dataKinds = DataKind.entries
                .filter { backendPackage.requestedPermissions.containsAll(it.requiredPermissions) }
                .toSet(),
            service = service,
        )
    }
}
