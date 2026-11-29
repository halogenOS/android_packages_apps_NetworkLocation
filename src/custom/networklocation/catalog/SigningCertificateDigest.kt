// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: GPL-3.0-only

package custom.networklocation.catalog

class SigningCertificateDigest(bytes: ByteArray) {
    private val bytes = bytes.copyOf()

    init {
        require(this.bytes.size == SHA_256_LENGTH) { "a SHA-256 digest has $SHA_256_LENGTH bytes" }
    }

    fun toByteArray(): ByteArray = bytes.copyOf()

    override fun equals(other: Any?) = other is SigningCertificateDigest && bytes.contentEquals(other.bytes)

    override fun hashCode() = bytes.contentHashCode()

    private companion object {
        const val SHA_256_LENGTH = 32
    }
}
