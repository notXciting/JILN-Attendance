package ph.jiln.attendance.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Integrity checksum for backup files. When a backup is written the app adds
 * a top-level `"checksum": "sha256:<hex>"` computed over the canonical form
 * of the rest of the JSON document. On restore the checksum is recomputed and
 * a mismatch means the file was damaged or edited after it was written.
 *
 * Older backups (4.0 and before) have no checksum and still restore exactly
 * as before — the check is additive and backward compatible.
 *
 * Pure JVM (org.json + java.security), unit-tested on the JVM.
 */
object BackupChecksum {

    const val KEY = "checksum"
    const val PREFIX = "sha256:"

    /** Canonical text used for hashing: sorted object keys, no whitespace. */
    fun canonical(root: JSONObject): String = buildString {
        appendCanonical(root, this, isRoot = true)
    }

    /** Canonical SHA-256 of [root] ignoring any top-level checksum field. */
    fun compute(root: JSONObject): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(canonical(root).toByteArray(Charsets.UTF_8))
        return PREFIX + hash.toHex()
    }

    /** True when [expected] equals the checksum computed from [root]. */
    fun matches(root: JSONObject, expected: String): Boolean =
        expected.equals(compute(root), ignoreCase = true)

    private fun appendCanonical(value: Any?, out: StringBuilder, isRoot: Boolean = false) {
        when (value) {
            null, JSONObject.NULL -> out.append("null")
            is JSONObject -> {
                val keys = value.keys().asSequence().filter { !(isRoot && it == KEY) }.toList().sorted()
                out.append('{')
                keys.forEachIndexed { index, key ->
                    if (index > 0) out.append(',')
                    out.append(JSONObject.quote(key)).append(':')
                    appendCanonical(value.opt(key), out)
                }
                out.append('}')
            }
            is JSONArray -> {
                out.append('[')
                for (i in 0 until value.length()) {
                    if (i > 0) out.append(',')
                    appendCanonical(value.opt(i), out)
                }
                out.append(']')
            }
            is String -> out.append(JSONObject.quote(value))
            is Boolean -> out.append(if (value) "true" else "false")
            is Number -> out.append(numberText(value))
            else -> out.append(JSONObject.quote(value.toString()))
        }
    }

    private fun numberText(value: Number): String =
        if (value is Double || value is Float) {
            val d = value.toDouble()
            if (!d.isNaN() && !d.isInfinite() && d == Math.floor(d)) d.toLong().toString() else d.toString()
        } else value.toString()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
