package com.tapgerman.reader.store

import com.tapgerman.reader.data.Article
import com.tapgerman.reader.data.VocabItem
import com.tapgerman.reader.known.KnowledgeRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local persistence as JSON files in the app's private storage.
 *
 * The volumes here are tiny (tens of articles, hundreds of words) so a database would be overhead
 * without benefit; the extension keeps the same kind of bounded, on-device-only state. Nothing is
 * synchronised and nothing is written outside `context.filesDir`.
 */
class Store(private val directory: File) {
    private val articlesFile = File(directory, "articles.json")
    private val vocabFile = File(directory, "vocab.json")
    private val recentFile = File(directory, "recent-lookups.json")
    private val knowledgeFile = File(directory, "known-words.json")

    init {
        directory.mkdirs()
    }

    @Synchronized
    fun listArticles(): List<Article> {
        val array = readArray(articlesFile)
        return (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val paragraphs = o.optJSONArray("paragraphs")?.let { p ->
                (0 until p.length()).map { p.optString(it) }
            } ?: emptyList()
            if (paragraphs.isEmpty()) return@mapNotNull null
            Article(
                url = o.optString("url"),
                title = o.optString("title"),
                byline = o.optString("byline"),
                paragraphs = paragraphs,
                retrievedAt = o.optLong("retrievedAt"),
                lastParagraph = o.optInt("lastParagraph", 0),
            )
        }.sortedByDescending { it.retrievedAt }
    }

    @Synchronized
    fun saveArticle(article: Article) {
        val items = listArticles().filterNot { it.url == article.url } + article
        val array = JSONArray()
        // Bound the shelf so a long reading history cannot grow without limit.
        for (item in items.sortedByDescending { it.retrievedAt }.take(50)) {
            array.put(
                JSONObject().apply {
                    put("url", item.url)
                    put("title", item.title)
                    put("byline", item.byline)
                    put("retrievedAt", item.retrievedAt)
                    put("lastParagraph", item.lastParagraph)
                    put("paragraphs", JSONArray(item.paragraphs))
                },
            )
        }
        writeArray(articlesFile, array)
    }

    /** Removes one article from the shelf. Saved words that came from it are left alone. */
    @Synchronized
    fun deleteArticle(url: String) {
        writeArray(
            articlesFile,
            JSONArray().apply {
                for (item in listArticles().filterNot { it.url == url }) {
                    put(
                        JSONObject().apply {
                            put("url", item.url)
                            put("title", item.title)
                            put("byline", item.byline)
                            put("retrievedAt", item.retrievedAt)
                            put("lastParagraph", item.lastParagraph)
                            put("paragraphs", JSONArray(item.paragraphs))
                        },
                    )
                }
            },
        )
    }

    @Synchronized
    fun clearArticles() = writeArray(articlesFile, JSONArray())

    @Synchronized
    fun listVocab(): List<VocabItem> {
        val array = readArray(vocabFile)
        return (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            VocabItem(
                id = o.optString("id"),
                createdAt = o.optLong("createdAt"),
                word = o.optString("word"),
                lemma = o.optString("lemma"),
                partOfSpeech = o.optString("partOfSpeech"),
                ipa = o.optString("ipa"),
                audioUrl = o.optString("audioUrl"),
                glosses = o.optJSONArray("glosses")?.let { g ->
                    (0 until g.length()).map { g.optString(it) }
                } ?: emptyList(),
                meaning = o.optString("meaning"),
                sentence = o.optString("sentence"),
                articleTitle = o.optString("articleTitle"),
                sourceUrl = o.optString("sourceUrl"),
                source = o.optString("source"),
                languageCode = o.optString("languageCode").ifEmpty { "de" },
                paragraphIndex = o.intOrNull("paragraphIndex"),
                wordStart = o.intOrNull("wordStart"),
                wordEnd = o.intOrNull("wordEnd"),
                sentToAnkiAt = o.longOrNull("sentToAnkiAt"),
            )
        }.sortedByDescending { it.createdAt }
    }

    @Synchronized
    fun deleteVocab(id: String) {
        writeVocab(listVocab().filterNot { it.id == id })
    }

    @Synchronized
    fun clearVocab() = writeVocab(emptyList())

    /**
     * Puts a removed item back.
     *
     * Swipe-to-dismiss on the word list has to be undoable, and the id is the Anki StableId, so
     * restoring the exact object is the only safe way to do it: a re-derived id could differ and
     * silently point the word list at a note that does not exist.
     */
    @Synchronized
    fun restoreVocab(item: VocabItem) {
        writeVocab(listVocab().filterNot { it.id == item.id } + item)
    }

    @Synchronized
    fun saveVocab(item: VocabItem) {
        writeVocab(listVocab().filterNot { it.id == item.id } + item)
    }

    private fun writeVocab(entries: List<VocabItem>) {
        val array = JSONArray()
        for (entry in entries.sortedByDescending { it.createdAt }.take(1000)) {
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("createdAt", entry.createdAt)
                    put("word", entry.word)
                    put("lemma", entry.lemma)
                    put("partOfSpeech", entry.partOfSpeech)
                    put("ipa", entry.ipa)
                    put("audioUrl", entry.audioUrl)
                    put("glosses", JSONArray(entry.glosses))
                    put("meaning", entry.meaning)
                    put("sentence", entry.sentence)
                    put("articleTitle", entry.articleTitle)
                    put("sourceUrl", entry.sourceUrl)
                    put("source", entry.source)
                    put("languageCode", entry.languageCode)
                    put("paragraphIndex", entry.paragraphIndex ?: JSONObject.NULL)
                    put("wordStart", entry.wordStart ?: JSONObject.NULL)
                    put("wordEnd", entry.wordEnd ?: JSONObject.NULL)
                    put("sentToAnkiAt", entry.sentToAnkiAt ?: JSONObject.NULL)
                },
            )
        }
        writeArray(vocabFile, array)
    }

    /**
     * Words looked up from the dictionary screen, most recent first.
     *
     * Separate from the vocabulary list on purpose: looking a word up and keeping it are
     * different acts, and a reader who checks a verb twenty times has not collected twenty words.
     * This is also the only record of a word that was looked up and *not* saved, which is the
     * common case for a dictionary check.
     */
    @Synchronized
    fun listRecentLookups(): List<String> {
        val array = readArray(recentFile)
        return (0 until array.length())
            .map { array.optString(it) }
            .filter { it.isNotEmpty() }
            .take(MAX_RECENT_LOOKUPS)
    }

    /** Moves [word] to the front, adding it if new and dropping the tail past the cap. */
    @Synchronized
    fun rememberLookup(word: String) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        val existing = listRecentLookups().filterNot { it.equals(trimmed, ignoreCase = true) }
        val updated = (listOf(trimmed) + existing).take(MAX_RECENT_LOOKUPS)
        writeArray(recentFile, JSONArray(updated))
    }

    @Synchronized
    fun clearRecentLookups() = writeArray(recentFile, JSONArray())

    /** What the learner knows, as far as the level check, their marks and Anki have shown. */
    @Synchronized
    fun readKnowledge(): KnowledgeRecord {
        val o = runCatching { JSONObject(knowledgeFile.readText(Charsets.UTF_8)) }.getOrNull()
            ?: return KnowledgeRecord()
        return KnowledgeRecord(
            level = o.intOrNull("level"),
            checkedAt = o.longOrNull("checkedAt"),
            checked = o.booleans("checked"),
            marks = o.booleans("marks"),
            ankiKnown = o.strings("ankiKnown"),
            ankiLearning = o.strings("ankiLearning"),
            ankiSyncedAt = o.longOrNull("ankiSyncedAt"),
        )
    }

    @Synchronized
    fun updateKnowledge(change: (KnowledgeRecord) -> KnowledgeRecord): KnowledgeRecord {
        val updated = change(readKnowledge())
        val o = JSONObject().apply {
            put("level", updated.level ?: JSONObject.NULL)
            put("checkedAt", updated.checkedAt ?: JSONObject.NULL)
            put("checked", JSONObject(updated.checked))
            put("marks", JSONObject(updated.marks))
            put("ankiKnown", JSONArray(updated.ankiKnown))
            put("ankiLearning", JSONArray(updated.ankiLearning))
            put("ankiSyncedAt", updated.ankiSyncedAt ?: JSONObject.NULL)
        }
        writeText(knowledgeFile, o.toString())
        return updated
    }

    private fun JSONObject.booleans(key: String): Map<String, Boolean> {
        val o = optJSONObject(key) ?: return emptyMap()
        return o.keys().asSequence().associateWith { o.optBoolean(it) }
    }

    private fun JSONObject.strings(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).map { array.optString(it) }
    }

    private fun readArray(file: File): JSONArray {
        if (!file.isFile) return JSONArray()
        return runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrDefault(JSONArray())
    }

    private fun writeArray(file: File, array: JSONArray) = writeText(file, array.toString(2))

    private fun writeText(file: File, text: String) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(text, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private companion object {
        /**
         * Two dozen. Enough to cover a sitting of lookups and one reading session's worth of
         * corrections, without turning the dictionary screen into a list nobody reads.
         */
        const val MAX_RECENT_LOOKUPS = 24
    }

    /**
     * `isNull`, not `has`, for a field written as `?: JSONObject.NULL`.
     *
     * `has` is true for a key whose value is `JSONObject.NULL` — the key is present, its value is
     * "nothing" — and `optInt`/`optLong` answer a null with `0`. So `has` read every absent
     * position as paragraph 0 and every word that had never been sent to Anki as sent at the
     * epoch. Every saved word was badged "On Anki", was hidden by the "Not on Anki" filter, and
     * was offered "reopen in article" pointing at an article it did not come from.
     *
     * `isNull` is true for a missing key as well, so it answers both halves correctly.
     */
    private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else optInt(key)

    private fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else optLong(key)
}
