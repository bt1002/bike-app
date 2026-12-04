package app.merachride.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchProtocolTest {
    @Test
    fun bpmRoundTrips() {
        for (bpm in listOf(20, 61, 142, 250)) {
            assertEquals(bpm, WatchProtocol.decodeBpm(WatchProtocol.encodeBpm(bpm)))
        }
    }

    @Test
    fun encodesAsAsciiDigits() {
        assertArrayEquals(byteArrayOf('1'.code.toByte(), '4'.code.toByte(), '2'.code.toByte()), WatchProtocol.encodeBpm(142))
    }

    @Test
    fun rejectsMissingOrDamagedPayloads() {
        assertNull(WatchProtocol.decodeBpm(null))
        assertNull(WatchProtocol.decodeBpm(ByteArray(0)))
        assertNull(WatchProtocol.decodeBpm("abc".toByteArray()))
        assertNull(WatchProtocol.decodeBpm("1420".toByteArray())) // Too long.
        assertNull(WatchProtocol.decodeBpm("-5".toByteArray()))
    }

    @Test
    fun rejectsImplausibleHeartRates() {
        assertNull(WatchProtocol.decodeBpm("0".toByteArray()))
        assertNull(WatchProtocol.decodeBpm("19".toByteArray()))
        assertNull(WatchProtocol.decodeBpm("251".toByteArray()))
    }

    @Test
    fun watchGivesUpWellAfterTheNextPing() {
        // The watch must not stop between two normal pings, even if a few are lost.
        assert(WatchProtocol.WATCH_TIMEOUT_MS >= 4 * WatchProtocol.PING_INTERVAL_MS)
    }

    @Test
    fun versionRoundTrips() {
        for (v in listOf(1L, 48L, 2_147_483_647L)) assertEquals(v, WatchProtocol.decodeVersion(WatchProtocol.encodeVersion(v)))
        assertNull(WatchProtocol.decodeVersion(null))
        assertNull(WatchProtocol.decodeVersion("x".toByteArray()))
        assertNull(WatchProtocol.decodeVersion("0".toByteArray()))
    }

    @Test
    fun apkStatusRoundTrips() {
        val cases = listOf(
            WatchProtocol.ApkStatus(WatchProtocol.ApkStatus.Kind.READY),
            WatchProtocol.ApkStatus(WatchProtocol.ApkStatus.Kind.REJECTED, "version 47 isn't newer than 48"),
            WatchProtocol.ApkStatus(WatchProtocol.ApkStatus.Kind.FAILED, "INSTALL_FAILED: signatures don't match: a:b"),
        )
        for (c in cases) assertEquals(c, WatchProtocol.ApkStatus.decode(c.encode()))
        assertNull(WatchProtocol.ApkStatus.decode("NONSENSE".toByteArray()))
        assertNull(WatchProtocol.ApkStatus.decode(null))
    }

    @Test
    fun apkStatusPathIsNotUnderTheApkChannelPath() {
        // The watch listens on PATH_APK as a prefix; its own status replies mustn't match it.
        assert(!WatchProtocol.PATH_APK_STATUS.startsWith(WatchProtocol.PATH_APK + "/"))
        assert(WatchProtocol.PATH_APK_STATUS != WatchProtocol.PATH_APK)
    }

    @Test
    fun watchAcceptsOnlyANewerCopyOfItself() {
        val ok = WatchProtocol.apkProblem("app.merachride", "app.merachride", 48, 47, sameSigner = true)
        assertNull(ok)
        assert(WatchProtocol.apkProblem(null, "app.merachride", null, 47, true)!!.contains("readable"))
        assert(WatchProtocol.apkProblem("com.evil", "app.merachride", 99, 47, true)!!.contains("different app"))
        assert(WatchProtocol.apkProblem("app.merachride", "app.merachride", 47, 47, true)!!.contains("isn't newer"))
        assert(WatchProtocol.apkProblem("app.merachride", "app.merachride", 12, 47, true)!!.contains("isn't newer"))
        assert(WatchProtocol.apkProblem("app.merachride", "app.merachride", 48, 47, false)!!.contains("different key"))
    }
}
