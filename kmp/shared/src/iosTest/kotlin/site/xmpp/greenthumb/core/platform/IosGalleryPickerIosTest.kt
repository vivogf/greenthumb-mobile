package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosGalleryPickerIosTest {
    private val secretLike = Regex("recovery|secret|passw|token|key", RegexOption.IGNORE_CASE)

    @Test
    fun anOpenPickerIsRefusedWithADebugLine() {
        val lines = mutableListOf<String>()
        assertTrue(refusePickerPresent(pickerOpen = true, hasTopViewController = true, log = { lines += it }))
        assertEquals(listOf("IosGalleryPicker: a picker is already open, the pick returns Cancelled"), lines)
    }

    @Test
    fun noTopViewControllerIsRefusedWithADebugLine() {
        val lines = mutableListOf<String>()
        assertTrue(refusePickerPresent(pickerOpen = false, hasTopViewController = false, log = { lines += it }))
        assertEquals(listOf("IosGalleryPicker: no view controller to present the picker on, the pick returns Cancelled"), lines)
    }

    @Test
    fun aFreePickerWithAScreenIsPresentedWithoutLogging() {
        val lines = mutableListOf<String>()
        assertFalse(refusePickerPresent(pickerOpen = false, hasTopViewController = true, log = { lines += it }))
        assertEquals(emptyList(), lines)
    }

    @Test
    fun theLinesHaveNoSecretWordsAndNoFormatSpecifiers() {
        val lines = mutableListOf<String>()
        refusePickerPresent(pickerOpen = true, hasTopViewController = true, log = { lines += it })
        refusePickerPresent(pickerOpen = false, hasTopViewController = false, log = { lines += it })
        for (line in lines) {
            assertFalse(secretLike.containsMatchIn(line), line)
            assertFalse('%' in line, line)
        }
    }
}
