// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.provider

import android.app.Service
import android.content.Intent
import android.os.IBinder
import custom.networklocation.NetworkLocationApplication
import custom.networklocation.session.BackendSessions
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class NetworkLocationService : Service() {
    private val scope = MainScope()
    private lateinit var provider: BackendLocationProvider

    override fun onCreate() {
        super.onCreate()
        val app = application as NetworkLocationApplication
        val switchedOnBackends = app.switchedOnBackends.map { backends -> backends.map { it.component } }
        provider = BackendLocationProvider(this)
        provider.isAllowed = app.switchedOnBackends.value.isNotEmpty()
        val sessions = BackendSessions(this, scope, app.backendAvailability, app.catalog.changedPackages)
        scope.launch { provider.reportBestFixes(switchedOnBackends, sessions) }
    }

    override fun onBind(intent: Intent): IBinder? = provider.binder

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
