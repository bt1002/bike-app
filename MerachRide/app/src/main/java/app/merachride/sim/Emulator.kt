package app.merachride.sim

/**
 * True if these `android.os.Build` values look like the Android emulator rather than a real phone.
 * The simulated bike is offered only there: on the user's phone (a debug build from Android Studio)
 * its Connect button was tapped by mistake, and a whole ride ran against made-up data (issue #3).
 * Pure so it's unit-tested.
 */
fun looksLikeEmulator(hardware: String?, fingerprint: String?, product: String?): Boolean {
    val hw = hardware.orEmpty().lowercase()
    val fp = fingerprint.orEmpty().lowercase()
    val prod = product.orEmpty().lowercase()
    return hw == "ranchu" ||
        hw == "goldfish" ||
        fp.startsWith("generic") ||
        fp.contains("/sdk_gphone") ||
        fp.contains("emulator") ||
        prod.startsWith("sdk_") ||
        prod.contains("emulator") ||
        prod.contains("simulator")
}
