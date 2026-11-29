// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.icu.text.ListFormatter
import android.os.Bundle
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.FooterPreference
import custom.networklocation.NetworkLocationApplication
import custom.networklocation.R
import custom.networklocation.catalog.DataKind
import custom.networklocation.catalog.InstalledBackend
import custom.networklocation.switching.SwitchOnResult
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val TAG = "BackendsFragment"

private data class BackendRow(
    val backend: InstalledBackend,
    val isSwitchedOn: Boolean,
    val isUnavailable: Boolean,
    val isSwitchOnRefused: Boolean,
)

class BackendsFragment : PreferenceFragmentCompat() {
    private val app get() = requireActivity().application as NetworkLocationApplication

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    app.catalog.installedBackends,
                    app.switchedOnBackends,
                    app.backendAvailability.unavailableBackends,
                    app.switchOnRefusals.refusedBackends,
                ) { installed, switchedOn, unavailable, refused ->
                    val switchedOnComponents = switchedOn.map { it.component }.toSet()
                    installed.map { backend ->
                        val isSwitchedOn = backend.component in switchedOnComponents
                        BackendRow(
                            backend = backend,
                            isSwitchedOn = isSwitchedOn,
                            isUnavailable = isSwitchedOn && backend.component in unavailable,
                            isSwitchOnRefused = backend.component in refused,
                        )
                    }
                }.collect(::showBackends)
            }
        }
    }

    private fun showBackends(rows: List<BackendRow>) {
        val context = preferenceManager.context
        preferenceScreen.removeAll()
        if (rows.isEmpty()) {
            preferenceScreen.addPreference(Preference(context).apply {
                setSummary(R.string.backends_none_installed)
                isSelectable = false
            })
        }
        rows.forEach { row ->
            preferenceScreen.addPreference(SwitchPreferenceCompat(context).apply {
                key = row.backend.component.flattenToString()
                icon = row.backend.loadIcon(context.packageManager)
                title = row.backend.label
                summary = listOfNotNull(
                    row.backend.summary,
                    readsLine(row.backend.dataKinds),
                    getString(R.string.backend_unavailable).takeIf { row.isUnavailable },
                    getString(R.string.backend_switch_refused).takeIf { row.isSwitchOnRefused },
                ).joinToString("\n")
                isChecked = row.isSwitchedOn
                setOnPreferenceChangeListener { _, switchOn ->
                    lifecycleScope.launch {
                        if (switchOn == true) switchOn(row.backend) else app.backendSwitch.switchOff(row.backend.component)
                    }
                    false
                }
            })
        }
        preferenceScreen.addPreference(FooterPreference(context).apply { setTitle(R.string.backends_footer) })
    }

    private suspend fun switchOn(backend: InstalledBackend) {
        when (val result = app.backendSwitch.switchOn(backend)) {
            is SwitchOnResult.SwitchedOn -> result.setupIntent?.let(::startBackendSetup)
            is SwitchOnResult.SwitchOnFailure -> Unit
        }
    }

    private fun startBackendSetup(intent: Intent) {
        try {
            startActivity(intent)
        } catch (notStarted: ActivityNotFoundException) {
            Log.w(TAG, "Backend setup activity not found", notStarted)
        } catch (notStarted: SecurityException) {
            Log.w(TAG, "Backend setup activity not startable", notStarted)
        }
    }

    private fun readsLine(dataKinds: Set<DataKind>): String? = dataKinds
        .takeIf { it.isNotEmpty() }
        ?.let { kinds -> getString(R.string.backend_reads, ListFormatter.getInstance().format(kinds.map { getString(it.labelRes) })) }
}

@get:StringRes
private val DataKind.labelRes: Int
    get() = when (this) {
        DataKind.WIFI_NETWORKS -> R.string.backend_data_wifi
        DataKind.MOBILE_NETWORK_CELLS -> R.string.backend_data_mobile_network
        DataKind.GPS_POSITIONS -> R.string.backend_data_gps
    }
