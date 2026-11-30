package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** VAL-PLAT-007: the real nw_path_monitor reports the simulator's network as usable. */
class ConnectivityIosTest {
    @Test
    fun reportsOnlineOnTheNetworkedSimulatorWithinFiveSeconds() = runBlocking {
        val connectivity = Connectivity(Unit)
        try {
            val satisfied = withTimeout(5_000) { connectivity.lastPathSatisfied.filterNotNull().first() }
            assertTrue(satisfied, "path monitor reported an unsatisfied path")
            assertEquals(true, connectivity.isOnline.value)
        } finally {
            connectivity.close()
        }
    }

    @Test
    fun closeTwiceIsSafe() {
        val connectivity = Connectivity(Unit)
        connectivity.close()
        connectivity.close()
    }
}
