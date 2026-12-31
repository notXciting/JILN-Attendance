package ph.jiln.attendance.data

/**
 * Likely duplicate people among active, non-deleted records (never
 * auto-combined). Merge 2.0 detection: normalized names (accents, spacing,
 * generational suffixes) and digit-normalized phone numbers.
 */
object DuplicateDetection {

    fun candidates(people: List<Person>): List<Pair<Person, Person>> {
        val active = people.filter { it.deletedAt == null }
            .sortedWith(compareBy({ MergeModel.normalizeName(it.name) }, { it.name.lowercase() }, { it.uuid }))
        val pairs = mutableListOf<Pair<Person, Person>>()
        for (i in active.indices) {
            for (j in i + 1 until active.size) {
                val a = active[i]
                val b = active[j]
                if (MergeModel.looksLikeDuplicate(a, b)) pairs += a to b
            }
        }
        return pairs
    }
}
