// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.switching

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import custom.networklocation.catalog.InstalledBackend
import custom.networklocation.catalog.PackageIdentity
import custom.networklocation.catalog.readBackendPackage
import custom.networklocation.session.readBackendInitIntent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SwitchOnResult {
    data class SwitchedOn(val setupIntent: Intent?) : SwitchOnResult
    sealed interface SwitchOnFailure : SwitchOnResult
    data object Refused : SwitchOnFailure
    data object PackageChanged : SwitchOnFailure
}

class BackendSwitch(
    private val context: Context,
    private val store: EnabledBackendStore,
    private val refusals: SwitchOnRefusals,
    scope: CoroutineScope,
) {
    private val packageManager = context.packageManager
    private val user = Process.myUserHandle()
    private val switching = Mutex()
    private val interruptedSwitchOnsFinished = scope.launch(Dispatchers.IO) { finishInterruptedSwitchOns() }

    suspend fun switchOn(backend: InstalledBackend): SwitchOnResult {
        val failure = locked { switchOnLocked(backend) }
        if (failure == SwitchOnResult.Refused) refusals.markRefused(backend.component) else refusals.clear(backend.component)
        return failure ?: SwitchOnResult.SwitchedOn(context.readBackendInitIntent(backend.component))
    }

    suspend fun switchOff(component: ComponentName) {
        refusals.clear(component)
        locked { store.records.value[component]?.let(::switchOffLocked) }
    }

    suspend fun reconcile(packageNames: Set<String>) {
        locked { packageNames.forEach(::reconcileLocked) }
    }

    suspend fun reconcileAll() {
        locked { store.records.value.keys.map { it.packageName }.toSet().forEach(::reconcileLocked) }
    }

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) {
        interruptedSwitchOnsFinished.join()
        switching.withLock { block() }
    }

    private fun finishInterruptedSwitchOns() {
        store.records.value.values.filter { it.phase == SwitchPhase.SWITCHING_ON }.forEach(::switchOffLocked)
    }

    private fun switchOnLocked(backend: InstalledBackend): SwitchOnResult.SwitchOnFailure? {
        val packageName = backend.component.packageName
        val before = packageManager.readBackendPackage(packageName)
            ?.takeIf { it.identity.matches(backend.identity.pin) }
            ?: return SwitchOnResult.PackageChanged
        val switchedOn = switchedOnRecordsOf(packageName, before.identity)
        val requested = before.requestedLocationPermissions
        val addsExemption = addsBackgroundExemption(packageName, requested)
        val record = EnabledBackend(
            component = backend.component,
            pin = before.identity.pin,
            phase = SwitchPhase.SWITCHING_ON,
            granting = requested,
            heldBefore = before.grantedLocationPermissions - switchedOn.grantedBySwitch(),
            pendingGrant = emptySet(),
            addedBackgroundExemption = addsExemption || switchedOn.any { it.addedBackgroundExemption },
        )
        store.put(listOf(record))
        if (addsExemption) packageManager.exemptBackgroundLocation(packageName)
        grant(packageName, requested)
        val after = packageManager.readBackendPackage(packageName)
        return when {
            after == null || !after.identity.matches(record.pin) -> {
                release(packageName, after?.identity, listOf(record))
                SwitchOnResult.PackageChanged
            }
            after.grantedLocationPermissions.containsAll(requested) -> {
                store.put(listOf(record.copy(phase = SwitchPhase.ON)))
                null
            }
            else -> {
                // The permission service skips a grant of a permission fixed by device policy or the system, or of a
                // restricted permission the package is not exempt from.
                release(packageName, after.identity, listOf(record))
                SwitchOnResult.Refused
            }
        }
    }

    private fun switchOffLocked(record: EnabledBackend) {
        val packageName = record.component.packageName
        val backendPackage = packageManager.readBackendPackage(packageName)
        if (backendPackage?.identity?.matches(record.pin) == true) {
            release(packageName, backendPackage.identity, listOf(record))
        } else {
            store.remove(listOf(record.component))
        }
    }

    private fun reconcileLocked(packageName: String) {
        val backendPackage = packageManager.readBackendPackage(packageName)
        val identity = backendPackage?.identity
        store.remove(
            store.records.value.values
                .filter { it.component.packageName == packageName && identity?.matches(it.pin) != true }
                .map { it.component },
        )
        val current = switchedOnRecordsOf(packageName, identity)
        if (backendPackage == null || current.isEmpty()) return
        val requested = backendPackage.requestedLocationPermissions
        val granted = backendPackage.grantedLocationPermissions
        val stillRequested = current.map {
            it.copy(granting = it.granting intersect requested, pendingGrant = it.pendingGrant intersect requested)
        }
        store.put(stillRequested)
        if (!granted.containsAll(stillRequested.granting())) return release(packageName, identity, stillRequested)
        val newlyRequested = requested - stillRequested.granting()
        if (newlyRequested.isEmpty()) return
        val alreadyHeld = (newlyRequested - stillRequested.pendingGrant()) intersect granted
        val toGrant = newlyRequested - alreadyHeld
        val addsExemption = addsBackgroundExemption(packageName, toGrant)
        val withPendingGrant = stillRequested.map {
            it.copy(
                granting = it.granting + alreadyHeld,
                heldBefore = it.heldBefore + alreadyHeld,
                pendingGrant = toGrant,
                addedBackgroundExemption = it.addedBackgroundExemption || addsExemption,
            )
        }
        store.put(withPendingGrant)
        if (addsExemption) packageManager.exemptBackgroundLocation(packageName)
        grant(packageName, toGrant)
        val nowGranted = packageManager.readBackendPackage(packageName)?.grantedLocationPermissions.orEmpty()
        if (nowGranted.containsAll(toGrant)) {
            store.put(withPendingGrant.map { it.copy(granting = it.granting + it.pendingGrant, pendingGrant = emptySet()) })
        } else {
            release(packageName, identity, withPendingGrant)
        }
    }

    private fun release(packageName: String, identity: PackageIdentity?, records: List<EnabledBackend>) {
        val released = records.map { it.component }
        val remaining = switchedOnRecordsOf(packageName, identity).filter { it.component !in released }
        revoke(packageName, records.grantedBySwitch() - remaining.granting())
        if (records.any { it.addedBackgroundExemption } && remaining.none { it.addedBackgroundExemption }) {
            packageManager.withdrawBackgroundLocationExemption(packageName)
        }
        store.remove(released)
    }

    private fun switchedOnRecordsOf(packageName: String, identity: PackageIdentity?) =
        store.records.value.values.filter {
            it.phase == SwitchPhase.ON && it.component.packageName == packageName && identity?.matches(it.pin) == true
        }

    private fun addsBackgroundExemption(packageName: String, permissions: Set<LocationPermission>) =
        LocationPermission.BACKGROUND in permissions && !packageManager.isBackgroundLocationExempt(packageName)

    private fun grant(packageName: String, permissions: Set<LocationPermission>) {
        val (background, foreground) = permissions.partition { it.isBackground }
        foreground.forEach { packageManager.grantRuntimePermission(packageName, it.manifestName, user) }
        val foregroundGranted = packageManager.readBackendPackage(packageName)
            ?.grantedLocationPermissions.orEmpty().any { !it.isBackground }
        if (foregroundGranted) background.forEach { packageManager.grantRuntimePermission(packageName, it.manifestName, user) }
    }

    private fun revoke(packageName: String, permissions: Set<LocationPermission>) {
        val (background, foreground) = permissions.partition { it.isBackground }
        (background + foreground).forEach { packageManager.revokeRuntimePermission(packageName, it.manifestName, user) }
    }
}

private fun List<EnabledBackend>.granting() = flatMap { it.granting }.toSet()

private fun List<EnabledBackend>.pendingGrant() = flatMap { it.pendingGrant }.toSet()

private fun List<EnabledBackend>.grantedBySwitch() = flatMap { it.grantedBySwitch }.toSet()
