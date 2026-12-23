package com.tapgerman.reader.store

import com.tapgerman.reader.known.KnowledgeRecord
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KnowledgeStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `nothing is assumed about a new learner`() {
        assertEquals(KnowledgeRecord(), Store(folder.root).readKnowledge())
    }

    @Test
    fun `a record survives a restart`() {
        val record = KnowledgeRecord(
            level = 1400,
            checkedAt = 1_766_000_000_000,
            checked = mapOf("Gewitter" to true, "Übung" to false),
            marks = mapOf("Freibetrag" to true),
            ankiKnown = listOf("Haus"),
            ankiLearning = listOf("gehen", "Straße"),
            ankiSyncedAt = 1_766_000_000_001,
        )
        Store(folder.root).updateKnowledge { record }
        assertEquals(record, Store(folder.root).readKnowledge())
    }

    @Test
    fun `an update keeps what it does not mention`() {
        val store = Store(folder.root)
        store.updateKnowledge { it.copy(marks = mapOf("Haus" to true)) }
        store.updateKnowledge { it.copy(ankiKnown = listOf("Baum")) }
        // Absent numbers have to come back as null: a level of 0 would mean "checked, knows nothing".
        assertEquals(KnowledgeRecord(marks = mapOf("Haus" to true), ankiKnown = listOf("Baum")), store.readKnowledge())
    }

    @Test
    fun `a damaged file reads as empty`() {
        File(folder.root, "known-words.json").writeText("{ not json")
        assertEquals(KnowledgeRecord(), Store(folder.root).readKnowledge())
    }
}
