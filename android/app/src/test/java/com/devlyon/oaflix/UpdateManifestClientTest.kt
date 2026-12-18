package com.devlyon.oaflix

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.Base64

class UpdateManifestClientTest {
    private val valid = """{"version":"1.3.82","versionCode":92,"mandatory":true,"apkUrl":"https://github.com/trademonarchcodes/oaflix-android/releases/download/v1.3.82/app-release.apk"}"""
    @Test fun readsOfficialManifestAndKeepsMandatoryFlag() {
        val parsed = UpdateManifestClient.parse(valid)
        assertEquals("1.3.82", parsed.version)
        assertTrue(parsed.mandatory)
    }
    @Test fun readsGitHubContentsEnvelope() {
        val encoded = Base64.getEncoder().encodeToString(valid.toByteArray())
        assertEquals(UpdateManifestClient.parse(valid),
            UpdateManifestClient.parse("""{"encoding":"base64","content":"$encoded"}"""))
    }
    @Test fun primaryTimeoutTriesBackup() {
        var backups = 0
        val parsed = UpdateManifestClient.fetchFrom(listOf("primary", "backup"), {
            if (it == "primary") throw IOException("timeout")
            valid
        }, { backups++ })
        assertEquals("1.3.82", parsed.version)
        assertEquals(1, backups)
    }
    @Test(expected = IOException::class) fun rejectsOtherRepository() {
        UpdateManifestClient.parse(valid.replace("trademonarchcodes/oaflix-android", "unknown/app"))
    }
    @Test(expected = IOException::class) fun failsCleanlyWhenBothSourcesFail() {
        UpdateManifestClient.fetchFrom(listOf("primary", "backup"), { throw IOException("timeout") })
    }
}
