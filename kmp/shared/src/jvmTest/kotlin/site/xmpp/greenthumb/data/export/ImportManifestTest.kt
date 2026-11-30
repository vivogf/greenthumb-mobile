package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Проверка файла импорта до любого запроса (VAL-XPORT-012/013). */
class ImportManifestTest {

    private fun problemOf(manifest: String, names: Set<String> = SAMPLE_FILES.keys): ImportFileProblem =
        assertFailsWith<ImportFileException> {
            ImportManifest.parse(manifest.encodeToByteArray(), names + ImportManifest.MANIFEST)
        }.problem

    @Test
    fun previewCountsExcludePhotoEntries() {
        val plan = samplePlan()
        assertEquals(2, plan.plantCount)
        assertEquals(4, plan.entryCount)
        assertEquals(2, plan.photoCount)
        val fern = plan.plants.first()
        assertEquals(listOf(uid(11), uid(12), uid(13)), fern.entryIds)
        assertTrue(fern.entries.none { it.getValue("type").jsonPrimitive.content == "photo" })
        val linked = fern.photos.first()
        assertEquals(uid(14), linked.eventExportId)
        assertEquals("2026-10-04T08:00:00.654321Z", linked.eventCreatedAt)
        assertNull(fern.photos[1].eventExportId)
    }

    @Test
    fun wireFieldsKeepOriginalDatesSnoozeAndPostpone() {
        val fern = samplePlan().plants.first()
        assertEquals("2026-01-02T03:04:05.123Z", fern.fields.getValue("created_at").jsonPrimitive.content)
        assertEquals("2026-11-19", fern.fields.getValue("snoozed_until").jsonPrimitive.content)
        assertEquals("2026-10-01", fern.fields.getValue("last_fertilized_date").jsonPrimitive.content)
        val postpone = fern.entries.single { it.getValue("type").jsonPrimitive.content == "postpone" }
        assertEquals(JsonPrimitive(2), postpone["postpone_days"])
        assertEquals(JsonPrimitive(true), postpone["soil_moist"])
        assertEquals("line\nтекст 🌿", fern.entries[1].getValue("note").jsonPrimitive.content)
        assertEquals("2026-11-01T08:00:00.123456Z", fern.entries[0].getValue("created_at").jsonPrimitive.content)
    }

    @Test
    fun zipHeaderRejectsTextAndJpeg() {
        assertEquals(ImportFileProblem.NotZip, assertFailsWith<ImportFileException> { requireZipHeader("hello".encodeToByteArray()) }.problem)
        assertEquals(
            ImportFileProblem.NotZip,
            assertFailsWith<ImportFileException> { requireZipHeader(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())) }.problem,
        )
        assertEquals(ImportFileProblem.NotZip, assertFailsWith<ImportFileException> { requireZipHeader(byteArrayOf()) }.problem)
        requireZipHeader(byteArrayOf(0x50, 0x4B, 3, 4))
        requireZipHeader(byteArrayOf(0x50, 0x4B, 5, 6))
    }

    @Test
    fun zipWithoutManifest() = runTest {
        val file = MemoryImportFile(mapOf("photos/a.jpg" to byteArrayOf(1)))
        assertEquals(ImportFileProblem.NoManifest, assertFailsWith<ImportFileException> { ImportManifest.read(file) }.problem)
    }

    @Test
    fun badJsonAndInvalidUtf8AreDamaged() {
        assertEquals(ImportFileProblem.Damaged, problemOf("{\"format\": \"greenthumb-export\", "))
        assertEquals(
            ImportFileProblem.Damaged,
            assertFailsWith<ImportFileException> {
                ImportManifest.parse(byteArrayOf(0x7B, 0xC3.toByte(), 0x28, 0x7D), setOf(ImportManifest.MANIFEST))
            }.problem,
        )
    }

    @Test
    fun wrongFormatAndNewerVersion() {
        assertEquals(ImportFileProblem.NotExport, problemOf(sampleManifest(format = "\"other-app\"")))
        assertEquals(ImportFileProblem.NotExport, problemOf("[1,2]"))
        assertEquals(ImportFileProblem.NotExport, problemOf(sampleManifest().replace("\"format\":\"greenthumb-export\",", "")))
        assertEquals(ImportFileProblem.NewerVersion, problemOf(sampleManifest(version = "2")))
        assertEquals(ImportFileProblem.Damaged, problemOf(sampleManifest(version = "\"1\"")))
        assertEquals(ImportFileProblem.Damaged, problemOf(sampleManifest(version = "0")))
    }

    @Test
    fun missingPhotoFile() {
        assertEquals(ImportFileProblem.MissingPhoto, problemOf(sampleManifest(), SAMPLE_FILES.keys - "photos/b.jpg"))
        assertEquals(ImportFileProblem.MissingPhoto, problemOf(sampleManifest(), SAMPLE_FILES.keys - "photos/cover.jpg"))
    }

    @Test
    fun missingRequiredFieldsAreDamaged() {
        val m = sampleManifest()
        for (broken in listOf(
            m.replace("\"name\":\"Fern\",", ""),
            m.replace("\"water_frequency_days\":5,", ""),
            m.replace("\"last_watered_date\":\"2026-11-01\",", ""),
            m.replace("\"export_id\":\"${uid(1)}\",", ""),
            m.replace("\"plants\":[", "\"items\":["),
            m.replace("\"photos\":[]", "\"x\":[]"),
            m.replace("\"type\":\"water\",", ""),
            m.replace("\"taken_on\":\"2026-09-01\",", ""),
            m.replace("\"postpone_days\":2,", ""),
            m.replace("\"name\":\"Fern\"", "\"name\":\"   \""),
        )) {
            assertTrue(broken != m, "замена не сработала")
            assertEquals(ImportFileProblem.Damaged, problemOf(broken))
        }
    }

    @Test
    fun wrongValuesAreDamaged() {
        val m = sampleManifest()
        for (broken in listOf(
            m.replace("\"last_watered_date\":\"2026-11-01\"", "\"last_watered_date\":\"yesterday\""),
            m.replace("\"last_fertilized_date\":\"2026-10-01\"", "\"last_fertilized_date\":\"2026-13-01\""),
            m.replace("\"snoozed_until\":\"2026-11-19\"", "\"snoozed_until\":\"2026-02-30\""),
            m.replace("\"water_frequency_days\":5", "\"water_frequency_days\":\"5\""),
            m.replace("\"water_frequency_days\":5", "\"water_frequency_days\":0"),
            m.replace("\"postpone_days\":2", "\"postpone_days\":15"),
            m.replace("\"type\":\"water\"", "\"type\":\"dance\""),
            m.replace("\"export_id\":\"${uid(2)}\"", "\"export_id\":\"plant-2\""),
            m.replace("\"export_id\":\"${uid(12)}\"", "\"export_id\":\"${uid(11)}\""),
            m.replace("\"export_id\":\"${uid(2)}\"", "\"export_id\":\"${uid(1).uppercase()}\""),
            m.replace("\"created_at\":\"2026-02-01T00:00:00Z\"", "\"created_at\":\"2026-02-01 00:00\""),
            m.replace("\"name\":\"Fern\"", "\"name\":\"${"x".repeat(201)}\""),
        )) {
            assertTrue(broken != m, "замена не сработала")
            assertEquals(ImportFileProblem.Damaged, problemOf(broken))
        }
    }

    @Test
    fun valuesTheServerRejectsAreDamagedBeforeAnyRequest() {
        val m = sampleManifest()
        listOf(
            // Сервер проверяет даты через Date.UTC: годы 0–99 у него становятся 1900–1999.
            m.replace("\"occurred_on\":\"2026-11-01\",\"created_at\":\"2026-11-01T08", "\"occurred_on\":\"0050-11-01\",\"created_at\":\"2026-11-01T08"),
            m.replace("\"last_watered_date\":\"2026-11-01\"", "\"last_watered_date\":\"0099-11-01\""),
            m.replace("\"snoozed_until\":\"2026-11-19\"", "\"snoozed_until\":\"0000-11-19\""),
            m.replace("\"created_at\":\"2026-02-01T00:00:00Z\"", "\"created_at\":\"0050-02-01T00:00:00Z\""),
            m.replace("\"taken_on\":\"2026-09-01\"", "\"taken_on\":\"0050-09-01\""),
            // JS trim убирает U+FEFF: для сервера такое имя или заметка пустые.
            m.replace("\"name\":\"Fern\"", "\"name\":\"\\ufeff \\u3000\""),
            m.replace("line\\nтекст 🌿", "\\ufeff"),
        ).forEach { broken ->
            assertTrue(broken != m)
            assertEquals(ImportFileProblem.Damaged, problemOf(broken))
        }
    }

    @Test
    fun valuesTheServerKeepsAreAccepted() {
        val m = sampleManifest()
        // U+001C–U+001F JS trim не убирает: сервер хранит такие имя и заметку, файл с ними импортируется.
        val plan = ImportManifest.parse(
            m.replace("\"name\":\"Fern\"", "\"name\":\"\\u001c\"").replace("line\\nтекст 🌿", "\\u001f").encodeToByteArray(),
            SAMPLE_FILES.keys + ImportManifest.MANIFEST,
        )
        assertEquals("\u001c", plan.plants.first().fields.getValue("name").jsonPrimitive.content)
        assertEquals("\u001f", plan.plants.first().entries[1].getValue("note").jsonPrimitive.content)
        // Вид из одних пробелов по JS считается пустым: уходит как null, а не отказ сервера.
        val blankSpecies = ImportManifest.parse(
            m.replace("\"species_name\":\"Monstera\"", "\"species_name\":\"\\ufeff\"").encodeToByteArray(),
            SAMPLE_FILES.keys + ImportManifest.MANIFEST,
        )
        assertEquals(kotlinx.serialization.json.JsonNull, blankSpecies.plants.first().fields["species_name"])
        assertEquals(1, ImportManifest.parse(m.replace("\"snoozed_until\":\"2026-11-19\"", "\"snoozed_until\":\"0100-01-01\"").encodeToByteArray(), SAMPLE_FILES.keys + ImportManifest.MANIFEST).plants.count { it.fields["snoozed_until"]?.jsonPrimitive?.content == "0100-01-01" })
    }

    @Test
    fun nulAnywhereInManifestTextIsDamaged() {
        val m = sampleManifest()
        for (broken in listOf(
            sampleManifest(p1Name = "Fe\\u0000rn"),
            m.replace("\"notes\":\"n\"", "\"notes\":\"a\\u0000b\""),
            m.replace("\"caption\":\"New leaf\"", "\"caption\":\"\\u0000\""),
            m.replace("\"location\":\"Kitchen\"", "\"location\":\"K\\u0000\""),
            m.replace("line\\nтекст", "line\\u0000текст"),
            sampleManifest(extraP1 = ",\"unknown\\u0000key\":1"),
            m.replace("\"app_version\":\"0.8.2\"", "\"app_version\":\"0.8\\u0000\""),
        )) {
            assertTrue(broken != m, "замена не сработала")
            assertEquals(ImportFileProblem.Damaged, problemOf(broken))
        }
    }

    @Test
    fun photoEntryWithoutPhotoIsSkippedNotCounted() {
        val m = sampleManifest().replace(",\"photo\":\"${uid(21)}\"", "")
        val plan = ImportManifest.parse(m.encodeToByteArray(), SAMPLE_FILES.keys + ImportManifest.MANIFEST)
        assertEquals(4, plan.entryCount)
        assertNull(plan.plants.first().photos.first().eventExportId)
    }

    @Test
    fun readChecksEveryPhotoBeforeAnyRequest() = runTest {
        val file = importFileOf(sampleManifest(), SAMPLE_FILES)
        ImportManifest.read(file)
        assertTrue(file.reads.containsAll(SAMPLE_FILES.keys))
        val intact = importFileOf(sampleManifest(), SAMPLE_FILES)
        val broken = object : ImportFile by intact {
            override suspend fun read(name: String, maxBytes: Int): ByteArray? =
                if (name == "photos/b.jpg") throw ImportFileException(ImportFileProblem.Damaged) else intact.read(name, maxBytes)
        }
        assertEquals(ImportFileProblem.Damaged, assertFailsWith<ImportFileException> { ImportManifest.read(broken) }.problem)
    }
}
