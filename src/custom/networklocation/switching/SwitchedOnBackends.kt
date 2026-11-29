// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.switching

import android.content.ComponentName
import custom.networklocation.catalog.BackendCatalog
import custom.networklocation.catalog.InstalledBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

fun switchedOnBackends(
    catalog: BackendCatalog,
    store: EnabledBackendStore,
    scope: CoroutineScope,
): StateFlow<List<InstalledBackend>> =
    combine(catalog.installedBackends, store.records, ::selectSwitchedOn)
        .stateIn(scope, SharingStarted.Eagerly, selectSwitchedOn(catalog.installedBackends.value, store.records.value))

private fun selectSwitchedOn(
    installed: List<InstalledBackend>,
    records: Map<ComponentName, EnabledBackend>,
): List<InstalledBackend> = installed.filter { backend ->
    records[backend.component]?.let { it.phase == SwitchPhase.ON && backend.identity.matches(it.pin) } == true
}
