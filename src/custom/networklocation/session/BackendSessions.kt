// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.session

import android.content.ComponentName
import android.content.Context
import android.os.Looper
import custom.networklocation.merge.BackendFix
import custom.networklocation.merge.preferredFix
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// MIN_LOCATION_INTERVAL of UnifiedNlp 38a857f034d688fe19bcf41030d31478d90668a0,
// service/src/main/kotlin/org/microg/nlp/service/UnifiedLocationServiceRoot.kt
private val MIN_UPDATE_INTERVAL = 2500.milliseconds

class BackendSessions(
    private val context: Context,
    private val scope: CoroutineScope,
    private val availability: BackendAvailability,
    changedPackages: Flow<String>,
) {
    private val updateInterval = MutableStateFlow(MIN_UPDATE_INTERVAL)
    private val runningBackends = MutableStateFlow<List<ComponentName>>(emptyList())
    private val latestFixes = MutableStateFlow<Map<ComponentName, BackendFix>>(emptyMap())
    private val jobs = mutableMapOf<ComponentName, Job>()
    private val closingJobs = mutableMapOf<ComponentName, Job>()

    val bestFixes: Flow<BackendFix> = combine(runningBackends, latestFixes) { backends, fixes ->
        backends.mapNotNull(fixes::get).reduceOrNull(::preferredFix)
    }.distinctUntilChanged().filterNotNull()

    init {
        scope.launch { changedPackages.collect(::restartBackendsOf) }
    }

    fun requestInterval(interval: Duration) {
        updateInterval.value = maxOf(interval, MIN_UPDATE_INTERVAL)
    }

    fun runOnly(backends: List<ComponentName>) {
        checkOnMainThread()
        runningBackends.value = backends
        (jobs.keys - backends.toSet()).forEach(::stop)
        backends.filterNot(jobs::containsKey).forEach(::start)
    }

    private fun restartBackendsOf(packageName: String) {
        checkOnMainThread()
        jobs.keys.filter { it.packageName == packageName }.forEach { backend ->
            stop(backend)
            start(backend)
        }
    }

    private fun start(backend: ComponentName) {
        val closing = closingJobs.remove(backend)
        val session = BackendSession(context, backend, updateInterval, availability) { publish(backend, it) }
        jobs[backend] = scope.launch(Dispatchers.IO) {
            withContext(NonCancellable) { closing?.join() }
            ensureActive()
            session.run()
        }
    }

    private fun stop(backend: ComponentName) {
        jobs.remove(backend)?.let { job ->
            job.cancel()
            closingJobs[backend] = job
        }
        latestFixes.update { it - backend }
    }

    private fun publish(backend: ComponentName, fix: BackendFix) {
        latestFixes.update { fixes -> if (backend in runningBackends.value) fixes + (backend to fix) else fixes }
    }
}

private fun checkOnMainThread() = check(Looper.getMainLooper().isCurrentThread) { "sessions change on the main thread" }
