package site.xmpp.greenthumb.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * VAL-WATER-010: payloads recorded from 0.9 staging (`snoozed_until` on plants, `postpone_days` and
 * `soil_moist` on events) decode with the Json config of the 0.8.2 release (`ApiClient.json`), so
 * installed 0.8.x apps keep working after the server change.
 */
class SnoozePayloadCompatTest {

    // Same flags as ApiClient.json at the 0.8.2 release commit bb56b66.
    private val json082 = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private fun resource(name: String): String =
        checkNotNull(javaClass.getResource("/snooze-payloads/$name")) { "$name missing" }.readText()

    @Test
    fun `GET api plants with snoozed_until decodes into PlantDto`() {
        val body = resource("plants.json")
        assertTrue(body.contains("\"snoozed_until\":\"2026-11-18\""))
        for (json in listOf(json082, ApiClient.json)) {
            val plants: List<PlantDto> = json.decodeFromString(body)
            assertEquals(15, plants.size)
            assertEquals("60363db8-d9bd-4148-a519-054c4dd3b407", plants[0].id)
        }
    }

    @Test
    fun `postpone response decodes into PlantDto and CareEventDto`() {
        val root = json082.parseToJsonElement(resource("postpone.json")).jsonObject
        for (json in listOf(json082, ApiClient.json)) {
            val plant = json.decodeFromJsonElement(PlantDto.serializer(), root.getValue("plant"))
            val event = json.decodeFromJsonElement(CareEventDto.serializer(), root.getValue("event"))
            assertEquals("60363db8-d9bd-4148-a519-054c4dd3b407", plant.id)
            assertEquals("postpone", event.type)
            assertEquals(plant.id, event.plantId)
            assertEquals("2026-11-16", event.occurredOn)
        }
    }
}
