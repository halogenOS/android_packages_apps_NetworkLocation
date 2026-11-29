// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.switching

import android.content.Context
import android.content.pm.PackageManager.OnPermissionsChangedListener
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

class EnabledBackendReconciler(context: Context, private val backendSwitch: BackendSwitch) {
    private val packageManager = context.packageManager

    suspend fun follow(changedPackages: SharedFlow<String>): Nothing = coroutineScope {
        launch {
            permissionChangeUids().collect { uid ->
                backendSwitch.reconcile(packageManager.getPackagesForUid(uid).orEmpty().toSet())
            }
        }
        changedPackages
            .onSubscription { backendSwitch.reconcileAll() }
            .collect { backendSwitch.reconcile(setOf(it)) }
    }

    private fun permissionChangeUids(): Flow<Int> = callbackFlow {
        val listener = OnPermissionsChangedListener { uid -> trySend(uid) }
        packageManager.addOnPermissionsChangeListener(listener)
        awaitClose { packageManager.removeOnPermissionsChangeListener(listener) }
    }.buffer(Channel.UNLIMITED)
}
