package ph.jiln.attendance.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class SyncPayload(
    val appVersion: Int = 1,
    val sourceDeviceId: String = "",
    val sourceDeviceName: String = "",
    val sourceRole: String = "MAIN",
    val sourceAssignedLocationUuid: String? = null,
    val syncEpoch: String? = null,
    val locations: List<Location> = emptyList(),
    val gatheringTypes: List<GatheringType> = emptyList(),
    val people: List<Person> = emptyList(),
    val qrTokens: List<PersonQrToken> = emptyList(),
    val gatherings: List<Gathering> = emptyList(),
    val attendance: List<AttendanceRecord> = emptyList()
)

/** Human-readable import summary shown before applying a sync file. */
data class SyncSummary(
    val sourceName: String = "",
    val sourceRole: String = "MAIN",
    val addedPeople: Int = 0,
    val updatedPeople: Int = 0,
    val addedAttendance: Int = 0,
    val updatedAttendance: Int = 0,
    val removedAttendance: Int = 0,
    val addedGatherings: Int = 0,
    val skippedOutsideLocation: Int = 0,
    val redirectedFromMergedPeople: Int = 0,
    val conflicts: List<String> = emptyList(),
    val personConflicts: List<PersonConflict> = emptyList(),
    val warnings: List<String> = emptyList(),
    val duplicateCount: Int = 0,
    val epochMismatch: Boolean = false,
    val requiresBaselineRefresh: Boolean = false,
    val oldEpochTeamFile: Boolean = false
) {
    fun describe(): String = buildString {
        appendLine("From: ${sourceName.ifBlank { "unknown phone" }} (${sourceRole.lowercase()})")
        appendLine("New people: $addedPeople · updated people: $updatedPeople")
        appendLine("Attendance: +$addedAttendance new, $updatedAttendance updated, $removedAttendance marked removed")
        appendLine("New gatherings: $addedGatherings")
        if (skippedOutsideLocation > 0) appendLine("Skipped outside this phone's location: $skippedOutsideLocation")
        if (redirectedFromMergedPeople > 0) appendLine("Redirected records from merged people: $redirectedFromMergedPeople")
        if (conflicts.isNotEmpty()) {
            appendLine("Conflicts resolved (${conflicts.size}):")
            conflicts.take(8).forEach { appendLine("• $it") }
        }
        if (personConflicts.isNotEmpty()) {
            appendLine("Person conflicts (${personConflicts.size}) \u2014 kept value first:")
            personConflicts.forEach { conflict ->
                conflict.describeLines().forEach { appendLine(it) }
            }
        }
        if (warnings.isNotEmpty()) {
            appendLine("Warnings:")
            warnings.forEach { appendLine("• $it") }
        }
        if (duplicateCount > 0) appendLine("Possible duplicate people to review: $duplicateCount")
        if (requiresBaselineRefresh) appendLine("This phone must refresh its baseline from the main phone after applying.")
    }.trim()
}

data class SyncMergeOutcome(
    val merged: SyncPayload,
    val summary: SyncSummary,
    val duplicates: List<Pair<Person, Person>> = emptyList(),
    val incomingRaw: SyncPayload
)

/** JSON sync-file codec. Pure (org.json only) so it is unit-testable. */
object SyncCodec {

    const val APP = "JILNAttendanceSync"
    const val FORMAT_VERSION = 1

    fun build(payload: SyncPayload, nowMillis: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
        root.put("app", APP)
        root.put("formatVersion", FORMAT_VERSION)
        root.put("fileId", SyncIds.newUuid())
        root.put("createdAt", nowMillis)
        root.put("syncEpoch", payload.syncEpoch ?: JSONObject.NULL)
        root.put("source", JSONObject().apply {
            put("deviceId", payload.sourceDeviceId)
            put("deviceName", payload.sourceDeviceName)
            put("role", payload.sourceRole)
            put("assignedLocationUuid", payload.sourceAssignedLocationUuid ?: JSONObject.NULL)
        })
        root.put("locations", JSONArray().apply { payload.locations.forEach { put(locationJson(it)) } })
        root.put("gatheringTypes", JSONArray().apply { payload.gatheringTypes.forEach { put(typeJson(it)) } })
        root.put("people", JSONArray().apply { payload.people.forEach { put(personJson(it)) } })
        root.put("qrTokens", JSONArray().apply { payload.qrTokens.forEach { put(tokenJson(it)) } })
        root.put("gatherings", JSONArray().apply { payload.gatherings.forEach { put(gatheringJson(it)) } })
        root.put("attendance", JSONArray().apply { payload.attendance.forEach { put(attendanceJson(it)) } })
        return root.toString(2)
    }

    fun parse(text: String): SyncPayload {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw BackupException("This file does not look like a JILN Attendance sync file.")
        }
        if (root.optString("app", "") != APP) {
            throw BackupException("This is not a JILN Attendance sync file.")
        }
        val version = root.optInt("formatVersion", 1)
        if (version > FORMAT_VERSION) {
            throw BackupException("This sync file is from a newer app version. Update the app first.")
        }
        val source = root.optJSONObject("source") ?: JSONObject()
        val now = System.currentTimeMillis()
        return SyncPayload(
            sourceDeviceId = source.optString("deviceId", ""),
            sourceDeviceName = source.optString("deviceName", ""),
            sourceRole = source.optString("role", "MAIN").ifBlank { "MAIN" },
            sourceAssignedLocationUuid = source.optStringOrNull("assignedLocationUuid"),
            syncEpoch = root.optStringOrNull("syncEpoch"),
            locations = array(root.optJSONArray("locations")) { parseLocation(it, now) },
            gatheringTypes = array(root.optJSONArray("gatheringTypes")) { parseType(it, now) },
            people = array(root.optJSONArray("people")) { parsePerson(it, now) },
            qrTokens = array(root.optJSONArray("qrTokens")) { parseToken(it, now) },
            gatherings = array(root.optJSONArray("gatherings")) { parseGathering(it, now) },
            attendance = array(root.optJSONArray("attendance")) { parseAttendance(it, now) }
        )
    }

    private fun <T> array(arr: JSONArray?, parse: (JSONObject) -> T?): List<T> {
        val out = mutableListOf<T>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parse(obj)?.let { out += it }
        }
        return out
    }

    private fun vvJson(vv: Map<String, Long>): JSONObject {
        val o = JSONObject()
        vv.toSortedMap().forEach { (k, v) -> o.put(k, v) }
        return o
    }

    private fun parseVv(obj: JSONObject): Map<String, Long> {
        val raw = obj.optJSONObject("versionVector") ?: return emptyMap()
        val result = mutableMapOf<String, Long>()
        val keys = raw.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = raw.optLong(k, 0L)
            if (v > 0) result[k] = v
        }
        return result
    }

    private fun optLongOrNull(obj: JSONObject, key: String): Long? =
        if (obj.has(key) && !obj.isNull(key)) obj.optLong(key, 0L).takeIf { it != 0L } else null

    private fun locationJson(l: Location) = JSONObject().apply {
        put("uuid", l.uuid); put("name", l.name); put("isMainChurch", l.isMainChurch)
        put("sortOrder", l.sortOrder); put("createdAt", l.createdAt); put("updatedAt", l.updatedAt)
        put("updatedByDevice", l.updatedByDevice); put("versionVector", vvJson(l.versionMap))
        put("deletedAt", l.deletedAt ?: JSONObject.NULL)
    }

    private fun parseLocation(o: JSONObject, now: Long): Location? {
        val uuid = o.optString("uuid").trim().ifBlank { return null }
        return Location(
            uuid, o.optString("name").trim().ifBlank { "Location" },
            o.optBoolean("isMainChurch", false), o.optInt("sortOrder", 0),
            o.optLong("createdAt", now), o.optLong("updatedAt", now),
            o.optString("updatedByDevice", LEGACY_DEVICE_ID),
            VersionVector.encode(parseVv(o)), optLongOrNull(o, "deletedAt")
        )
    }

    private fun typeJson(t: GatheringType) = JSONObject().apply {
        put("uuid", t.uuid); put("name", t.name); put("isSundayService", t.isSundayService)
        put("sortOrder", t.sortOrder); put("createdAt", t.createdAt); put("updatedAt", t.updatedAt)
        put("updatedByDevice", t.updatedByDevice); put("versionVector", vvJson(t.versionMap))
        put("deletedAt", t.deletedAt ?: JSONObject.NULL)
    }

    private fun parseType(o: JSONObject, now: Long): GatheringType? {
        val uuid = o.optString("uuid").trim().ifBlank { return null }
        return GatheringType(
            uuid, o.optString("name").trim().ifBlank { "Other" },
            o.optBoolean("isSundayService", false), o.optInt("sortOrder", 0),
            o.optLong("createdAt", now), o.optLong("updatedAt", now),
            o.optString("updatedByDevice", LEGACY_DEVICE_ID),
            VersionVector.encode(parseVv(o)), optLongOrNull(o, "deletedAt")
        )
    }

    private fun personJson(p: Person) = JSONObject().apply {
        put("uuid", p.uuid); put("name", p.name); put("phone", p.phone)
        put("birthdate", p.birthdateEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: JSONObject.NULL)
        put("manualAge", p.manualAge ?: JSONObject.NULL); put("gender", p.gender ?: JSONObject.NULL)
        put("profile", p.profile); put("secondaryProfile", p.secondaryProfileEnum?.code ?: JSONObject.NULL)
        put("status", p.statusEnum.name); put("homeLocationUuid", p.homeLocationUuid ?: JSONObject.NULL)
        put("notes", p.notes); put("isArchived", p.isArchived)
        put("archivedAt", p.archivedAt ?: JSONObject.NULL)
        put("createdAt", p.createdAt); put("updatedAt", p.updatedAt)
        put("updatedByDevice", p.updatedByDevice); put("versionVector", vvJson(p.versionMap))
        put("deletedAt", p.deletedAt ?: JSONObject.NULL)
        put("mergedIntoUuid", p.mergedIntoUuid ?: JSONObject.NULL)
    }

    private fun parsePerson(o: JSONObject, now: Long): Person? {
        val uuid = o.optString("uuid").trim().ifBlank { return null }
        val name = o.optString("name").trim().ifBlank { return null }
        val birthStr = if (o.isNull("birthdate")) null else o.optString("birthdate").ifBlank { null }
        return Person(
            uuid = uuid, name = name, phone = o.optString("phone", ""),
            birthdateEpochDay = birthStr?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() },
            manualAge = if (o.isNull("manualAge")) null else o.optInt("manualAge").takeIf { it > 0 },
            gender = o.optStringOrNull("gender"),
            profile = Profile.fromCode(o.optString("profile", "FT")).code,
            secondaryProfile = if (o.isNull("secondaryProfile")) null else o.optString("secondaryProfile").ifBlank { null },
            status = PersonStatus.fromName(o.optString("status", "MEMBER")).name,
            homeLocationUuid = o.optStringOrNull("homeLocationUuid"),
            notes = o.optString("notes", ""), isArchived = o.optBoolean("isArchived", false),
            archivedAt = optLongOrNull(o, "archivedAt"),
            createdAt = o.optLong("createdAt", now), updatedAt = o.optLong("updatedAt", now),
            updatedByDevice = o.optString("updatedByDevice", LEGACY_DEVICE_ID),
            versionVector = VersionVector.encode(parseVv(o)),
            deletedAt = optLongOrNull(o, "deletedAt"),
            mergedIntoUuid = o.optStringOrNull("mergedIntoUuid")
        )
    }

    private fun tokenJson(t: PersonQrToken) = JSONObject().apply {
        put("token", t.token); put("personUuid", t.personUuid); put("isPrimary", t.isPrimary)
        put("createdAt", t.createdAt); put("updatedAt", t.updatedAt)
        put("updatedByDevice", t.updatedByDevice); put("versionVector", vvJson(t.versionMap))
        put("deletedAt", t.deletedAt ?: JSONObject.NULL)
    }

    private fun parseToken(o: JSONObject, now: Long): PersonQrToken? {
        val token = QrTokens.validTokenOrNull(o.optString("token")) ?: return null
        val personUuid = o.optString("personUuid").trim().ifBlank { return null }
        return PersonQrToken(
            token, personUuid, o.optBoolean("isPrimary", false),
            o.optLong("createdAt", now), o.optLong("updatedAt", now),
            o.optString("updatedByDevice", LEGACY_DEVICE_ID),
            VersionVector.encode(parseVv(o)), optLongOrNull(o, "deletedAt")
        )
    }

    private fun gatheringJson(g: Gathering) = JSONObject().apply {
        put("uuid", g.uuid); put("typeUuid", g.typeUuid); put("locationUuid", g.locationUuid)
        put("date", LocalDate.ofEpochDay(g.dateEpochDay).toString())
        put("timeMinutes", g.timeMinutes ?: JSONObject.NULL); put("title", g.title); put("notes", g.notes)
        put("createdAt", g.createdAt); put("updatedAt", g.updatedAt)
        put("updatedByDevice", g.updatedByDevice); put("versionVector", vvJson(g.versionMap))
        put("deletedAt", g.deletedAt ?: JSONObject.NULL)
    }

    private fun parseGathering(o: JSONObject, now: Long): Gathering? {
        val uuid = o.optString("uuid").trim().ifBlank { return null }
        val epoch = runCatching { LocalDate.parse(o.optString("date")).toEpochDay() }.getOrNull() ?: return null
        return Gathering(
            uuid, o.optString("typeUuid", SyncIds.sundayServiceTypeUuid),
            o.optString("locationUuid", SyncIds.mainChurchUuid), epoch,
            if (o.isNull("timeMinutes")) null else o.optInt("timeMinutes"),
            o.optString("title", "Sunday Service").ifBlank { "Gathering" }, o.optString("notes", ""),
            o.optLong("createdAt", now), o.optLong("updatedAt", now),
            o.optString("updatedByDevice", LEGACY_DEVICE_ID),
            VersionVector.encode(parseVv(o)), optLongOrNull(o, "deletedAt")
        )
    }

    private fun attendanceJson(a: AttendanceRecord) = JSONObject().apply {
        put("uuid", a.uuid); put("personUuid", a.personUuid); put("gatheringUuid", a.gatheringUuid)
        put("role", a.roleEnum.name); put("createdAt", a.createdAt); put("updatedAt", a.updatedAt)
        put("updatedByDevice", a.updatedByDevice); put("versionVector", vvJson(a.versionMap))
        put("deletedAt", a.deletedAt ?: JSONObject.NULL)
    }

    private fun parseAttendance(o: JSONObject, now: Long): AttendanceRecord? {
        val uuid = o.optString("uuid").trim().ifBlank { return null }
        val personUuid = o.optString("personUuid").trim().ifBlank { return null }
        val gatheringUuid = o.optString("gatheringUuid").trim().ifBlank { return null }
        return AttendanceRecord(
            uuid, personUuid, gatheringUuid, AttendanceRole.fromName(o.optString("role")).name,
            o.optLong("createdAt", now), o.optLong("updatedAt", now),
            o.optString("updatedByDevice", LEGACY_DEVICE_ID),
            VersionVector.encode(parseVv(o)), optLongOrNull(o, "deletedAt")
        )
    }
}

/** Pure merge engine: union by UUID, version vectors, tombstones, aliases, scope filters. */
object SyncMerger {

    private data class Stats(
        var addedPeople: Int = 0,
        var updatedPeople: Int = 0,
        var addedAttendance: Int = 0,
        var updatedAttendance: Int = 0,
        var removedAttendance: Int = 0,
        var addedGatherings: Int = 0,
        var skipped: Int = 0,
        var redirected: Int = 0,
        val conflicts: MutableList<String> = mutableListOf(),
        val personConflicts: MutableList<PersonConflict> = mutableListOf(),
        val warnings: MutableList<String> = mutableListOf()
    )

    fun merge(
        local: SyncPayload,
        incoming: SyncPayload,
        nowMillis: Long,
        currentRole: String,
        localAssignedLocationUuid: String?,
        localEpoch: String?,
        localBaselineLoaded: Boolean
    ): SyncMergeOutcome {
        val stats = Stats()
        val localEpochEff = localEpoch ?: local.syncEpoch
        val incomingEpoch = incoming.syncEpoch
        val epochMismatch = incomingEpoch != null && localEpochEff != null && incomingEpoch != localEpochEff
        val requiresBaselineRefresh = currentRole == "TEAM" &&
            incoming.sourceRole == "MAIN" &&
            (epochMismatch || !localBaselineLoaded)
        val oldEpochTeamFile = currentRole == "MAIN" &&
            incoming.sourceRole == "TEAM" && epochMismatch
        if (epochMismatch) {
            stats.warnings += if (requiresBaselineRefresh) {
                "Main phone was reset; this phone will refresh its baseline from main."
            } else {
                "Sync epochs differ. Unsent team records can still be reviewed; deleted records are not revived."
            }
        }

        // Alias map for duplicate-person combines (follow chains).
        val aliases = mutableMapOf<String, String>()
        (local.people + incoming.people).forEach { p ->
            p.mergedIntoUuid?.takeIf { it.isNotBlank() && it != p.uuid }?.let { aliases[p.uuid] = it }
        }
        fun resolvePerson(uuid: String): String {
            var cur = uuid
            var guard = 0
            while (guard++ < 32) {
                val next = aliases[cur] ?: return cur
                if (next == cur) return cur
                cur = next
            }
            return cur
        }

        // Scope filters.
        val teamImportScope = if (incoming.sourceRole == "TEAM") incoming.sourceAssignedLocationUuid else null
        val attendanceAllowedLocation = localAssignedLocationUuid?.takeIf { currentRole == "TEAM" }
            ?: teamImportScope

        // Gatherings (exclude tombstones? keep tombstones for merge). Team files
        // are accepted only for their assigned location on main.
        val incomingGatherings = incoming.gatherings.filter { g ->
            if (incoming.sourceRole == "TEAM" && teamImportScope != null && g.locationUuid != teamImportScope) {
                stats.skipped++
                false
            } else true
        }
        val gatherings = mergeList(
            local.gatherings, incomingGatherings,
            uuid = { it.uuid },
            contentSame = { a, b -> locGatheringContent(a) == locGatheringContent(b) },
            label = "Gathering",
            stats = stats,
            addedCounter = { stats.addedGatherings++ },
            updatedCounter = { },
            now = nowMillis
        ) { g, vv -> g.copy(versionVector = vv) }

        val gatheringLocation = (local.gatherings + incoming.gatherings).associate { it.uuid to it.locationUuid }
        val locationNameByUuid = (local.locations + incoming.locations).associate { it.uuid to it.name }

        // People: ignore incoming active rows whose UUID was merged locally.
        val incomingPeopleFiltered = incoming.people.filter { p ->
            val resolved = resolvePerson(p.uuid)
            if (resolved != p.uuid) {
                stats.redirected++
                false
            } else true
        }
        val people = mergeList(
            local.people, incomingPeopleFiltered,
            uuid = { it.uuid },
            contentSame = { a, b -> personContent(a) == personContent(b) },
            label = "Person",
            stats = stats,
            addedCounter = { stats.addedPeople++ },
            updatedCounter = { stats.updatedPeople++ },
            now = nowMillis,
            onConflict = { existing, inc, res ->
                val locationNames = locationNameByUuid
                PersonConflictDiff.between(existing, inc, res.chooseIncoming) { uuid ->
                    locationNames[uuid] ?: uuid
                }?.let { stats.personConflicts += it }
            }
        ) { p, vv -> p.copy(versionVector = vv) }

        val tokensIncoming = incoming.qrTokens.map { t ->
            val resolved = resolvePerson(t.personUuid)
            if (resolved != t.personUuid) stats.redirected++
            t.copy(personUuid = resolved)
        }
        val qrTokens = mergeList(
            local.qrTokens, tokensIncoming,
            uuid = { it.token },
            contentSame = { a, b -> tokenContent(a) == tokenContent(b) },
            label = "QR token",
            stats = stats,
            addedCounter = { },
            updatedCounter = { },
            now = nowMillis
        ) { t, vv -> t.copy(versionVector = vv) }

        val locations = mergeList(
            local.locations, incoming.locations,
            uuid = { it.uuid }, contentSame = { a, b -> locationContent(a) == locationContent(b) },
            label = "Location", stats = stats, addedCounter = { }, updatedCounter = { }, now = nowMillis
        ) { x, vv -> x.copy(versionVector = vv) }

        val types = mergeList(
            local.gatheringTypes, incoming.gatheringTypes,
            uuid = { it.uuid }, contentSame = { a, b -> typeContent(a) == typeContent(b) },
            label = "Gathering type", stats = stats, addedCounter = { }, updatedCounter = { }, now = nowMillis
        ) { x, vv -> x.copy(versionVector = vv) }

        // Attendance: resolve person aliases + canonical deterministic id,
        // dedupe natural-key duplicates within the incoming file, then merge.
        val incomingAttendanceCanonical = mutableMapOf<String, AttendanceRecord>()
        for (raw in incoming.attendance) {
            val personUuid = resolvePerson(raw.personUuid)
            if (personUuid != raw.personUuid) stats.redirected++
            val requiredLocation = attendanceAllowedLocation
            if (requiredLocation != null &&
                gatheringLocation[raw.gatheringUuid] != null &&
                gatheringLocation[raw.gatheringUuid] != requiredLocation
            ) {
                stats.skipped++
                continue
            }
            val canonicalUuid = SyncIds.attendanceUuid(personUuid, raw.gatheringUuid)
            val normalized = raw.copy(uuid = canonicalUuid, personUuid = personUuid)
            val prev = incomingAttendanceCanonical[canonicalUuid]
            if (prev == null) {
                incomingAttendanceCanonical[canonicalUuid] = normalized
            } else {
                val res = VersionMerge.decide(
                    meta(prev), meta(normalized), attendanceContent(prev) == attendanceContent(normalized), nowMillis
                )
                val winner = if (res.chooseIncoming) normalized else prev
                if (res.isConflict) stats.conflicts += "Attendance: ${res.reason}"
                incomingAttendanceCanonical[canonicalUuid] =
                    winner.copy(versionVector = VersionVector.encode(res.joinedVersionVector))
            }
        }
        val localAttendanceMap = local.attendance.associateBy { it.uuid }.toMutableMap()
        val addedAttendanceIds = mutableListOf<String>()
        var newAttCount = 0
        var updAttCount = 0
        var remAttCount = 0

        for ((uuid, inc) in incomingAttendanceCanonical) {
            val existing = localAttendanceMap[uuid]
            if (existing == null) {
                localAttendanceMap[uuid] = inc
                addedAttendanceIds += uuid
                newAttCount++
                continue
            }
            val same = attendanceContent(existing) == attendanceContent(inc)
            // Old-epoch team files must not revive locally deleted records.
            val blockedRevival = oldEpochTeamFile && existing.deletedAt != null && inc.deletedAt == null
            if (blockedRevival) {
                stats.skipped++
                stats.warnings += "Kept a deleted attendance record; old-epoch file tried to revive it."
                continue
            }
            val res = VersionMerge.decide(meta(existing), meta(inc), same, nowMillis)
            val winner = if (res.chooseIncoming) inc else existing
            val updated = winner.copy(versionVector = VersionVector.encode(res.joinedVersionVector))
            if (!same) {
                if (res.isConflict) stats.conflicts += "Attendance: ${res.reason}"
                if (res.chooseIncoming) updAttCount++
                if (inc.deletedAt != null && existing.deletedAt == null && res.chooseIncoming) remAttCount++
            }
            localAttendanceMap[uuid] = updated
        }
        // Also merge local attendance whose people were aliased by a prior combine.
        val attendance = localAttendanceMap.values.sortedBy { it.uuid }

        val mergedEpoch = when {
            currentRole == "TEAM" && incoming.sourceRole == "MAIN" -> incomingEpoch ?: localEpochEff
            incomingEpoch != null && localEpochEff == null -> incomingEpoch
            else -> localEpochEff
        }
        val merged = SyncPayload(
            sourceDeviceId = incoming.sourceDeviceId,
            sourceDeviceName = incoming.sourceDeviceName,
            sourceRole = incoming.sourceRole,
            sourceAssignedLocationUuid = incoming.sourceAssignedLocationUuid,
            syncEpoch = mergedEpoch,
            locations = locations,
            gatheringTypes = types,
            people = people,
            qrTokens = qrTokens,
            gatherings = gatherings,
            attendance = attendance
        )
        val duplicates = duplicateCandidates(people)
        val summary = SyncSummary(
            sourceName = incoming.sourceDeviceName.ifBlank { incoming.sourceDeviceId.take(8) },
            sourceRole = incoming.sourceRole,
            addedPeople = stats.addedPeople,
            updatedPeople = stats.updatedPeople,
            addedAttendance = newAttCount,
            updatedAttendance = updAttCount,
            removedAttendance = remAttCount,
            addedGatherings = stats.addedGatherings,
            skippedOutsideLocation = stats.skipped,
            redirectedFromMergedPeople = stats.redirected,
            conflicts = stats.conflicts.toList(),
            personConflicts = stats.personConflicts.toList(),
            warnings = stats.warnings.toList(),
            duplicateCount = duplicates.size,
            epochMismatch = epochMismatch,
            requiresBaselineRefresh = requiresBaselineRefresh,
            oldEpochTeamFile = oldEpochTeamFile
        )
        return SyncMergeOutcome(merged, summary, duplicates, incoming)
    }

    /** Result for a team baseline refresh: replace synced data with main snapshot. */
    fun baselineRefreshData(incoming: SyncPayload, assignedLocationUuid: String?): SyncPayload {
        val allowedGatherings = incoming.gatherings.filter {
            assignedLocationUuid == null || it.locationUuid == assignedLocationUuid || it.deletedAt != null
        }
        val allowedIds = incoming.gatherings.filter {
            assignedLocationUuid == null || it.locationUuid == assignedLocationUuid
        }.map { it.uuid }.toSet()
        return incoming.copy(
            syncEpoch = incoming.syncEpoch,
            gatherings = allowedGatherings,
            attendance = incoming.attendance.filter { it.gatheringUuid in allowedIds }
        )
    }

    private fun <T> mergeList(
        local: List<T>,
        incoming: List<T>,
        uuid: (T) -> String,
        contentSame: (T, T) -> Boolean,
        label: String,
        stats: Stats,
        addedCounter: () -> Unit,
        updatedCounter: () -> Unit,
        now: Long,
        onConflict: ((T, T, MergeResolution) -> Unit)? = null,
        applyVv: (T, String) -> T
    ): List<T> {
        val byId = local.associateBy(uuid).toMutableMap()
        val order = local.map(uuid).toMutableList()
        for (inc in incoming) {
            val id = uuid(inc)
            val existing = byId[id]
            if (existing == null) {
                byId[id] = inc
                order += id
                addedCounter()
                continue
            }
            val same = contentSame(existing, inc)
            val res = VersionMerge.decide(metaOf(existing, metaForT = null), meta(inc), same, now)
            val winner = if (res.chooseIncoming) inc else existing
            byId[id] = applyVv(winner, VersionVector.encode(res.joinedVersionVector))
            if (!same) {
                if (res.isConflict) {
                    if (onConflict != null) onConflict(existing, inc, res)
                    else stats.conflicts += "$label: ${res.reason}"
                }
                if (res.chooseIncoming) updatedCounter()
            }
        }
        return order.mapNotNull { byId[it] }
    }

    // Overload-free metadata helpers (entity specific through reflection-free wrappers).
    private fun <T> metaOf(value: T, metaForT: Any?): VersionedMeta = when (value) {
        is Location -> meta(value)
        is GatheringType -> meta(value)
        is Person -> meta(value)
        is PersonQrToken -> meta(value)
        is Gathering -> meta(value)
        is AttendanceRecord -> meta(value)
        else -> VersionedMeta(emptyMap(), 0L, "", null)
    }

    private fun <T> meta(value: T): VersionedMeta = when (value) {
        is Location -> VersionedMeta(value.versionMap, value.updatedAt, value.updatedByDevice, value.deletedAt)
        is GatheringType -> VersionedMeta(value.versionMap, value.updatedAt, value.updatedByDevice, value.deletedAt)
        is Person -> VersionedMeta(value.versionMap, value.updatedAt, value.updatedByDevice, value.deletedAt)
        is PersonQrToken -> VersionedMeta(value.versionMap, value.updatedAt, value.updatedByDevice, value.deletedAt)
        is Gathering -> VersionedMeta(value.versionMap, value.updatedAt, value.updatedByDevice, value.deletedAt)
        is AttendanceRecord -> VersionedMeta(value.versionMap, value.updatedAt, value.updatedByDevice, value.deletedAt)
        else -> VersionedMeta(emptyMap(), 0L, "", null)
    }

    private fun locationContent(x: Location) = x.copy(updatedAt = 0, updatedByDevice = "", versionVector = "")
    private fun typeContent(x: GatheringType) = x.copy(updatedAt = 0, updatedByDevice = "", versionVector = "")
    private fun personContent(x: Person) = x.copy(updatedAt = 0, updatedByDevice = "", versionVector = "")
    private fun tokenContent(x: PersonQrToken) = x.copy(updatedAt = 0, updatedByDevice = "", versionVector = "")
    private fun locGatheringContent(x: Gathering) = x.copy(updatedAt = 0, updatedByDevice = "", versionVector = "")
    private fun attendanceContent(x: AttendanceRecord) = x.copy(updatedAt = 0, updatedByDevice = "", versionVector = "")

    /** Likely duplicate people among active, non-deleted records (never auto-combined). */
    fun duplicateCandidates(people: List<Person>): List<Pair<Person, Person>> {
        val active = people.filter { it.deletedAt == null }.sortedBy { it.name.lowercase() }
        val pairs = mutableListOf<Pair<Person, Person>>()
        fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
        for (i in active.indices) {
            for (j in i + 1 until active.size) {
                val a = active[i]; val b = active[j]
                val sameName = norm(a.name) == norm(b.name)
                val samePhone = a.phone.trim().isNotBlank() && a.phone.trim() == b.phone.trim()
                val sameBirth = sameName && a.birthdateEpochDay != null && a.birthdateEpochDay == b.birthdateEpochDay
                if (sameName || samePhone) pairs += a to b
                else if (sameBirth) pairs += a to b
            }
        }
        return pairs
    }
}
