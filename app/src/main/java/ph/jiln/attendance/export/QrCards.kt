package ph.jiln.attendance.export

import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.QrTokens
import java.time.LocalDate

/**
 * Printable QR layouts on US Letter (612 × 792 pt). Every layout leaves a
 * scissor gap ([gapXPt] × [gapYPt]) between neighbouring cards so printed
 * sheets are easy to cut apart:
 * - [WALLET] ID cards, 3.5 × 2.25 in, 2 × 4 per page (8 per sheet)
 * - [ID_CARD_30] compact ID cards, 2.6 × 1 in, 3 × 10 per page (30 per sheet)
 * - [STICKER] stickers, 2.625 × 1 in, 3 × 10 per page (30 per sheet)
 *
 * Layouts are listed in display order; the ID cards screen builds its layout
 * picker from [entries] so a new layout only has to be added here.
 */
enum class QrCardLayout(
    val label: String,
    val fileLabel: String,
    val columns: Int,
    val rows: Int,
    val cardWidthPt: Float,
    val cardHeightPt: Float,
    val sizeText: String,
    val gapXPt: Float = 9f,
    val gapYPt: Float = 6f
) {
    WALLET(
        "ID cards", "ID_Cards", 2, 4, 252f, 162f, "3.5 × 2.25 in",
        gapXPt = 12f, gapYPt = 12f
    ),
    ID_CARD_30(
        "Compact ID cards", "ID_Cards_Compact", 3, 10, 189f, 72f, "2.6 × 1 in",
        gapXPt = 9f, gapYPt = 6f
    ),
    STICKER(
        "Stickers", "Stickers", 3, 10, 189f, 72f, "2.625 × 1 in",
        gapXPt = 9f, gapYPt = 6f
    );

    val perPage: Int get() = columns * rows

    /** Size and cards per page, e.g. "3.5 × 2.25 in · 8 per page". */
    val sizeLabel: String get() = "$sizeText · $perPage per page"

    /** Total width / height of the card grid on one page, gaps included. */
    val gridWidthPt: Float get() = cardWidthPt * columns + gapXPt * (columns - 1)
    val gridHeightPt: Float get() = cardHeightPt * rows + gapYPt * (rows - 1)

    fun pageCount(memberCount: Int): Int =
        if (memberCount <= 0) 1 else (memberCount + perPage - 1) / perPage
}

/** Everything needed to render/export one QR card PDF. Safe to keep in a route. */
data class QrExportSpec(
    val layout: QrCardLayout = QrCardLayout.WALLET,
    val profileFilter: Profile? = null,
    /** Explicitly chosen member UUIDs; null means every active member. */
    val memberUuids: Set<String>? = null,
    val asOf: LocalDate = LocalDate.now()
) {
    val fileName: String
        get() = "JILN_QR_${layout.fileLabel}_$asOf.pdf"
}

/** Person selection for QR printing: active only, optional either-check profile filter, A–Z. */
object QrCardSelection {

    fun select(people: List<Person>, spec: QrExportSpec): List<Person> =
        people
            .filter { !it.isArchived && it.deletedAt == null }
            .filter { spec.memberUuids == null || it.uuid in spec.memberUuids }
            .filter { spec.profileFilter == null || it.hasProfile(spec.profileFilter) }
            .sortedBy { it.name.lowercase() }

    /**
     * Selects people and pairs each with its primary usable token.
     * Existing token strings are used verbatim. A token that is deleted,
     * expired or malformed is not usable: the scanner would reject the card,
     * so it never becomes a printed card and the person is reported by
     * [withoutToken].
     */
    fun selectWithTokens(
        people: List<Person>,
        tokens: List<PersonQrToken>,
        spec: QrExportSpec,
        now: Long = System.currentTimeMillis()
    ): List<Pair<Person, String>> {
        val primaryByPerson = tokens
            .filter { it.deletedAt == null && (it.expiresAt == null || it.expiresAt > now) }
            .mapNotNull { row -> QrTokens.validTokenOrNull(row.token)?.let { row to it } }
            .groupBy { it.first.personUuid }
            .mapValues { (_, rows) ->
                (rows.firstOrNull { it.first.isPrimary } ?: rows.firstOrNull())?.second
            }
        return select(people, spec).mapNotNull { person ->
            primaryByPerson[person.uuid]?.let { person to it }
        }
    }

    /** Selected people who ended up with no usable token, so no card is printed for them. */
    fun withoutToken(selected: List<Person>, cards: List<Pair<Person, String>>): List<Person> {
        val printed = cards.mapTo(HashSet()) { it.first.uuid }
        return selected.filter { it.uuid !in printed }
    }
}

/** File and folder names for the one-PNG-per-member card export. */
object QrCardImageFiles {

    /** Folder under Exports/ that holds one image per member for [spec]. */
    fun folderName(spec: QrExportSpec): String = spec.fileName.removeSuffix(".pdf")

    /** Safe file-system name for a member (keeps letters, digits and spaces as _). */
    fun safeMemberName(name: String): String {
        val cleaned = name.trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')
        return cleaned.ifBlank { "Member" }
    }

    /** Image file name, numbered so cards stay in alphabetical order. */
    fun imageName(index: Int, person: Person): String =
        "%02d_%s.png".format(index + 1, safeMemberName(person.name))
}
