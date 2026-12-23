package ph.jiln.attendance

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.BackupManager
import ph.jiln.attendance.data.SyncCodec
import ph.jiln.attendance.data.SyncMerger
import ph.jiln.attendance.data.SyncPayload

/**
 * Nullable fields written as JSON null must stay null when read back.
 *
 * This runs on the emulator on purpose: Android's org.json returns the
 * literal string "null" from optString for a JSON null, while the JVM
 * reference library returns "" — a JVM test would pass even with the bug.
 */
@RunWith(AndroidJUnit4::class)
class NullFieldParsingTest {

    private val token = "A".repeat(22)

    private val syncJson = """
        {
          "app": "JILNAttendanceSync", "formatVersion": 1, "syncEpoch": null,
          "source": {"deviceId": "dev", "deviceName": "Phone", "role": "MAIN", "assignedLocationUuid": null},
          "locations": [], "gatheringTypes": [],
          "people": [{
            "uuid": "p1", "name": "Ana", "birthdate": null, "manualAge": null,
            "gender": null, "secondaryProfile": null, "homeLocationUuid": null,
            "archivedAt": null, "mergedIntoUuid": null, "deletedAt": null
          }],
          "qrTokens": [{"token": "$token", "personUuid": "p1", "deletedAt": null}],
          "gatherings": [{"uuid": "g1", "date": "2026-12-06", "timeMinutes": null, "deletedAt": null}],
          "attendance": [{"uuid": "a1", "personUuid": "p1", "gatheringUuid": "g1", "deletedAt": null}]
        }
    """.trimIndent()

    @Test
    fun syncCodecKeepsEveryNullableFieldNull() {
        val payload = SyncCodec.parse(syncJson)
        assertNull(payload.syncEpoch)
        assertNull(payload.sourceAssignedLocationUuid)

        val person = payload.people.single()
        assertNull(person.birthdateEpochDay)
        assertNull(person.manualAge)
        assertNull(person.gender)
        assertNull(person.secondaryProfileEnum)
        assertNull(person.homeLocationUuid)
        assertNull(person.archivedAt)
        assertNull(person.mergedIntoUuid)
        assertNull(person.deletedAt)

        assertNull(payload.qrTokens.single().deletedAt)
        assertNull(payload.gatherings.single().timeMinutes)
        assertNull(payload.gatherings.single().deletedAt)
        assertNull(payload.attendance.single().deletedAt)
    }

    @Test
    fun mergingAnExportedPersonDoesNotTreatNullsAsAliases() {
        val incoming = SyncCodec.parse(syncJson)
        val outcome = SyncMerger.merge(
            local = SyncPayload(),
            incoming = incoming,
            nowMillis = 1_000L,
            currentRole = "MAIN",
            localAssignedLocationUuid = null,
            localEpoch = null,
            localBaselineLoaded = true
        )
        assertEquals(1, outcome.summary.addedPeople)
        assertEquals(0, outcome.summary.redirectedFromMergedPeople)
        assertNull(outcome.merged.people.single().mergedIntoUuid)
        assertNull(outcome.merged.people.single().homeLocationUuid)
    }

    @Test
    fun backupManagerKeepsEveryNullableFieldNull() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = BackupManager(context)
        val v2 = """
            {
              "app": "JILNAttendance", "version": 2, "syncEpoch": null,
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
        assertNull(parsed.syncEpoch)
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
