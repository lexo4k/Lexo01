package com.lexo.lumen

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.util.Base64

/**
 * Fail-closed validation primitives for AURION releases.
 *
 * The caller must verify the detached signature over the exact manifest bytes
 * before trusting any parsed fields or downloading an artifact.
 */
internal object UpdatePolicy {
    private val sha256Pattern = Regex("^[a-fA-F0-9]{64}$")

    data class AppRelease(
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val minimumSupportedVersionCode: Long,
        val artifactUrl: String,
        val artifactSizeBytes: Long,
        val sha256: String
    )

    enum class Decision {
        CURRENT,
        UPDATE_AVAILABLE,
        INCOMPATIBLE,
        INVALID
    }

    fun verifyDetachedSignature(
        exactManifestBytes: ByteArray,
        signatureBase64: String,
        publicKey: PublicKey
    ): Boolean {
        return try {
            val signatureBytes = Base64.getDecoder().decode(signatureBase64)
            Signature.getInstance("Ed25519").run {
                initVerify(publicKey)
                update(exactManifestBytes)
                verify(signatureBytes)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun evaluate(
        release: AppRelease,
        expectedPackageName: String,
        installedVersionCode: Long
    ): Decision {
        if (release.packageName != expectedPackageName) return Decision.INVALID
        if (release.versionName.isBlank() || release.versionCode <= 0L) return Decision.INVALID
        if (release.minimumSupportedVersionCode < 0L) return Decision.INVALID
        if (release.artifactSizeBytes !in 1L..300_000_000L) return Decision.INVALID
        if (!sha256Pattern.matches(release.sha256)) return Decision.INVALID

        val uri = try {
            java.net.URI(release.artifactUrl)
        } catch (_: Exception) {
            return Decision.INVALID
        }
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) return Decision.INVALID

        if (installedVersionCode < release.minimumSupportedVersionCode) {
            return Decision.INCOMPATIBLE
        }
        return if (release.versionCode > installedVersionCode) {
            Decision.UPDATE_AVAILABLE
        } else {
            Decision.CURRENT
        }
    }

    fun verifySha256(file: File, expectedSha256: String): Boolean {
        if (!file.isFile || !sha256Pattern.matches(expectedSha256)) return false
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
                .equals(expectedSha256, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }
}
