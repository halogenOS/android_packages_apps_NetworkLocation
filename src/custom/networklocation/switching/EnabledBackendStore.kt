// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.switching

import android.content.ComponentName
import android.util.AtomicFile
import android.util.Log
import custom.networklocation.catalog.BackendPin
import custom.networklocation.catalog.SigningCertificateDigest
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.HexFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val TAG = "EnabledBackendStore"
private const val SHA_256_PREFIX = "sha-256:"
private const val MALFORMED_SUFFIX = ".malformed"

@Serializable
enum class SwitchPhase { SWITCHING_ON, ON }

data class EnabledBackend(
    val component: ComponentName,
    val pin: BackendPin,
    val phase: SwitchPhase,
    val granting: Set<LocationPermission>,
    val heldBefore: Set<LocationPermission>,
    val pendingGrant: Set<LocationPermission>,
    val addedBackgroundExemption: Boolean,
) {
    val grantedBySwitch get() = granting + pendingGrant - heldBefore
}

@Serializable
private data class StoredBackend(
    val component: String,
    val signers: List<String>,
    val firstInstallTimeMillis: Long,
    val phase: SwitchPhase,
    val granting: List<String>,
    val heldBefore: List<String>,
    val pendingGrant: List<String>,
    val addedBackgroundExemption: Boolean,
)

class EnabledBackendStore(private val file: AtomicFile) {
    private val hex = HexFormat.of()
    private val state = MutableStateFlow(readRecords())

    val records: StateFlow<Map<ComponentName, EnabledBackend>> = state.asStateFlow()

    internal fun put(records: Collection<EnabledBackend>) = write(state.value + records.associateBy { it.component })

    internal fun remove(components: Collection<ComponentName>) = write(state.value - components.toSet())

    private fun write(records: Map<ComponentName, EnabledBackend>) {
        val bytes = Json.encodeToString(records.values.map { it.toStored() }).encodeToByteArray()
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (failed: IOException) {
            file.failWrite(stream)
            throw failed
        }
        state.value = records
    }

    private fun readRecords(): Map<ComponentName, EnabledBackend> {
        val bytes = try {
            file.readFully()
        } catch (absent: FileNotFoundException) {
            return emptyMap()
        }
        val stored = try {
            Json.decodeFromString<List<StoredBackend>>(bytes.decodeToString())
        } catch (malformed: SerializationException) {
            val setAside = File(file.baseFile.path + MALFORMED_SUFFIX)
            Files.move(file.baseFile.toPath(), setAside.toPath(), StandardCopyOption.REPLACE_EXISTING)
            Log.e(TAG, "Moved the malformed ${file.baseFile} to $setAside and started with no switched-on backends", malformed)
            return emptyMap()
        }
        return stored.mapNotNull { it.toRecord() }.associateBy { it.component }
    }

    private fun EnabledBackend.toStored() = StoredBackend(
        component = component.flattenToString(),
        signers = pin.signers.map { SHA_256_PREFIX + hex.formatHex(it.toByteArray()) },
        firstInstallTimeMillis = pin.firstInstallTime.toEpochMilli(),
        phase = phase,
        granting = granting.map { it.manifestName },
        heldBefore = heldBefore.map { it.manifestName },
        pendingGrant = pendingGrant.map { it.manifestName },
        addedBackgroundExemption = addedBackgroundExemption,
    )

    private fun StoredBackend.toRecord(): EnabledBackend? {
        val component = ComponentName.unflattenFromString(component) ?: return null
        val signers = signers.map { parseSigner(it) ?: return null }.toSet()
        return EnabledBackend(
            component = component,
            pin = BackendPin(signers, Instant.ofEpochMilli(firstInstallTimeMillis)),
            phase = phase,
            granting = granting.toLocationPermissions(),
            heldBefore = heldBefore.toLocationPermissions(),
            pendingGrant = pendingGrant.toLocationPermissions(),
            addedBackgroundExemption = addedBackgroundExemption,
        )
    }

    private fun List<String>.toLocationPermissions() = mapNotNull(LocationPermission::fromManifestName).toSet()

    private fun parseSigner(stored: String): SigningCertificateDigest? {
        if (!stored.startsWith(SHA_256_PREFIX)) return null
        return try {
            SigningCertificateDigest(hex.parseHex(stored.removePrefix(SHA_256_PREFIX)))
        } catch (malformed: IllegalArgumentException) {
            null
        }
    }
}
