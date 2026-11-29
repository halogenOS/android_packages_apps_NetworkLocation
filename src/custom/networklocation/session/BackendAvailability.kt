// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.session

import android.content.ComponentName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BackendAvailability(changedPackages: Flow<String>, scope: CoroutineScope) {
    private val unavailable = MutableStateFlow<Set<ComponentName>>(emptySet())

    val unavailableBackends: StateFlow<Set<ComponentName>> = unavailable.asStateFlow()

    init {
        scope.launch { changedPackages.collect(::forget) }
    }

    internal fun markUnavailable(backend: ComponentName) = unavailable.update { it + backend }

    internal fun markAvailable(backend: ComponentName) = unavailable.update { it - backend }

    private fun forget(packageName: String) = unavailable.update { backends ->
        backends.filterNot { it.packageName == packageName }.toSet()
    }
}
