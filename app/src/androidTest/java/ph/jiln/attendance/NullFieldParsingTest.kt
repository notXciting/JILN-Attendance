package ph.jiln.attendance

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.BackupManager

/**
 * Nullable fields written as JSON null must stay null when read back.
 *
 * This runs on the emulator on purpose: Android's org.json returns the
 * literal string "null" from optString for a JSON null, while the JVM
 * reference library returns "" - a JVM test would pass even with the bug.
 */
@RunWith(AndroidJUnit4::class)
class NullFieldParsingTest {

    private val token = "A".repeat(22)

    @Test
    fun backupManagerKeepsEveryNullableFieldNull() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = BackupManager(context)
        val v2 = """
            {
              "app": "JILNAttendance", "version": 2,
              "people": [{
                "uuid": "p1", "name": "Ana", "gender": null, "homeLocationUuid": null,
                "secondaryProfile": null, "mergedIntoUuid": null, "birthdate": null,
                "manualAge": null, "archivedAt": null, "deletedAt": null
              }],
              "qrTokens": [{"token": "$token", "personUuid": "p1", "deletedAt": null}],
              "gatherings": [{"uuid": "g1", "typeUuid": "t", "locationUuid": "l", "date": "2026-12-06", "timeMinutes": null, "deletedAt": null}]
            }
        """.trimIndent()
        val parsed = manager.parseBackup(v2)
        val person = parsed.people.single()
        assertNull(person.gender)
        assertNull(person.homeLocationUuid)
        assertNull(person.secondaryProfileEnum)
        assertNull(person.mergedIntoUuid)
        assertNull(person.birthdateEpochDay)
        assertNull(person.manualAge)
        assertNull(person.archivedAt)
        assertNull(person.deletedAt)
        assertNull(parsed.qrTokens.single().deletedAt)
        assertNull(parsed.gatherings.single().timeMinutes)
        assertNull(parsed.gatherings.single().deletedAt)

        // The v1 converter reads gender the same way.
        val v1 = """
            {"app":"JILNAttendance","version":1,
             "members":[{"id":1,"name":"Old Member","gender":null}],"attendance":[]}
        """.trimIndent()
        assertNull(manager.parseBackup(v1).people.single().gender)
    }
}
