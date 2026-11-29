// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.settings

import android.content.Context
import android.icu.text.ListFormatter
import android.location.SettingInjectorService
import custom.networklocation.NetworkLocationApplication
import custom.networklocation.R
import custom.networklocation.catalog.InstalledBackend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map

private const val TAG = "NetworkLocationSettingInjector"

class NetworkLocationSettingInjector : SettingInjectorService(TAG) {
    override fun onGetSummary() = networkLocationSummary((application as NetworkLocationApplication).switchedOnBackends.value)

    override fun onGetEnabled() = true
}

internal suspend fun refreshSummaryOnChange(context: Context, switchedOnBackends: Flow<List<InstalledBackend>>) =
    switchedOnBackends
        .map(context::networkLocationSummary)
        .distinctUntilChanged()
        .drop(1)
        .collect { SettingInjectorService.refreshSettings(context) }

private fun Context.networkLocationSummary(switchedOnBackends: List<InstalledBackend>): String =
    if (switchedOnBackends.isEmpty()) {
        getString(R.string.network_location_summary_off)
    } else {
        ListFormatter.getInstance().format(switchedOnBackends.map { it.label })
    }
