package com.tracap.app

import com.tracap.app.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun `versions are compared by number`() {
        assertTrue(Updater.isNewer("1.0.1", "1.0.0"))
        assertTrue(Updater.isNewer("1.10", "1.9.5"))
        assertFalse(Updater.isNewer("1.0", "1.0.0"))
        assertFalse(Updater.isNewer("0.9.9", "1.0.0"))
    }

    @Test fun `the apk is picked from the release assets`() {
        val release = Updater.parseRelease(
            """{"tag_name":"v1.2.0","body":"**New:**\n- `x`","assets":[
            {"name":"tracap-1.2.0.apk.sha256","size":1,"browser_download_url":"https://a/sum"},
            {"name":"tracap-1.2.0.apk","size":42,"browser_download_url":"https://a/apk"}]}""",
        )!!
        assertEquals("1.2.0", release.version)
        assertEquals("https://a/apk", release.apkUrl)
        assertEquals(42, release.apkSize)
        assertEquals("New:\n• x", release.notes)
        assertNull(Updater.parseRelease("""{"tag_name":"v2","assets":[]}"""))
    }
}
