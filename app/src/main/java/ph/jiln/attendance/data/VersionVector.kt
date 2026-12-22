package ph.jiln.attendance.data

/**
 * Pure, UI-free version-vector helpers shared by local edits and (in later
 * phases) sync merging. Stored in Room as a compact text column:
 * "deviceA:3;deviceB:1" (keys sorted for stable output).
 *
 * Higher counters alone never win: a record only wins when its vector
 * dominates the other. Concurrent vectors are resolved explicitly by
 * [VersionMerge].
 */
object VersionVector {

    const val FUTURE_TOLERANCE_MILLIS: Long = 5L * 60L * 1000L

    fun encode(vector: Map<String, Long>): String =
        vector.toSortedMap().entries
            .filter { it.value > 0L }
            .joinToString(";") { "${it.key}:${it.value}" }

    fun decode(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<String, Long>()
        for (part in raw.split(';')) {
            val idx = part.lastIndexOf(':')
            if (idx <= 0 || idx >= part.length - 1) continue
            val key = part.substring(0, idx).trim()
            val value = part.substring(idx + 1).trim().toLongOrNull() ?: continue
            if (key.isNotEmpty() && value > 0L) result[key] = value
        }
        return result
    }

    /** A dominates B when every component of A is at least B's. */
    fun dominates(a: Map<String, Long>, b: Map<String, Long>): Boolean {
        val keys = a.keys + b.keys
        return keys.all { (a[it] ?: 0L) >= (b[it] ?: 0L) }
    }

    fun join(a: Map<String, Long>, b: Map<String, Long>): Map<String, Long> {
        val result = a.toMutableMap()
        for ((key, value) in b) {
            result[key] = maxOf(result[key] ?: 0L, value)
        }
        return result.toSortedMap()
    }

    fun relation(local: Map<String, Long>, incoming: Map<String, Long>): VersionRelation {
        val localDominates = dominates(local, incoming)
        val incomingDominates = dominates(incoming, local)
        return when {
            localDominates && incomingDominates -> VersionRelation.EQUAL
            incomingDominates -> VersionRelation.INCOMING_NEWER
            localDominates -> VersionRelation.LOCAL_NEWER
            else -> VersionRelation.CONCURRENT
        }
    }
}

enum class VersionRelation {
    EQUAL,
    INCOMING_NEWER,
    LOCAL_NEWER,
    CONCURRENT
}

/** Metadata needed to compare two versions of one synced record. */
data class VersionedMeta(
    val versionVector: Map<String, Long>,
    val updatedAt: Long,
    val updatedByDevice: String,
    val deletedAt: Long? = null
)

data class MergeResolution(
    val chooseIncoming: Boolean,
    val joinedVersionVector: Map<String, Long>,
    val isConflict: Boolean,
    val reason: String? = null
)

object VersionMerge {

    /**
     * Decides which side wins for one record.
     * - Causal winners (dominating vector) win automatically.
     * - Concurrent records with identical content join silently.
     * - Other concurrent conflicts resolve by the clock rule and are reported.
     *
     * Clock rule: a timestamp is distrusted only when it is in the future
     * beyond [toleranceMillis]. File export/import delay is irrelevant — an
     * old timestamp imported a week later is still trusted.
     */
    fun decide(
        local: VersionedMeta,
        incoming: VersionedMeta,
        identicalContent: Boolean,
        nowMillis: Long,
        toleranceMillis: Long = VersionVector.FUTURE_TOLERANCE_MILLIS
    ): MergeResolution {
        val relation = VersionVector.relation(local.versionVector, incoming.versionVector)
        return when (relation) {
            VersionRelation.INCOMING_NEWER -> MergeResolution(
                chooseIncoming = true,
                joinedVersionVector = incoming.versionVector,
                isConflict = false
            )

            VersionRelation.LOCAL_NEWER -> MergeResolution(
                chooseIncoming = false,
                joinedVersionVector = local.versionVector,
                isConflict = false
            )

            VersionRelation.EQUAL -> {
                if (identicalContent) {
                    MergeResolution(
                        chooseIncoming = false,
                        joinedVersionVector = local.versionVector,
                        isConflict = false
                    )
                } else {
                    resolveConcurrent(local, incoming, nowMillis, toleranceMillis)
                }
            }

            VersionRelation.CONCURRENT -> {
                if (identicalContent) {
                    // Same attendance mark / same seeded location content:
                    // join vectors silently, not a conflict.
                    MergeResolution(
                        chooseIncoming = false,
                        joinedVersionVector = VersionVector.join(
                            local.versionVector, incoming.versionVector
                        ),
                        isConflict = false
                    )
                } else {
                    resolveConcurrent(local, incoming, nowMillis, toleranceMillis)
                }
            }
        }
    }

    private fun resolveConcurrent(
        local: VersionedMeta,
        incoming: VersionedMeta,
        nowMillis: Long,
        toleranceMillis: Long
    ): MergeResolution {
        val joined = VersionVector.join(local.versionVector, incoming.versionVector)
        val localTrusted = isTrusted(local.updatedAt, nowMillis, toleranceMillis)
        val incomingTrusted = isTrusted(incoming.updatedAt, nowMillis, toleranceMillis)

        val (chooseIncoming, reason) = when {
            localTrusted && !incomingTrusted ->
                false to "incoming timestamp is in the future beyond tolerance"

            !localTrusted && incomingTrusted ->
                true to "local timestamp is in the future beyond tolerance"

            localTrusted && incomingTrusted -> {
                when {
                    incoming.updatedAt > local.updatedAt ->
                        true to "incoming has the newer timestamp"
                    local.updatedAt > incoming.updatedAt ->
                        false to "local has the newer timestamp"
                    else -> tieBreak(local, incoming)
                }
            }

            else -> tieBreak(local, incoming)
        }
        return MergeResolution(
            chooseIncoming = chooseIncoming,
            joinedVersionVector = joined,
            isConflict = true,
            reason = reason
        )
    }

    private fun tieBreak(
        local: VersionedMeta,
        incoming: VersionedMeta
    ): Pair<Boolean, String> {
        val localDeleted = local.deletedAt != null
        val incomingDeleted = incoming.deletedAt != null
        if (localDeleted != incomingDeleted) {
            // Equal-time delete vs edit: tombstone wins so a deletion is not
            // accidentally undone by a stale-style concurrent edit.
            return if (incomingDeleted) {
                true to "equal-time delete wins (incoming tombstone)"
            } else {
                false to "equal-time delete wins (local tombstone)"
            }
        }
        return if (incoming.updatedByDevice > local.updatedByDevice) {
            true to "tie-break by device id (incoming)"
        } else {
            false to "tie-break by device id (local)"
        }
    }

    private fun isTrusted(timestamp: Long, nowMillis: Long, toleranceMillis: Long): Boolean =
        timestamp <= nowMillis + toleranceMillis
}
