package com.greenthumbplantcare

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.w3c.dom.Element

/** VAL-TAB-003: манифест держит portrait для телефонов и больше не отказывается от правила больших экранов. */
class OrientationManifestTest {

    private val manifest = File("src/main/AndroidManifest.xml")

    @Test
    fun mainActivityKeepsPortraitAndUiModeOnly() {
        val activity = mainActivity()
        assertEquals("portrait", activity.getAttribute("android:screenOrientation"))
        assertEquals("uiMode", activity.getAttribute("android:configChanges"))
    }

    @Test
    fun restrictedResizabilityOptOutIsGone() {
        assertFalse(
            manifest.readText().contains("RESTRICTED_RESIZABILITY"),
            "the opt-out property must not be named anywhere in the manifest",
        )
        assertEquals(0, mainActivity().getElementsByTagName("property").length, "MainActivity has no <property>")
    }

    private fun mainActivity(): Element {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
        val nodes = doc.getElementsByTagName("activity")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .single { it.getAttribute("android:name") == ".MainActivity" }
    }
}
