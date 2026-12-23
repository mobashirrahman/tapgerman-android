package com.tapgerman.reader.known

import com.tapgerman.reader.Goldens
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** Holds the Kotlin port to what `extension/src/known-words.js` actually returned. */
class KnownWordsTest {

    @Test
    fun `the bundled lexicon is the extension's`() {
        val digest = MessageDigest.getInstance("SHA-256").digest(lexiconFile.readBytes())
        assertEquals(golden.getString("lexiconSha256"), digest.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun `words resolve to the same lemmas and states`() {
        for (row in golden.getJSONArray("tokens").objects()) {
            val token = row.getString("token")
            assertEquals(token, row.getJSONArray("lemmas").strings(), KnownWords.lemmasFor(lexicon, token))
            assertEquals(token, row.getJSONArray("lemmasAtStart").strings(), KnownWords.lemmasFor(lexicon, token, true))
            assertEquals(token, row.getString("key"), KnownWords.evidenceKey(lexicon, token))
            assertEquals(token, row.getString("state"), KnownWords.stateOf(learner, token).key)
            assertEquals(token, row.getString("stateAtStart"), KnownWords.stateOf(learner, token, true).key)
        }
    }

    @Test
    fun `running text scores the same`() {
        for (row in golden.getJSONArray("sentences").objects()) {
            val text = row.getString("text")
            val score = KnownWords.score(learner, text)
            assertEquals(
                text,
                row.getJSONArray("words").arrays().map { it.strings() },
                score.words.map { listOf(it.span.text, it.state.key) },
            )
            assertEquals(text, if (row.isNull("percent")) null else row.getInt("percent"), score.percent)
            assertEquals(text, row.getInt("newCount"), score.newCount)
        }
    }

    @Test
    fun `the level check asks the same words`() {
        assertEquals(
            golden.getJSONArray("levelCheck").objects()
                .map { CheckItem(it.getString("word"), it.getInt("band"), it.getBoolean("real")) },
            levelCheck,
        )
    }

    @Test
    fun `answers give the same level`() {
        for (row in golden.getJSONArray("estimates").objects()) {
            val upTo = row.getInt("upTo")
            val guesses = row.getJSONArray("guesses").let { array -> (0 until array.length()).map(array::getInt) }
            val answers = levelCheck.map { item ->
                CheckAnswer(item, if (item.real) item.band < upTo else item.band in guesses)
            }
            assertEquals("$row", row.getInt("level"), KnownWords.estimateLevel(answers))
            assertEquals("$row", row.getBoolean("finished"), KnownWords.isCheckFinished(answers))
            assertEquals("$row", row.getBoolean("finishedHalfway"), KnownWords.isCheckFinished(answers.take(24)))
        }
    }

    @Test
    fun `nothing is calibrated before the first level check`() {
        val fresh = KnownWords.build(lexicon, KnowledgeRecord(), saved = emptyList())
        assertFalse(fresh.calibrated)
        assertEquals(KnownWords.DEFAULT_LEVEL, fresh.level)
        assertTrue(learner.calibrated)
    }

    private val WordState.key get() = name.lowercase()

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
    private fun JSONArray.arrays() = (0 until length()).map(::getJSONArray)
    private fun JSONArray.strings() = (0 until length()).map(::getString)

    private companion object {
        val golden: JSONObject = Goldens.root.getJSONObject("knownWords")

        // Unit tests run with the module as their working directory.
        val lexiconFile = File("src/main/assets/${KnownWords.LEXICON_ASSET}")
        val lexicon = lexiconFile.useLines(block = KnownWords::parseLexicon)

        val learner = golden.getJSONObject("learner").let { o ->
            fun strings(array: JSONArray) = (0 until array.length()).map(array::getString)
            val checked = o.getJSONObject("checked")
            val marks = o.getJSONObject("marks")
            KnownWords.build(
                lexicon,
                KnowledgeRecord(
                    level = o.getInt("level"),
                    checked = checked.keys().asSequence().associateWith(checked::getBoolean),
                    marks = marks.keys().asSequence().associateWith { marks.getString(it) == "known" },
                    ankiKnown = strings(o.getJSONObject("anki").getJSONArray("known")),
                    ankiLearning = strings(o.getJSONObject("anki").getJSONArray("learning")),
                ),
                saved = strings(o.getJSONArray("saved")),
            )
        }

        var seed = 7L
        val levelCheck = KnownWords.makeLevelCheck(lexicon) {
            seed = seed * 16807 % 2147483647
            seed / 2147483647.0
        }
    }
}
