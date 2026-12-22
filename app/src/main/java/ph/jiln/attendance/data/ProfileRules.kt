package ph.jiln.attendance.data

import java.time.LocalDate

/**
 * The single owner of the person-profile rules (Phase 1: `Person` model).
 *
 * Primary (main) profile
 * - **Age known (birthdate or manual age) and status is MEMBER:** the
 *   primary check is derived from age (+ gender for the 36+ M/W split) via
 *   [DateUtils.suggestedProfile]. It is never a free choice, so a birthday
 *   crossing a band moves the person automatically on the next normalization.
 * - **GUEST status:** profile rules do not invent an age-band primary. The
 *   guest keeps FT/VISIT as its marker until promotion to MEMBER.
 * - **36+ with no gender:** derivation is impossible, so the current
 *   primary is kept (the form forces an explicit M/W choice before saving).
 * - **No age at all:** nothing auto-adjusts; the stored primary stands.
 *
 * Secondary (optional) profile
 * - Only FT (First Timer) or VISIT (Visitor), and only beside a main
 *   (age-band) primary. Guests never carry a secondary.
 *
 * QR tokens now live in [PersonQrToken], not on [Person]. Existing tokens
 * are preserved verbatim by [normalizeCollectionWithTokens]: valid existing
 * tokens are never regenerated; only missing/invalid/duplicate tokens gain
 * fresh values, and only for people who have none.
 *
 * Pure JVM — unit-tested directly.
 */
object ProfileRules {

    /** The age-derived primary for [person] on [today], or null when not derivable. */
    fun derivedPrimary(person: Person, today: LocalDate): Profile? {
        if (person.isGuest) return null
        val age = person.birthdateEpochDay?.let { DateUtils.ageOn(DateUtils.fromEpochDay(it), today) }
            ?: person.manualAge
        return DateUtils.suggestedProfile(age, person.genderEnum)
    }

    /** Sanitizes a requested secondary check against [primary]. */
    fun secondaryFor(primary: Profile, secondary: Profile?): Profile? {
        if (primary.isGuest) return null
        if (secondary == null || !secondary.isGuest) return null
        return if (secondary == primary) null else secondary
    }

    /**
     * Normalizes one person's profile fields. QR tokens are handled by
     * [normalizeCollectionWithTokens]; this function never touches tokens.
     */
    fun normalize(person: Person, today: LocalDate): Person {
        val originalPrimary = person.profileEnum
        val derived = derivedPrimary(person, today)

        val primary = when {
            person.isGuest -> originalPrimary
            derived != null -> derived
            // Age present but not derivable (36+ / no gender): keep the
            // stored primary untouched. The edit form blocks saving until
            // M/W is chosen explicitly.
            person.birthdateEpochDay != null || person.manualAge != null -> originalPrimary
            // No age at all: manual profile always stands.
            else -> originalPrimary
        }

        val secondaryCandidate = person.secondaryProfileEnum
            ?: if (!person.isGuest && derived != null && originalPrimary.isGuest) originalPrimary else null
        val secondary = secondaryFor(primary, secondaryCandidate)

        return person.copy(
            profile = primary.code,
            secondaryProfile = secondary?.code
        )
    }

    /**
     * Normalizes [people] and guarantees every active person has at least
     * one valid QR token, without changing any existing valid token.
     * [existingTokens] maps person uuid → its current active tokens
     * (token strings preserved exactly). Returns normalized people plus
     * the full token rows to persist (existing rows unchanged, new rows
     * only for people missing a valid token).
     */
    fun normalizeCollectionWithTokens(
        people: List<Person>,
        today: LocalDate,
        existingTokens: Map<String, List<PersonQrToken>>,
        now: Long = System.currentTimeMillis(),
        deviceId: String = LEGACY_DEVICE_ID,
        generateToken: () -> String = { QrTokens.generate() }
    ): Pair<List<Person>, List<PersonQrToken>> {
        val normalizedPeople = people.map { normalize(it, today) }
        val usedTokens = mutableSetOf<String>()
        val allTokens = mutableListOf<PersonQrToken>()

        // Keep every existing row whose token is still valid and first seen:
        // this preserves printed cards exactly.
        for (person in normalizedPeople) {
            val rows = existingTokens[person.uuid].orEmpty()
            var keptAny = false
            for (row in rows) {
                val valid = QrTokens.validTokenOrNull(row.token) ?: continue
                if (!usedTokens.add(valid)) continue
                allTokens += row.copy(token = valid, deletedAt = null)
                keptAny = true
            }
            if (!keptAny && person.deletedAt == null) {
                var token = generateToken()
                var guard = 0
                while (!usedTokens.add(token) && guard < 100) {
                    token = generateToken()
                    guard++
                }
                allTokens += PersonQrToken(
                    token = token,
                    personUuid = person.uuid,
                    isPrimary = true,
                    createdAt = now,
                    updatedAt = now,
                    updatedByDevice = deviceId,
                    versionVector = VersionVector.encode(mapOf(deviceId to 1L))
                )
            }
        }
        return normalizedPeople to allTokens
    }
}
