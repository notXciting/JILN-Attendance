package ph.jiln.attendance.data

import java.time.LocalDate

/**
 * The single owner of the member-profile rules.
 *
 * Primary profile
 * - **Birthdate present:** the primary check is derived from age (+ gender
 *   for the 36+ M/W split) via [DateUtils.suggestedProfile]. It is never a
 *   free choice, so a birthday crossing a band (12→13, 22→23, 35→36, …)
 *   moves the member automatically on the next normalization.
 * - **36+ with no gender:** derivation is impossible, so the current
 *   primary is kept (the form forces an explicit M/W choice before saving).
 * - **No birthdate:** nothing auto-adjusts — not even a manual age. The
 *   stored primary stands and age only powers the form's suggestion chip.
 *
 * Secondary profile
 * - Only FT (First Timer) or VISIT (Visitor), and only beside an age-band
 *   primary (M/W/YA/KKB/KIDS). A member whose primary is already FT/VISIT
 *   never carries a secondary.
 *
 * Legacy migration (v1 rows had a single profile)
 * - A legacy FT/VISIT member *with* a birthdate becomes the derived age
 *   profile as primary and keeps FT/VISIT as the secondary check — e.g. a
 *   30-year-old first-timer prints/counters as YA + FT.
 * - A legacy FT/VISIT member *without* a birthdate stays single-check;
 *   there is no safe way to invent the age profile.
 *
 * Every write path (add, edit, restore, startup, DB migration follow-up)
 * funnels through here so the rules can never drift between screens.
 * Pure JVM — unit-tested directly.
 */
object ProfileRules {

    /** The age-derived primary for [member] on [today], or null when not derivable. */
    fun derivedPrimary(member: Member, today: LocalDate): Profile? {
        val birthdateDay = member.birthdateEpochDay ?: return null
        val age = DateUtils.ageOn(DateUtils.fromEpochDay(birthdateDay), today)
        return DateUtils.suggestedProfile(age, member.genderEnum)
    }

    /** Sanitizes a requested secondary check against [primary]. */
    fun secondaryFor(primary: Profile, secondary: Profile?): Profile? {
        if (primary.isGuest) return null
        if (secondary == null || !secondary.isGuest) return null
        return if (secondary == primary) null else secondary
    }

    /**
     * Normalizes one member's profile fields (and ensures a valid QR token).
     * [generateToken] is injectable for deterministic tests.
     */
    fun normalize(
        member: Member,
        today: LocalDate,
        generateToken: () -> String = { QrTokens.generate() }
    ): Member {
        val originalPrimary = member.profileEnum
        val derived = derivedPrimary(member, today)

        val primary = when {
            derived != null -> derived
            // Birthdate present but not derivable (36+ / no gender, or any
            // other unresolved case): keep the stored primary untouched.
            // The edit form blocks saving until M/W is chosen explicitly.
            member.birthdateEpochDay != null -> originalPrimary
            // No birthdate: manual profile always stands.
            else -> originalPrimary
        }

        val secondaryCandidate = member.secondaryProfileEnum
            ?: if (derived != null && originalPrimary.isGuest) originalPrimary else null
        val secondary = secondaryFor(primary, secondaryCandidate)

        val token = QrTokens.validTokenOrNull(member.qrToken) ?: generateToken()

        return member.copy(
            profile = primary.code,
            secondaryProfile = secondary?.code,
            qrToken = token
        )
    }

    /**
     * Normalizes a whole list and guarantees token uniqueness across it:
     * the first member holding a valid token keeps it; later duplicates
     * (or missing/invalid tokens) receive freshly generated ones.
     */
    fun normalizeCollection(
        members: List<Member>,
        today: LocalDate,
        generateToken: () -> String = { QrTokens.generate() }
    ): List<Member> {
        val usedTokens = mutableSetOf<String>()
        return members.map { raw ->
            val normalized = normalize(raw, today, generateToken)
            var token = normalized.qrToken
            if (token == null || !usedTokens.add(token)) {
                var guard = 0
                do {
                    token = generateToken()
                    guard++
                } while (token in usedTokens && guard < 100)
                usedTokens.add(token)
            }
            normalized.copy(qrToken = token)
        }
    }
}
