package app.merachride.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LatestReleaseTest {
    // Shaped like GitHub's GET /repos/{owner}/{repo}/releases/tags/latest, trimmed.
    private fun release(body: String?, assets: String) = """
        {
          "url": "https://api.github.com/repos/bt1002/bike-app/releases/183920145",
          "id": 183920145,
          "tag_name": "latest",
          "name": "MerachRide (latest build)",
          "draft": false,
          "prerelease": false,
          "author": {"login": "github-actions[bot]", "id": 41898282, "site_admin": false},
          "body": ${if (body == null) "null" else "\"" + body + "\""},
          "reactions": null,
          "assets": $assets
        }
    """.trimIndent()

    private val bothApks = """
        [
          {"id": 211900001, "name": "MerachRide-watch.apk", "size": 4100000, "state": "uploaded",
           "browser_download_url": "https://github.com/bt1002/bike-app/releases/download/latest/MerachRide-watch.apk",
           "uploader": {"login": "github-actions[bot]"}},
          {"id": 211900002, "name": "MerachRide.apk", "size": 9873421, "state": "uploaded",
           "content_type": "application/vnd.android.package-archive",
           "browser_download_url": "https://github.com/bt1002/bike-app/releases/download/latest/MerachRide.apk",
           "uploader": {"login": "github-actions[bot]"}}
        ]
    """.trimIndent()

    private val notes = "versionCode: 47 (built from 528d891)\\n\\nOn your phone, tap **MerachRide.apk** below \\u2014 or use Check for updates (\\u24d8)."

    @Test
    fun readsVersionApkAndCommit() {
        val r = LatestRelease.parse(release(notes, bothApks))
        assertEquals(47, r.versionCode)
        assertEquals("https://github.com/bt1002/bike-app/releases/download/latest/MerachRide.apk", r.apkUrl)
        assertEquals(9_873_421L, r.apkSize)
        assertEquals("528d891", r.commit)
    }

    @Test
    fun alsoReadsTheWatchApk() {
        val r = LatestRelease.parse(release(notes, bothApks))
        assertEquals("https://github.com/bt1002/bike-app/releases/download/latest/MerachRide-watch.apk", r.watchApkUrl)
        assertEquals(4_100_000L, r.watchApkSize)
        val phoneOnly = bothApks.replace("MerachRide-watch.apk", "notes.txt")
        assertEquals(null, LatestRelease.parse(release(notes, phoneOnly)).watchApkUrl)
    }

    @Test
    fun picksThePhoneApkNotTheWatchOne() {
        val r = LatestRelease.parse(release(notes, bothApks))
        assertFalse(r.apkUrl.contains("watch"))
    }

    @Test
    fun comparesWithTheInstalledVersion() {
        val r = LatestRelease.parse(release(notes, bothApks))
        assertTrue(r.isNewerThan(1)) // Built in Android Studio.
        assertTrue(r.isNewerThan(46))
        assertFalse(r.isNewerThan(47))
        assertFalse(r.isNewerThan(52))
    }

    @Test
    fun explainsWhatsMissing() {
        expectError("no version number") { LatestRelease.parse(release("Just some notes", bothApks)) }
        expectError("no version number") { LatestRelease.parse(release(null, bothApks)) }
        expectError("no MerachRide.apk") { LatestRelease.parse(release(notes, "[]")) }
    }

    private fun expectError(part: String, block: () -> Unit) {
        try {
            block()
            fail("expected an error mentioning '$part'")
        } catch (e: IllegalArgumentException) {
            assertTrue("'${e.message}' should mention '$part'", e.message.orEmpty().contains(part))
        }
    }
}
