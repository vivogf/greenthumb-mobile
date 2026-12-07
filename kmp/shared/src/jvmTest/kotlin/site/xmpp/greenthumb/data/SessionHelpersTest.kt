package site.xmpp.greenthumb.data

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import site.xmpp.greenthumb.core.network.AccountSession
import site.xmpp.greenthumb.core.network.SessionSuperseded
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * 0.9.4 F-006: общие хелперы вместо копий в PlantRepository / PlantJournal / PlantTimeline / PlantProgress —
 * [AccountSession.ensureCurrent] и [whileOpen].
 */
class SessionHelpersTest {

    @Test
    fun ensureCurrent_passes_for_the_current_stamp_and_throws_after_advance() = runBlocking {
        val session = AccountSession()
        val stamp = session.current()
        session.ensureCurrent(stamp)

        session.advance()

        assertFailsWith<SessionSuperseded> { session.ensureCurrent(stamp) }
        Unit
    }

    @Test
    fun whileOpen_creates_the_source_only_on_collection() = runBlocking {
        var created = 0
        val observed = whileOpen({ false }) {
            created++
            flowOf(1, 2)
        }
        assertEquals(0, created, "источник не создаётся до коллекции (Room проверяет закрытие жадно)")
        assertEquals(listOf(1, 2), observed.toList())
        assertEquals(1, created)
    }

    @Test
    fun whileOpen_ends_quietly_when_closed_and_rethrows_while_open() = runBlocking {
        var closed = true
        val failing = whileOpen({ closed }) { flow<Int> { throw IllegalStateException("db") } }

        assertEquals(emptyList(), failing.toList(), "закрытый владелец: тихий конец наблюдения")

        closed = false
        assertFailsWith<IllegalStateException> { failing.toList() }
        Unit
    }
}
