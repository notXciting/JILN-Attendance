package ph.jiln.attendance.data

enum class IntegritySeverity(val rank: Int) {
    ERROR(0),
    WARNING(1),
    INFO(2)
}

/** One finding from [DataIntegrity.inspect]. Pure data. */
data class IntegrityIssue(
    val code: String,
    val severity: IntegritySeverity,
    val title: String,
    val detail: String,
    val count: Int,
    val sampleNames: List<String> = emptyList()
)

/**
 * Pure read-only health check over the local database snapshot. It never
 * modifies data: Settings/Backups shows the findings and the coordinator
 * decides what (if anything) to repair.
 */
object DataIntegrity {

    fun isHealthy(issues: List<IntegrityIssue>): Boolean =
        issues.none { it.severity == IntegritySeverity.ERROR }

    fun inspect(
        locations: List<Location>,
        types: List<GatheringType>,
        people: List<Person>,
        tokens: List<PersonQrToken>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>,
        sampleLimit: Int = 5
    ): List<IntegrityIssue> {
        val issues = mutableListOf<IntegrityIssue>()
        val peopleByUuid = people.associateBy { it.uuid }
        val gatheringByUuid = gatherings.associateBy { it.uuid }
        val activePeople = people.filter { it.deletedAt == null }
        val activeGatherings = gatherings.filter { it.deletedAt == null }
        val activeTokens = tokens.filter { it.deletedAt == null }
        val activeAttendance = attendance.filter { it.deletedAt == null }
        val locationIds = locations.map { it.uuid }.toSet()
        val typeIds = types.map { it.uuid }.toSet()

        // 1. Attendance that points at a missing person.
        val danglingPerson = activeAttendance.filter { peopleByUuid[it.personUuid] == null }
        if (danglingPerson.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "attendance_dangling_person",
                severity = IntegritySeverity.ERROR,
                title = "Attendance for missing members",
                detail = "${danglingPerson.size} attendance mark(s) point at a member that no longer exists.",
                count = danglingPerson.size,
                sampleNames = danglingPerson.map { it.personUuid.take(8) }.distinct().take(sampleLimit)
            )
        }

        // 2. Attendance on a missing or deleted gathering.
        val badGathering = activeAttendance.filter { g ->
            val found = gatheringByUuid[g.gatheringUuid]
            found == null || found.deletedAt != null
        }
        if (badGathering.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "attendance_dangling_gathering",
                severity = IntegritySeverity.ERROR,
                title = "Attendance on missing gatherings",
                detail = "${badGathering.size} attendance mark(s) point at a gathering that was deleted or is missing.",
                count = badGathering.size,
                sampleNames = badGathering.map { it.gatheringUuid.take(8) }.distinct().take(sampleLimit)
            )
        }

        // 3. Active members without a usable QR token.
        val tokensByPerson = activeTokens.groupBy { it.personUuid }
        val missingToken = activePeople.filter { p ->
            p.mergedIntoUuid == null && !p.isArchived &&
                tokensByPerson[p.uuid].orEmpty().none { QrTokens.validTokenOrNull(it.token) != null }
        }
        if (missingToken.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "person_missing_token",
                severity = IntegritySeverity.WARNING,
                title = "Members without a QR code",
                detail = "${missingToken.size} active member(s) have no usable QR token. Regenerate on the member or restore from backup.",
                count = missingToken.size,
                sampleNames = missingToken.map { it.name }.take(sampleLimit)
            )
        }

        // 4. More than one active primary token for one person.
        val multiPrimary = tokensByPerson.filterValues { rows -> rows.count { it.isPrimary } > 1 }
        if (multiPrimary.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "person_multiple_primary_tokens",
                severity = IntegritySeverity.WARNING,
                title = "Members with more than one primary QR code",
                detail = "${multiPrimary.size} member(s) have multiple primary tokens. Printed cards may not match the current primary.",
                count = multiPrimary.size,
                sampleNames = multiPrimary.keys.mapNotNull { peopleByUuid[it]?.name }.take(sampleLimit)
            )
        }

        // 5. Active token pointing at a missing or deleted person.
        val orphanTokens = activeTokens.filter { t ->
            val p = peopleByUuid[t.personUuid]
            p == null || p.deletedAt != null
        }
        if (orphanTokens.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "token_orphaned",
                severity = IntegritySeverity.WARNING,
                title = "QR codes for missing members",
                detail = "${orphanTokens.size} active QR token(s) belong to a member that no longer exists.",
                count = orphanTokens.size,
                sampleNames = orphanTokens.map { it.personUuid.take(8) }.distinct().take(sampleLimit)
            )
        }

        // 6. Gatherings whose type or location is missing.
        val badGatheringRefs = activeGatherings.filter { g ->
            g.typeUuid !in typeIds || g.locationUuid !in locationIds
        }
        if (badGatheringRefs.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "gathering_missing_ref",
                severity = IntegritySeverity.ERROR,
                title = "Gatherings with missing type or location",
                detail = "${badGatheringRefs.size} gathering(s) point at a type or location that no longer exists.",
                count = badGatheringRefs.size,
                sampleNames = badGatheringRefs.map { it.title }.distinct().take(sampleLimit)
            )
        }

        // 7. Duplicate active member names.
        val duplicateNames = activePeople
            .filter { it.mergedIntoUuid == null && !it.isGuest }
            .groupBy { it.name.trim().lowercase() }
            .filter { it.key.isNotEmpty() && it.value.size > 1 }
        if (duplicateNames.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "duplicate_member_names",
                severity = IntegritySeverity.INFO,
                title = "Possible duplicate members",
                detail = "${duplicateNames.size} name(s) appear more than once. Open Members → Combine duplicates if they are the same person.",
                count = duplicateNames.size,
                sampleNames = duplicateNames.values.map { it.first().name }.take(sampleLimit)
            )
        }

        // 8. Attendance still attached to a merged alias.
        val aliasIds = people.filter { it.mergedIntoUuid != null }.map { it.uuid }.toSet()
        val aliasAttendance = activeAttendance.filter { it.personUuid in aliasIds }
        if (aliasAttendance.isNotEmpty()) {
            issues += IntegrityIssue(
                code = "attendance_on_merged_alias",
                severity = IntegritySeverity.WARNING,
                title = "Attendance on merged members",
                detail = "${aliasAttendance.size} attendance mark(s) still belong to a merged duplicate instead of the kept member.",
                count = aliasAttendance.size,
                sampleNames = aliasAttendance.map { it.personUuid }.distinct()
                    .mapNotNull { peopleByUuid[it]?.name }.take(sampleLimit)
            )
        }

        return issues.sortedWith(
            compareBy<IntegrityIssue> { it.severity.rank }.thenByDescending { it.count }.thenBy { it.code }
        )
    }
}
