package ph.jiln.attendance.data

import org.json.JSONObject

/**
 * JSON null-safe string read.
 *
 * Android's org.json returns the literal string "null" from `optString` when
 * the value is JSON null (the JVM reference library returns "" instead), so
 * `optString(key).ifBlank { null }` silently turns an absent optional value
 * into the string "null" on a phone. That broke sync aliases (a null
 * `mergedIntoUuid` became an alias to "null"), home locations, genders and
 * the sync epoch. Always use this for nullable string fields.
 */
internal fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).ifBlank { null }
