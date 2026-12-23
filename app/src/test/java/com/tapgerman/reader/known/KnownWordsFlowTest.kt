package com.tapgerman.reader.known

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tapgerman.reader.anki.AnkiDroid
import com.tapgerman.reader.data.Article
import com.tapgerman.reader.store.Store
import com.tapgerman.reader.ui.MainViewModel
import com.tapgerman.reader.ui.Screen
import com.tapgerman.reader.ui.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The known-word model from the taps down to what is stored, with the bundled lexicon. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class KnownWordsFlowTest {

    private val application: Application = ApplicationProvider.getApplicationContext()
    private val article = Article(
        url = "https://example.org/a",
        title = "Titel",
        byline = "",
        paragraphs = listOf("Die Gemeinde baut ein neues Haus."),
        retrievedAt = 1,
    )

    @Test
    fun `a level check from an article returns there and calibrates it`() {
        Store(application.filesDir).saveArticle(article)
        val model = MainViewModel(application)
        assertFalse(model.await { it.knowledge != null }.knowledge!!.calibrated)
        assertTrue(model.state.value.familiarity.isEmpty())

        model.openArticle(article)
        model.startLevelCheck()
        model.await { it.levelCheck != null }
        // Knows everything in the first three bands, nothing after, and never claims a made-up word.
        var answered = 0
        while (true) {
            val check = model.state.value.levelCheck ?: break
            val item = check.items[check.answers.size]
            model.answerLevelCheck(known = item.real && item.band < 3)
            answered++
        }

        val state = model.await { it.familiarity.isNotEmpty() }
        assertEquals(Screen.Reader, state.screen)
        assertEquals(1300, state.knowledgeRecord.level)
        assertTrue("stopped early, after $answered", answered in 28..30)
        assertEquals(setOf(article.url), state.familiarity.keys)
        assertEquals(1300, Store(application.filesDir).readKnowledge().level)
    }

    @Test
    fun `cancelling a level check keeps the old level`() {
        Store(application.filesDir).updateKnowledge { it.copy(level = 700) }
        val model = MainViewModel(application)
        model.openWords()
        model.startLevelCheck()
        model.await { it.levelCheck != null }
        model.answerLevelCheck(known = true)
        model.closeLevelCheck()
        assertEquals(Screen.Words, model.state.value.screen)
        assertNull(model.state.value.levelCheck)
        assertEquals(700, Store(application.filesDir).readKnowledge().level)
    }

    @Test
    fun `cards in AnkiDroid count as known once mature and as learning before`() {
        Robolectric.setupContentProvider(FakeAnkiDroid::class.java, AnkiDroid.AUTHORITY)
        val model = MainViewModel(application)
        model.updateKnowledgeFromAnki()
        val state = model.await { it.knowledgeRecord.ankiSyncedAt != null }
        assertEquals(listOf("Behörde"), state.knowledgeRecord.ankiKnown)
        assertEquals(listOf("Kinderfreibetrag"), state.knowledgeRecord.ankiLearning)
        assertEquals(WordState.Known, KnownWords.stateOf(state.knowledge!!, "Behörden"))
        assertEquals(WordState.Learning, KnownWords.stateOf(state.knowledge!!, "Kinderfreibeträge"))
    }

    /** Answers the two searches the app makes and refuses any other. */
    class FakeAnkiDroid : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val notes = "note:\"TapGerman Context v2\" tag:\"language::de\""
            val mature = note("Behörden", "Beh&ouml;rde")
            val young = note("Kinderfreibetrag", "")
            return MatrixCursor(projection).apply {
                when (selection) {
                    notes -> listOf(mature, young)
                    "$notes prop:ivl>=21" -> listOf(mature)
                    else -> error("Unexpected search: $selection")
                }.forEach { addRow(arrayOf(it)) }
            }
        }

        private fun note(surface: String, lemma: String) =
            listOf("id", surface, lemma, "", "", "", "", "", "", "").joinToString("\u001F")

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}

/** Lets background work and the main thread take turns until [condition] holds. */
private fun MainViewModel.await(condition: (UiState) -> Boolean): UiState {
    val deadline = System.nanoTime() + 20_000_000_000
    while (!condition(state.value)) {
        check(System.nanoTime() < deadline) { "Timed out in ${state.value.copy(knowledge = null)}" }
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }
    return state.value
}
