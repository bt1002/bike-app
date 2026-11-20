package app.merachride.sim

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmulatorTest {
    @Test
    fun androidStudioEmulatorImages() {
        // Typical Google Play / Google APIs emulator images.
        assertTrue(looksLikeEmulator("ranchu", "google/sdk_gphone64_x86_64/emu64xa:15/AE3A.240806.005/12228598:userdebug/dev-keys", "sdk_gphone64_x86_64"))
        assertTrue(looksLikeEmulator("goldfish", "generic/sdk/generic:8.0.0/OSR1/1:userdebug/test-keys", "sdk"))
        assertTrue(looksLikeEmulator("ranchu", null, null))
    }

    @Test
    fun realPixelPhonesAreNot() {
        assertFalse(looksLikeEmulator("tensor", "google/husky/husky:15/AP4A.250105.002/12701944:user/release-keys", "husky"))
        assertFalse(looksLikeEmulator("frankel", "google/frankel/frankel:17/CP3A.261005.003/14213411:user/release-keys", "frankel"))
    }

    @Test
    fun missingValuesAreNotAnEmulator() {
        assertFalse(looksLikeEmulator(null, null, null))
        assertFalse(looksLikeEmulator("", "", ""))
    }
}
