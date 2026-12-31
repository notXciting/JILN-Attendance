package ph.jiln.attendance

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The app's core trust promise is that it is fully offline. This test guards
 * the merged manifest source: only the CAMERA permission may be declared, and
 * INTERNET / ACCESS_NETWORK_STATE may only appear as `tools:node="remove"`
 * strips (transitive libraries must never gain network access).
 *
 * The user-approved boundary (plan rev 4): opt-in on-device permissions such
 * as biometric or local notifications may be added later, but never INTERNET.
 */
class ManifestPrivacyTest {

    private fun manifestText(): String {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("AndroidManifest.xml not found from ${File("").absolutePath}")
        return file.readText()
    }

    private fun declaredPermissions(text: String): List<String> {
        val regex = Regex("""<uses-permission[^>]*android:name="android\.permission\.([A-Z_]+)"[^>]*/?>""")
        return regex.findAll(text).map { it.groupValues[1] }.toList()
    }

    @Test
    fun onlyCameraIsDeclaredAndInternetIsStrippedAtMerge() {
        val text = manifestText()
        val permissions = declaredPermissions(text)
        assertTrue("CAMERA must be declared", permissions.contains("CAMERA"))

        // INTERNET / ACCESS_NETWORK_STATE may appear only with tools:node="remove".
        val removeRegex = Regex("""<uses-permission[\s\S]*?android:name="android\.permission\.(INTERNET|ACCESS_NETWORK_STATE)"[\s\S]*?tools:node="remove"[\s\S]*?/>""")
        val stripped = removeRegex.findAll(text).map { it.groupValues[1] }.toSet()
        assertTrue(stripped.contains("INTERNET"))
        assertTrue(stripped.contains("ACCESS_NETWORK_STATE"))

        // Q1 boundary: opt-in on-device permissions only. Local notifications
        // are requested at runtime only after a reminder is turned on, and the
        // boot receiver only re-arms that daily local alarm. No network
        // permission is ever declared live.
        val allowed = setOf(
            "CAMERA",
            "INTERNET",
            "ACCESS_NETWORK_STATE",
            "POST_NOTIFICATIONS",
            "RECEIVE_BOOT_COMPLETED"
        )
        val unexpected = permissions.filter { it !in allowed }
        assertTrue("Unexpected permission(s): $unexpected", unexpected.isEmpty())

        // Every INTERNET / network-state declaration must be the removal form.
        for (restricted in listOf("INTERNET", "ACCESS_NETWORK_STATE")) {
            val plain = Regex("""<uses-permission\s+android:name="android\.permission\.$restricted"\s*/>""")
            assertFalse(
                "$restricted must never be declared as a live permission",
                plain.containsMatchIn(text)
            )
        }
    }

    @Test
    fun backupExtractionAndCloudBackupAreDisabled() {
        val text = manifestText()
        assertTrue(text.contains("android:allowBackup=\"false\""))
        assertTrue(text.contains("android:dataExtractionRules="))
        assertTrue(text.contains("android:fullBackupContent="))
    }
}
