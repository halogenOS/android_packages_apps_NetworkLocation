// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.catalog

import android.content.pm.Signature
import android.content.pm.SigningInfo
import java.security.MessageDigest
import java.time.Instant

data class BackendPin(val signers: Set<SigningCertificateDigest>, val firstInstallTime: Instant)

class PackageIdentity internal constructor(
    private val currentSigners: Set<SigningCertificateDigest>,
    private val pastSigners: Set<SigningCertificateDigest>,
    private val firstInstallTime: Instant,
) {
    val pin get() = BackendPin(currentSigners, firstInstallTime)

    fun matches(pin: BackendPin) = pin.firstInstallTime == firstInstallTime &&
        (pin.signers == currentSigners || pin.signers.singleOrNull() in pastSigners)
}

internal fun readPackageIdentity(signingInfo: SigningInfo, firstInstallTime: Instant): PackageIdentity =
    if (signingInfo.hasMultipleSigners()) {
        PackageIdentity(signingInfo.apkContentsSigners.digests(), emptySet(), firstInstallTime)
    } else {
        val history = signingInfo.signingCertificateHistory
        PackageIdentity(setOf(history.last().digest()), history.dropLast(1).digests(), firstInstallTime)
    }

private fun Signature.digest() = SigningCertificateDigest(MessageDigest.getInstance("SHA-256").digest(toByteArray()))

private fun Array<Signature>.digests() = map { it.digest() }.toSet()

private fun List<Signature>.digests() = map { it.digest() }.toSet()
