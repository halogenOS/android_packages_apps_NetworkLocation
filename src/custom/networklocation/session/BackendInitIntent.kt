// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.session

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "BackendInitIntent"

suspend fun Context.readBackendInitIntent(backend: ComponentName): Intent? = withContext(Dispatchers.IO) {
    try {
        BackendConnection.bind(this@readBackendInitIntent, backend).use { connection ->
            val session = connection.awaitBackend()
            connection.call { session.initIntent }?.toActivityIntentOf(backend)
        }
    } catch (failure: BackendSessionFailure) {
        Log.w(TAG, "Reading the init intent of $backend failed", failure)
        null
    }
}

// Only the fields a backend needs to open its own setup activity: no flags, grants, selector or clip data.
private fun Intent.toActivityIntentOf(backend: ComponentName): Intent? =
    component?.takeIf { it.packageName == backend.packageName }?.let { activity ->
        Intent(action).setComponent(activity).also { intent -> extras?.let(intent::putExtras) }
    }
