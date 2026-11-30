package com.greenthumbplantcare

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Отложенный plant_id пуша или виджета переживает пересоздание Activity и не читается из intent'а повторно. */
class PendingPlantIdTest {

    @Test
    fun aFreshStartReadsTheIntent() {
        assertEquals("42", pendingPlantIdOnCreate(isRecreate = false, savedId = null) { "42" })
        assertNull(pendingPlantIdOnCreate(isRecreate = false, savedId = null) { null })
    }

    @Test
    fun aRecreateBeforeTheIdIsConsumedKeepsIt() {
        // Планшет до Android 15, запуск в альбомной ориентации: второй onCreate приходит раньше, чем вход потребил id.
        assertEquals("42", pendingPlantIdOnCreate(isRecreate = true, savedId = "42") { error("the intent must not be read again") })
    }

    @Test
    fun aRecreateAfterTheIdIsConsumedDoesNotNavigateAgain() {
        assertNull(pendingPlantIdOnCreate(isRecreate = true, savedId = null) { "42" })
    }
}
