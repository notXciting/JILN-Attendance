package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.ShortcutRoutes
import java.io.File

/** Launcher shortcuts: pure routing plus the static XML/manifest wiring. */
class ShortcutRoutesTest {

    private fun gathering(
        uuid: String,
        date: Long,
        time: Int? = null,
        location: String = "loc-main",
        deleted: Boolean = false,
        title: String = "Gathering"
    ) = Gathering(
        uuid = uuid,
        typeUuid = "type",
        locationUuid = location,
        dateEpochDay = date,
        timeMinutes = time,
        title = title,
        deletedAt = if (deleted) 1L else null
    )

    @Test
    fun dataUrisMapToTargetsAndRoundTrip() {
        assertEquals(ShortcutRoutes.Target.TAKE_ATTENDANCE, ShortcutRoutes.targetForData("jiln://shortcut/attendance"))
        assertEquals(ShortcutRoutes.Target.SCAN_QR, ShortcutRoutes.targetForData("jiln://shortcut/scan"))
        assertEquals(ShortcutRoutes.Target.ADD_MEMBER, ShortcutRoutes.targetForData("jiln://shortcut/add-member"))
        assertEquals(ShortcutRoutes.Target.ADD_MEMBER, ShortcutRoutes.targetForData("  JILN://Shortcut/Add-Member "))
        assertNull(ShortcutRoutes.targetForData(null))
        assertNull(ShortcutRoutes.targetForData(""))
        assertNull(ShortcutRoutes.targetForData("jiln://shortcut/unknown"))
        for (target in ShortcutRoutes.Target.entries) {
            assertEquals(target, ShortcutRoutes.targetForData(ShortcutRoutes.dataFor(target)))
        }
    }

    @Test
    fun scanTargetPrefersTodaysEarliestThenTheNextUpcoming() {
        val gatherings = listOf(
            gathering("later-today", 200, time = 600),
            gathering("earlier-today", 200, time = 540),
            gathering("next-sunday", 207, time = 510),
            gathering("other-location", 200, time = 480, location = "loc-other"),
            gathering("deleted-today", 200, time = 450, deleted = true),
            gathering("last-week", 193, time = 510)
        )
        assertEquals("earlier-today", ShortcutRoutes.scanTarget(gatherings, "loc-main", 200)?.uuid)
        assertEquals("next-sunday", ShortcutRoutes.scanTarget(gatherings, "loc-main", 201)?.uuid)
        assertNull(ShortcutRoutes.scanTarget(gatherings, "loc-main", 208))
    }

    @Test
    fun untimedGatheringLosesToATimedOneTodayAndNoLocationMeansAny() {
        val gatherings = listOf(
            gathering("untimed", 200, time = null),
            gathering("timed", 200, time = 700),
            gathering("elsewhere", 200, time = 500, location = "loc-other")
        )
        // Without a location filter every location counts, so the earliest today wins.
        assertEquals("elsewhere", ShortcutRoutes.scanTarget(gatherings, null, 200)?.uuid)
        assertEquals("timed", ShortcutRoutes.scanTarget(gatherings, "loc-main", 200)?.uuid)
        assertNull(ShortcutRoutes.scanTarget(emptyList(), "loc-main", 200))
    }

    @Test
    fun staticShortcutXmlAndManifestAreWired() {
        fun resFile(path: String): File = listOf(File(path), File("app/$path")).firstOrNull { it.exists() }
            ?: error("Missing $path from ${File("").absolutePath}")

        val xml = resFile("src/main/res/xml/shortcuts.xml").readText()
        for (id in listOf("take_attendance", "scan_qr", "add_member")) {
            assertTrue("shortcut $id missing", xml.contains("android:shortcutId=\"$id\""))
        }
        for (target in ShortcutRoutes.Target.entries) {
            assertTrue("data URI missing for $target", xml.contains("android:data=\"${ShortcutRoutes.dataFor(target)}\""))
        }
        assertEquals(3, Regex("<shortcut\\b").findAll(xml).count())
        assertTrue(xml.contains("android:targetPackage=\"ph.jiln.attendance\""))
        assertTrue(xml.contains("android:targetClass=\"ph.jiln.attendance.MainActivity\""))

        val manifest = resFile("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:name=\"android.app.shortcuts\""))
        assertTrue(manifest.contains("android:resource=\"@xml/shortcuts\""))

        val strings = resFile("src/main/res/values/strings.xml").readText()
        for (name in listOf("shortcut_take_attendance", "shortcut_scan_qr", "shortcut_add_member")) {
            assertTrue("$name missing", strings.contains("name=\"$name\""))
        }
    }
}
