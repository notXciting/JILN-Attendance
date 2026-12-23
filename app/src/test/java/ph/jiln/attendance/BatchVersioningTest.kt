package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.BatchVersioning
import ph.jiln.attendance.data.VersionVector

/** R8: one counter bump for a bulk mark, applied safely to every record. */
class BatchVersioningTest {

    @Test
    fun freshRecordGetsTheBatchCounter() {
        assertEquals(
            mapOf("dev-a" to 5L),
            BatchVersioning.vectorFor(emptyMap(), "dev-a", 5L)
        )
    }

    @Test
    fun existingVectorKeepsOtherDevicesAndTakesTheBatchCounter() {
        assertEquals(
            mapOf("dev-a" to 5L, "dev-b" to 2L),
            BatchVersioning.vectorFor(mapOf("dev-a" to 1L, "dev-b" to 2L), "dev-a", 5L)
        )
    }

    @Test
    fun aHigherExistingComponentIsNeverLowered() {
        // The record already saw dev-a:9; a batch counter of 5 must not shrink it.
        assertEquals(
            mapOf("dev-a" to 9L),
            BatchVersioning.vectorFor(mapOf("dev-a" to 9L), "dev-a", 5L)
        )
    }

    @Test
    fun resultAlwaysDominatesThePreviousVector() {
        val existing = mapOf("dev-a" to 3L, "dev-b" to 7L)
        val next = BatchVersioning.vectorFor(existing, "dev-a", 4L)
        assertTrue(VersionVector.dominates(next, existing))
        assertEquals(7L, next["dev-b"])
    }
}
