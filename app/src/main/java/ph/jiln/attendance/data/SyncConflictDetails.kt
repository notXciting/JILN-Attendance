package ph.jiln.attendance.data

import java.time.LocalDate

/** One person field whose values differ between the local and incoming copy. */
data class PersonFieldConflict(
    val field: String,
    val kept: String,
    val lost: String
)

/** A person whose local and incoming copies conflict, with the resolved outcome. */
data class PersonConflict(
    val personUuid: String,
    val personName: String,
    val keptIncoming: Boolean,
    val fields: List<PersonFieldConflict>
) {
    /** Dialog-friendly lines: the person's name, then keep/lose per field. */
    fun describeLines(): List<String> = buildList {
        add("\u2022 $personName")
        fields.forEach { add("    ${it.field}: keep \"${it.kept}\" \u00b7 lose \"${it.lost}\"") }
    }
}

/**
 * Field-level detail for a person record conflict. The merge rule is
 * unchanged (one whole record wins by version vector, then clock rule);
 * this only explains the outcome before the user applies the import.
 */
object PersonConflictDiff {

    fun between(
        local: Person,
        incoming: Person,
        keepIncoming: Boolean,
        locationName: (String) -> String = { it }
    ): PersonConflict? {
        val keptValues = values(if (keepIncoming) incoming else local, locationName)
        val lostValues = values(if (keepIncoming) local else incoming, locationName).toMap()
        val fields = keptValues.mapNotNull { (field, kept) ->
            val lost = lostValues.getValue(field)
            if (kept == lost) null else PersonFieldConflict(field, kept, lost)
        }
        if (fields.isEmpty()) return null
        val keptPerson = if (keepIncoming) incoming else local
        return PersonConflict(
            personUuid = keptPerson.uuid,
            personName = keptPerson.name,
            keptIncoming = keepIncoming,
            fields = fields
        )
    }

    private fun values(person: Person, locationName: (String) -> String): List<Pair<String, String>> = listOf(
        "Name" to oneLine(person.name),
        "Phone" to person.phone.ifBlank { "None" },
        "Birthdate" to (person.birthdateEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "None"),
        "Age" to (person.manualAge?.toString() ?: "None"),
        "Gender" to (person.gender?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "None"),
        "Profile" to person.profileDisplayCode,
        "Status" to person.statusEnum.name.lowercase().replaceFirstChar { it.uppercase() },
        "Home location" to (person.homeLocationUuid?.let(locationName) ?: "None"),
        "Notes" to oneLine(person.notes).ifBlank { "None" },
        "Archived" to yesNo(person.isArchived),
        "Deleted" to yesNo(person.deletedAt != null),
        "Combined into" to (person.mergedIntoUuid ?: "None")
    )

    private fun yesNo(value: Boolean) = if (value) "Yes" else "No"

    private fun oneLine(value: String) = value.replace('\n', ' ').trim()
}
