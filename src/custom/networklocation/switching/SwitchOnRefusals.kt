// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.switching

import android.content.ComponentName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SwitchOnRefusals {
    private val refused = MutableStateFlow<Set<ComponentName>>(emptySet())

    val refusedBackends: StateFlow<Set<ComponentName>> = refused.asStateFlow()

    internal fun markRefused(backend: ComponentName) = refused.update { it + backend }

    internal fun clear(backend: ComponentName) = refused.update { it - backend }
}
