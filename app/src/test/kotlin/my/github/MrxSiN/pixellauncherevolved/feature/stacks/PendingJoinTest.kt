package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingJoinTest {

    @Test
    fun joinsAtOnceWithoutSetupAndOnlyOnce() {
        val pending = PendingJoin(100).apply { expect(7, 0) }
        assertEquals(7, pending.added(1, false, 50))
        assertEquals(0, pending.added(2, false, 60))
    }

    @Test
    fun waitsForSetupToCloseHoweverLong() {
        val pending = PendingJoin(100).apply { expect(7, 0) }
        assertEquals(0, pending.added(1, true, 50))
        assertEquals(0, pending.added(2, false, 60))
        assertEquals(7, pending.added(1, false, 10_000))
    }

    @Test
    fun aCancelledSetupIsReplacedByTheNextPick() {
        val pending = PendingJoin(100).apply { expect(7, 0) }
        pending.added(1, true, 50)
        pending.expect(9, 1_000)
        assertEquals(9, pending.added(2, false, 1_050))
    }

    @Test
    fun aLateAddJoinsNothing() {
        val pending = PendingJoin(100).apply { expect(7, 0) }
        assertEquals(0, pending.added(1, false, 101))
    }
}
