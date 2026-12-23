package ph.jiln.attendance.data

/** Likely duplicate people among active, non-deleted records (never auto-combined). */
object DuplicateDetection {

    fun candidates(people: List<Person>): List<Pair<Person, Person>> {
        val active = people.filter { it.deletedAt == null }.sortedBy { it.name.lowercase() }
        val pairs = mutableListOf<Pair<Person, Person>>()
        fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
        for (i in active.indices) {
            for (j in i + 1 until active.size) {
                val a = active[i]; val b = active[j]
                val sameName = norm(a.name) == norm(b.name)
                val samePhone = a.phone.trim().isNotBlank() && a.phone.trim() == b.phone.trim()
                val sameBirth = sameName && a.birthdateEpochDay != null && a.birthdateEpochDay == b.birthdateEpochDay
                if (sameName || samePhone) pairs += a to b
                else if (sameBirth) pairs += a to b
            }
        }
        return pairs
    }
}
