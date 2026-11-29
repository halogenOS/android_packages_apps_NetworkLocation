// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation

import android.app.Application
import android.util.AtomicFile
import custom.networklocation.catalog.BackendCatalog
import custom.networklocation.catalog.InstalledBackend
import custom.networklocation.session.BackendAvailability
import custom.networklocation.settings.refreshSummaryOnChange
import custom.networklocation.switching.BackendSwitch
import custom.networklocation.switching.EnabledBackendReconciler
import custom.networklocation.switching.EnabledBackendStore
import custom.networklocation.switching.SwitchOnRefusals
import custom.networklocation.switching.switchedOnBackends
import java.io.File
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val ENABLED_BACKENDS_FILE = "enabled_backends.json"

class NetworkLocationApplication : Application() {
    private val scope = MainScope()
    private val store by lazy { EnabledBackendStore(AtomicFile(File(filesDir, ENABLED_BACKENDS_FILE))) }

    val catalog by lazy { BackendCatalog(this, scope) }
    val switchOnRefusals = SwitchOnRefusals()
    val backendSwitch by lazy { BackendSwitch(this, store, switchOnRefusals, scope) }
    val backendAvailability by lazy { BackendAvailability(catalog.changedPackages, scope) }
    val switchedOnBackends: StateFlow<List<InstalledBackend>> by lazy { switchedOnBackends(catalog, store, scope) }

    override fun onCreate() {
        super.onCreate()
        scope.launch { EnabledBackendReconciler(this@NetworkLocationApplication, backendSwitch).follow(catalog.changedPackages) }
        scope.launch { refreshSummaryOnChange(this@NetworkLocationApplication, switchedOnBackends) }
    }
}
