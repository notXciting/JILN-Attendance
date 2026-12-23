package ph.jiln.attendance.data

/**
 * Version math for bulk edits that bump this device's counter once
 * (marking a whole gathering present used to write DataStore per person).
 */
object BatchVersioning {

    /**
     * Vector for one record updated in a batch: the existing vector with this
     * device's component raised to at least [counter]. A component is never
     * lowered, so the result always dominates the record's previous vector.
     */
    fun vectorFor(
        existing: Map<String, Long>,
        device: String,
        counter: Long
    ): Map<String, Long> {
        val own = maxOf(existing[device] ?: 0L, counter)
        return (existing + (device to own)).toSortedMap()
    }
}
