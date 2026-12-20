package ph.jiln.attendance.data

import java.security.SecureRandom
import java.util.Base64

/**
 * Random per-member QR credentials.
 *
 * A token is 16 bytes from [SecureRandom], URL-safe Base64 without padding
 * (22 characters: A–Z, a–z, 0–9, '-', '_'). It carries no name, profile,
 * phone, or database id — anyone holding a printed card learns nothing
 * beyond the token itself, and regenerating the token instantly retires
 * every previously printed card for that member.
 *
 * The QR payload is "JILN1:<token>". The prefix keeps the door scanner from
 * reacting to unrelated QR codes (shirts, posters, other apps' codes).
 *
 * Pure JVM (java.util) so token format/payload logic is unit-testable.
 */
object QrTokens {

    const val PAYLOAD_PREFIX = "JILN1:"
    const val TOKEN_BYTES = 16
    const val TOKEN_LENGTH = 22

    private val tokenRegex = Regex("^[A-Za-z0-9_-]{16,64}$")

    private val secureRandom = SecureRandom()

    /** Generates a fresh random token (128 bits of entropy). */
    fun generate(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** Returns the canonical stored token for [raw], or null when invalid. */
    fun validTokenOrNull(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.startsWith(PAYLOAD_PREFIX)) {
            trimmed.removePrefix(PAYLOAD_PREFIX).trim()
        } else {
            trimmed
        }
        return candidate.takeIf { tokenRegex.matches(it) }
    }

    fun isValid(raw: String?): Boolean = validTokenOrNull(raw) != null

    /** Full QR payload for a stored [token] (must already be valid). */
    fun payloadFor(token: String): String {
        val valid = validTokenOrNull(token)
            ?: throw IllegalArgumentException("Cannot build a QR payload from an invalid token.")
        return PAYLOAD_PREFIX + valid
    }

    /**
     * Extracts the stored token from scanned QR text, or null when the text
     * is not a JILN check-in code (wrong prefix or malformed token).
     */
    fun tokenFromPayload(payload: String?): String? {
        val trimmed = payload?.trim().orEmpty()
        if (!trimmed.startsWith(PAYLOAD_PREFIX)) return null
        return validTokenOrNull(trimmed.removePrefix(PAYLOAD_PREFIX))
    }
}
