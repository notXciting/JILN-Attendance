package ph.jiln.attendance.data

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Wave 1.7 — App lock, privacy mode and safe defaults. Everything here is
 * pure JVM (no Android types) so the lock rules, PIN verifier, recovery code,
 * privacy masking and password strength are unit-tested without a device.
 */
enum class LockTimeout(val label: String, val millis: Long) {
    IMMEDIATE("Immediately", 0L),
    ONE_MINUTE("After 1 minute", 60_000L),
    FIVE_MINUTES("After 5 minutes", 300_000L),
    NEVER("Only on cold start", -1L);

    companion object {
        fun fromName(name: String?): LockTimeout =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: IMMEDIATE
    }
}

/**
 * Salted PBKDF2-HMAC-SHA256 verifier for the app PIN and the recovery code.
 * Only the "salt:iterations:hash" verifier is stored, and it is itself wrapped
 * by [SecretStore] before it touches DataStore. The plain PIN is never saved.
 */
object PinVerifier {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8
    const val ITERATIONS = 60_000
    private const val KEY_BITS = 256

    /** A PIN is 4–8 digits; anything else is rejected before hashing. */
    fun isAcceptable(pin: String): Boolean =
        pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it in '0'..'9' }

    fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return hex(bytes)
    }

    fun hash(secret: String, saltHex: String, iterations: Int = ITERATIONS): String {
        val spec = PBEKeySpec(secret.toCharArray(), fromHex(saltHex), iterations, KEY_BITS)
        val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return hex(derived)
    }

    /** The storable verifier for [secret]: "salt:iterations:hash". */
    fun wrap(secret: String, saltHex: String = newSalt(), iterations: Int = ITERATIONS): String =
        "$saltHex:$iterations:${hash(secret, saltHex, iterations)}"

    /** Constant-time check of [secret] against a stored verifier. */
    fun verify(secret: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 3) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations < 1) return false
        return constantTimeEquals(hash(secret, parts[0], iterations), parts[2])
    }

    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    internal fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    private fun fromHex(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "salt must be even-length hex" }
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

/**
 * A one-time recovery code shown to the user once and stored only as a salted
 * hash. Uses an alphabet without look-alikes (no I, O, 0, 1) and groups the
 * characters 4-4-4 so it is easy to write down.
 */
object RecoveryCode {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val LENGTH = 12

    fun generate(random: java.util.Random = SecureRandom()): String {
        val sb = StringBuilder(LENGTH)
        repeat(LENGTH) { sb.append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        return sb.toString()
    }

    /** Uppercases and drops anything that is not a code character. */
    fun normalize(input: String): String {
        val upper = input.uppercase(Locale.ROOT)
        return upper.filter { it in ALPHABET }
    }

    fun format(code: String): String = normalize(code).chunked(4).joinToString("-")

    fun wrap(code: String): String = PinVerifier.wrap(normalize(code))

    fun verify(input: String, stored: String): Boolean {
        val norm = normalize(input)
        return norm.length == LENGTH && PinVerifier.verify(norm, stored)
    }
}

/** When the app should ask for the PIN again. Pure rules, no clock reads. */
object AppLockRules {

    /**
     * Cold start decision. IMMEDIATE and NEVER ("Only on cold start") always
     * lock on a fresh start. A timed option (1 or 5 minutes) locks only when
     * the app has been out of use for at least that long since it was last
     * unlocked or backgrounded ([lastActiveMillis], persisted across process
     * restarts), so closing and reopening quickly does not lock early.
     */
    fun lockedOnLaunch(
        enabled: Boolean,
        hasPin: Boolean,
        timeout: LockTimeout = LockTimeout.IMMEDIATE,
        lastActiveMillis: Long? = null,
        nowMillis: Long = 0L
    ): Boolean {
        if (!enabled || !hasPin) return false
        return when (timeout) {
            LockTimeout.IMMEDIATE, LockTimeout.NEVER -> true
            else -> lastActiveMillis == null || nowMillis - lastActiveMillis >= timeout.millis
        }
    }

    /**
     * Resume after the app spent time in the background since [leftAtMillis].
     * IMMEDIATE locks every time; the timed options only lock once away long
     * enough; NEVER only locks on cold start (see [lockedOnLaunch]).
     */
    fun shouldLockOnResume(
        enabled: Boolean,
        timeout: LockTimeout,
        leftAtMillis: Long?,
        nowMillis: Long
    ): Boolean {
        if (!enabled) return false
        if (leftAtMillis == null) return false
        return when (timeout) {
            LockTimeout.NEVER -> false
            LockTimeout.IMMEDIATE -> true
            else -> nowMillis - leftAtMillis >= timeout.millis
        }
    }
}

/** Privacy mode: masks contact details until the user taps to reveal them. */
object PrivacyMask {
    private const val BULLET = "\u2022"
    const val REVEAL_LABEL = "Show contact"

    /** "+63 917 123 4567" -> "•••• 4567"; short or empty numbers hide fully. */
    fun phone(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 7) return BULLET.repeat(4)
        return BULLET.repeat(4) + " " + digits.takeLast(4)
    }

    /** Notes are hidden completely while privacy mode is on. */
    fun note(raw: String): String = if (raw.isBlank()) "" else BULLET.repeat(6)
}

/** Strength of a backup password or passphrase (backup password UX, 1.7). */
enum class PasswordStrength(val label: String) {
    TOO_SHORT("Too short"),
    WEAK("Weak"),
    FAIR("Fair"),
    GOOD("Good"),
    STRONG("Strong");

    val isStrong: Boolean get() = this == GOOD || this == STRONG
}

object PasswordStrengthRules {
    const val MIN_LENGTH = 8
    private val COMMON = listOf(
        "password", "123456", "qwerty", "iloveyou", "admin", "letmein",
        "welcome", "jiln", "church", "god", "faith", "amen"
    )

    fun of(password: String): PasswordStrength {
        if (password.length < MIN_LENGTH) return PasswordStrength.TOO_SHORT
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        var score = (classes - 1).coerceAtLeast(0)
        score += when {
            password.length >= 18 -> 2
            password.length >= 12 -> 1
            else -> 0
        }
        // A dash- or space-separated passphrase is rated on its overall
        // length, not on character classes: several words separated by
        // punctuation are already hard to guess.
        val separators = password.count { !it.isLetterOrDigit() }
        if (separators >= 3 && password.length >= 16) score += 2
        if (separators >= 3 && password.length >= 22) score += 1
        val lower = password.lowercase(Locale.ROOT)
        if (COMMON.any { lower.contains(it) }) score -= 2
        if (password.all { it.isDigit() }) score -= 3
        return when {
            score >= 4 -> PasswordStrength.STRONG
            score == 3 -> PasswordStrength.GOOD
            score == 2 -> PasswordStrength.FAIR
            else -> PasswordStrength.WEAK
        }
    }
}

/** Builds a memorable passphrase locally; nothing leaves the device. */
object PassphraseGenerator {
    val WORDS: List<String> = listOf(
        "amber", "anchor", "basket", "beacon", "bell", "bless", "branch", "bread",
        "bridge", "bright", "brook", "candle", "cedar", "cheer", "clay", "clean",
        "clear", "cloud", "corn", "crown", "dawn", "deer", "dove", "dream",
        "drum", "eagle", "earth", "elder", "faith", "feast", "field", "fire",
        "flame", "flock", "flour", "fold", "friend", "fruit", "garden", "gentle",
        "gift", "glad", "glass", "gold", "grace", "grain", "grape", "green",
        "harbor", "harvest", "haven", "heart", "hills", "home", "honest", "hope",
        "house", "ivory", "jar", "joy", "keep", "kind", "lamp", "lantern",
        "leaf", "light", "lily", "line", "lion", "listen", "little", "lodge",
        "maple", "meadow", "mercy", "milk", "morning", "moss", "music", "nest",
        "north", "oak", "oasis", "olive", "open", "orchard", "palm", "pass",
        "path", "peace", "pearl", "pines", "plain", "praise", "pray", "pride",
        "quiet", "rain", "raise", "river", "road", "rock", "root", "rose",
        "safe", "salt", "seed", "serve", "share", "sheep", "shelter", "shine",
        "ship", "shore", "silver", "sing", "sky", "snow", "soft", "song",
        "south", "spark", "spring", "star", "stay", "stone", "strong", "sun",
        "sweet", "table", "thank", "tide", "tower", "tree", "trust", "truth",
        "vine", "warm", "water", "wave", "wheat", "white", "wide", "wind",
        "wing", "wise", "wood", "word", "work", "yard", "yield", "zeal"
    )

    fun generate(
        words: Int = 5,
        separator: String = "-",
        random: java.util.Random = SecureRandom()
    ): String = (0 until words.coerceAtLeast(1)).joinToString(separator) {
        WORDS[random.nextInt(WORDS.size)]
    }
}

/**
 * What the shipped app may ask for. CAMERA is the only required permission
 * (door QR scanning); biometrics/notifications are opt-in and INTERNET is
 * never declared. The manifest test enforces this.
 */
object AppPermissions {
    const val CAMERA = "android.permission.CAMERA"
    const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
    const val USE_BIOMETRIC = "android.permission.USE_BIOMETRIC"
    const val USE_FINGERPRINT = "android.permission.USE_FINGERPRINT"
    const val INTERNET = "android.permission.INTERNET"
    const val ACCESS_NETWORK_STATE = "android.permission.ACCESS_NETWORK_STATE"

    /** Declared by libraries (biometric) for app lock; never required to run. */
    val OPT_IN = setOf(USE_BIOMETRIC, USE_FINGERPRINT, POST_NOTIFICATIONS)

    val FORBIDDEN = setOf(INTERNET, ACCESS_NETWORK_STATE)

    fun isAllowed(permission: String): Boolean = permission == CAMERA || permission in OPT_IN
}
