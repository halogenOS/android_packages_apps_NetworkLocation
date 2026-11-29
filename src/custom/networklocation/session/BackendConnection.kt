// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.session

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import custom.networklocation.BackendProtocol
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.microg.nlp.api.LocationBackend

private const val TAG = "BackendConnection"

private val BACKEND_BIND_FLAGS: Context.BindServiceFlags = Context.BindServiceFlags.of(
    Context.BIND_AUTO_CREATE.toLong() or Context.BIND_FOREGROUND_SERVICE.toLong() or
        Context.BIND_INCLUDE_FOREGROUND_LOCATION_CAPABILITY,
)

internal enum class SessionEndCause(val isTemporary: Boolean) {
    PROCESS_DIED(isTemporary = true),
    BINDING_DIED(isTemporary = true),
    BIND_REFUSED(isTemporary = false),
    NULL_BINDING(isTemporary = false),
    PERMISSION_REFUSED(isTemporary = false),
    CALL_FAILED(isTemporary = false),
}

internal class BackendSessionFailure(val backend: ComponentName, val endCause: SessionEndCause, cause: Throwable?) :
    Exception("$backend: $endCause", cause)

private sealed interface ConnectionState {
    data object Connecting : ConnectionState
    sealed interface Settled : ConnectionState
    data class Connected(val backend: LocationBackend) : Settled
    data class Ended(val endCause: SessionEndCause) : Settled
}

internal class BackendConnection private constructor(
    private val context: Context,
    val component: ComponentName,
) : ServiceConnection, AutoCloseable {
    private val state = MutableStateFlow<ConnectionState>(ConnectionState.Connecting)

    val isConnected get() = state.value is ConnectionState.Connected

    suspend fun awaitBackend(): LocationBackend =
        when (val settled = state.filterIsInstance<ConnectionState.Settled>().first()) {
            is ConnectionState.Connected -> settled.backend
            is ConnectionState.Ended -> throw BackendSessionFailure(component, settled.endCause, cause = null)
        }

    suspend fun awaitEnd(): Nothing =
        throw BackendSessionFailure(component, state.filterIsInstance<ConnectionState.Ended>().first().endCause, cause = null)

    inline fun <T> call(block: () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (died: DeadObjectException) {
        throw BackendSessionFailure(component, SessionEndCause.PROCESS_DIED, died)
    } catch (refused: SecurityException) {
        throw BackendSessionFailure(component, SessionEndCause.PERMISSION_REFUSED, refused)
    } catch (failed: RemoteException) {
        throw BackendSessionFailure(component, SessionEndCause.CALL_FAILED, failed)
    } catch (failed: RuntimeException) {
        throw BackendSessionFailure(component, SessionEndCause.CALL_FAILED, failed)
    }

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        state.value = ConnectionState.Connected(LocationBackend.Stub.asInterface(binder))
    }

    override fun onServiceDisconnected(name: ComponentName) {
        state.value = ConnectionState.Ended(SessionEndCause.PROCESS_DIED)
    }

    override fun onBindingDied(name: ComponentName) {
        state.value = ConnectionState.Ended(SessionEndCause.BINDING_DIED)
    }

    override fun onNullBinding(name: ComponentName) {
        state.value = ConnectionState.Ended(SessionEndCause.NULL_BINDING)
    }

    override fun close() = context.unbindService(this)

    companion object {
        fun bind(context: Context, component: ComponentName) = BackendConnection(context, component).apply {
            val intent = Intent(BackendProtocol.ACTION_LOCATION_BACKEND).setComponent(component)
            val bound = try {
                context.bindService(intent, BACKEND_BIND_FLAGS, Dispatchers.IO.asExecutor(), this)
            } catch (refused: SecurityException) {
                Log.w(TAG, "Binding $component refused", refused)
                false
            }
            if (!bound) state.value = ConnectionState.Ended(SessionEndCause.BIND_REFUSED)
        }
    }
}
