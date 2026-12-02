package com.lexo.lumen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class UpdatePolicyTest {
    private fun release(
        versionCode: Long = 9L,
        minimum: Long = 8L,
        url: String = "https://updates.example.com/aurion.apk",
        sha: String = "a".repeat(64)
    ) = UpdatePolicy.AppRelease(
        packageName = "com.lexo.lumen",
        versionName = "2.3.0",
        versionCode = versionCode,
        minimumSupportedVersionCode = minimum,
        artifactUrl = url,
        artifactSizeBytes = 1024L,
        sha256 = sha
    )

    @Test fun newerCompatibleReleaseIsAvailable() {
        assertEquals(
            UpdatePolicy.Decision.UPDATE_AVAILABLE,
            UpdatePolicy.evaluate(release(), "com.lexo.lumen", 8L)
        )
    }

    @Test fun sameOrOlderReleaseIsCurrent() {
        assertEquals(
            UpdatePolicy.Decision.CURRENT,
            UpdatePolicy.evaluate(release(versionCode = 8L), "com.lexo.lumen", 8L)
        )
    }

    @Test fun wrongPackageIsRejected() {
        assertEquals(
            UpdatePolicy.Decision.INVALID,
            UpdatePolicy.evaluate(release(), "another.package", 8L)
        )
    }

    @Test fun incompatibleInstalledVersionIsRejected() {
        assertEquals(
            UpdatePolicy.Decision.INCOMPATIBLE,
            UpdatePolicy.evaluate(release(minimum = 10L), "com.lexo.lumen", 8L)
        )
    }

    @Test fun nonHttpsArtifactIsRejected() {
        assertEquals(
            UpdatePolicy.Decision.INVALID,
            UpdatePolicy.evaluate(release(url = "http://updates.example.com/a.apk"), "com.lexo.lumen", 8L)
        )
    }

    @Test fun invalidDigestIsRejected() {
        assertEquals(
            UpdatePolicy.Decision.INVALID,
            UpdatePolicy.evaluate(release(sha = "not-a-hash"), "com.lexo.lumen", 8L)
        )
    }

    @Test fun digestVerificationDetectsModifiedFile() {
        val file = File.createTempFile("aurion-update", ".bin")
        try {
            file.writeText("aurion-release")
            val expected = MessageDigest.getInstance("SHA-256")
                .digest("aurion-release".toByteArray())
                .joinToString("") { "%02x".format(it) }
            assertTrue(UpdatePolicy.verifySha256(file, expected))
            assertFalse(UpdatePolicy.verifySha256(file, "0".repeat(64)))
        } finally {
            file.delete()
        }
    }
}
