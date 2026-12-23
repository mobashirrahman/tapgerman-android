package com.tapgerman.reader.known

import com.tapgerman.reader.text.GermanTokenizer
import com.tapgerman.reader.text.WordSpan
import java.text.Normalizer
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** [Unrated] is anything that is not German vocabulary: names, numbers, foreign words. */
enum class WordState { Known, Learning, New, Unrated }

/** What has been established about this learner, as stored. The word list itself is kept apart. */
data class KnowledgeRecord(
    /** Vocabulary size from the level check, or null before the first one. */
    val level: Int? = null,
    val checkedAt: Long? = null,
    /** The real words the last check asked about, and whether the learner knew them. */
    val checked: Map<String, Boolean> = emptyMap(),
    /** Words the learner marked by hand: true for "I know this word", false for "I don't". */
    val marks: Map<String, Boolean> = emptyMap(),
    val ankiKnown: List<String> = emptyList(),
    val ankiLearning: List<String> = emptyList(),
    val ankiSyncedAt: Long? = null,
)

/** The lexicon plus everything known about the learner, ready to judge text. */
class Knowledge internal constructor(
    internal val lexicon: Lexicon,
    internal val evidence: Map<String, WordState>,
    val level: Int,
    /** False until the level check: the level is then a default, too rough to colour prose by. */
    val calibrated: Boolean,
)

/** Lemmas in frequency order, and every inflected form pointing back at them. */
class Lexicon internal constructor(
    internal val lemmas: List<String>,
    internal val classes: List<String>,
    internal val byLemma: Map<String, Int>,
    internal val byForm: Map<String, IntArray>,
    internal val unrated: Set<String>,
)

data class JudgedWord(val span: WordSpan, val state: WordState)

data class TextScore(
    val words: List<JudgedWord>,
    /** Share of running words that are known, or null when nothing in the text could be judged. */
    val percent: Int?,
    /** Distinct new lemmas. */
    val newCount: Int,
)

data class CheckItem(val word: String, val band: Int, val real: Boolean)

data class CheckAnswer(val item: CheckItem, val known: Boolean)

/**
 * The known-word model: which German words this learner knows, is learning, or has yet to meet.
 *
 * A word is judged by its lemma, so knowing "gehen" covers "ging". Evidence, strongest first:
 *
 * 1. the learner said they know it
 * 2. Anki has it at an interval of 21 days or more
 * 3. it is saved, or a younger Anki card — learning
 * 4. the learner said they do not know it, here or in the level check
 * 5. it ranks inside the vocabulary size the check estimated — known
 *
 * A port of `extension/src/known-words.js`, asserted against `goldens.json` by `KnownWordsTest`,
 * so that the phone and the browser agree about what is new. Change both together.
 */
object KnownWords {
    const val LEXICON_ASSET = "de-lexicon.txt"
    const val DEFAULT_LEVEL = 500
    private const val MINIMUM_LEVEL = 100
    private const val WORDS_PER_BAND = 5
    private val CHECK_BANDS = intArrayOf(0, 300, 700, 1300, 2200, 3500, 5500, 8500, 13_000)

    /** Plausible German that does not exist. Claiming to know these is how guessing is measured. */
    private val PSEUDO_WORDS = listOf(
        "Pflenke", "verstolgen", "drömlich", "Knelter", "schnerig", "Tralbung", "bekrolen", "Flonde",
        "Grispel", "zerwöhnen", "mulzig", "Streuge", "abflinsen", "Hölfte", "kralsam", "Wernung",
    )

    /** Frequent in the subtitles the list was counted from, but not for a level check. */
    private val NOT_FOR_CHECK = Regex(
        "fick|fotze|wichs|hure|nutte|titte|arsch|scheiß|penis|vagina|muschi|porno|neger|schlampe|" +
            "schwuch|bastard|sex|vergewalt",
        RegexOption.IGNORE_CASE,
    )

    /** Spoken contractions: "geht's", "hab’" and "so'n" count as their first word. */
    private val CONTRACTION = Regex("['’](?:s|n|ne|nen|m)?$")

    private const val SENTENCE_BREAKS = ".!?…:\"„“”»«\n-–—"

    fun parseLexicon(lines: Sequence<String>): Lexicon {
        val lemmas = ArrayList<String>()
        val classes = ArrayList<String>()
        val byLemma = HashMap<String, Int>()
        val byForm = HashMap<String, IntArray>()
        val unrated = HashSet<String>()

        fun add(form: String, index: Int) {
            val list = byForm[form]
            if (list == null) byForm[form] = intArrayOf(index)
            else if (list.last() != index) byForm[form] = list + index
        }

        for (line in lines) {
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split(' ')
            if (parts[0] == "=") {
                parts.drop(1).filterTo(unrated) { it.isNotEmpty() }
                continue
            }
            val index = lemmas.size
            val lower = parts[0].lowercase(Locale.ROOT)
            lemmas.add(parts[0])
            // Interned: twenty thousand rows share four one-letter classes.
            classes.add(parts[1].intern())
            // "sein" is both a verb and a pronoun; evidence is kept per spelling, at the commoner rank.
            byLemma.putIfAbsent(parts[0], index)
            add(lower, index)
            // Each form is stored as the length it shares with the lemma, in base 36, then its ending.
            for (i in 2 until parts.size) {
                add(lower.take(Character.digit(parts[i][0], 36)) + parts[i].substring(1), index)
            }
        }
        return Lexicon(lemmas, classes, byLemma, byForm, unrated)
    }

    private fun normalize(token: String): String =
        Normalizer.normalize(token, Normalizer.Form.NFC).trim().replace(CONTRACTION, "")

    private fun isUpper(char: Char): Boolean = char != char.lowercaseChar()

    /**
     * The lemmas a word in running text can stand for, most frequent first.
     *
     * German spells its nouns with a capital, which settles "Waren" (goods) against "waren" (were) —
     * except in the first word of a sentence, where the more frequent reading is assumed.
     */
    fun lemmasFor(lexicon: Lexicon, token: String, sentenceStart: Boolean = false): List<String> {
        val word = normalize(token)
        val names = lexicon.byForm[word.lowercase(Locale.ROOT)]?.map { lexicon.lemmas[it] } ?: return emptyList()
        val shouting = word.length > 1 && word == word.uppercase(Locale.ROOT)
        if (names.size == 1 || shouting) return names
        val wantNoun = isUpper(if (sentenceStart) names[0][0] else word[0])
        return names.filter { isUpper(it[0]) == wantNoun }.ifEmpty { names }
    }

    /** The lemma to file evidence under. Words outside the lexicon keep their own spelling. */
    fun evidenceKey(lexicon: Lexicon, word: String): String {
        val clean = normalize(word)
        if (clean in lexicon.byLemma) return clean
        return lemmasFor(lexicon, clean).firstOrNull() ?: clean
    }

    /** @param saved lemmas from the word list. */
    fun build(lexicon: Lexicon, record: KnowledgeRecord, saved: List<String>): Knowledge {
        val evidence = HashMap<String, WordState>()
        fun file(words: Collection<String>, state: WordState) {
            for (word in words) if (word.isNotEmpty()) evidence[evidenceKey(lexicon, word)] = state
        }
        // Weakest first, so stronger evidence overwrites it.
        file(record.checked.filterValues { !it }.keys, WordState.New)
        file(record.checked.filterValues { it }.keys, WordState.Known)
        file(record.marks.filterValues { !it }.keys, WordState.New)
        file(saved, WordState.Learning)
        file(record.ankiLearning, WordState.Learning)
        file(record.ankiKnown, WordState.Known)
        file(record.marks.filterValues { it }.keys, WordState.Known)
        return Knowledge(lexicon, evidence, record.level ?: DEFAULT_LEVEL, calibrated = record.level != null)
    }

    private val NOUN_ENDINGS = listOf("", "s", "es", "e", "n", "en", "er", "ern")
    private val UMLAUTS = mapOf("ä" to "a", "ö" to "o", "ü" to "u")
    private val LAST_UMLAUT = Regex("[äöü](?=[^äöü]*$)")

    /**
     * Evidence for a word the lexicon does not list, usually a compound. Its forms are not listed
     * either, so the endings a noun can take are tried: a saved "Freibetrag" has to cover
     * "Freibetrags" and "Freibeträge".
     */
    private fun unlistedEvidence(evidence: Map<String, WordState>, word: String): WordState? {
        for (ending in NOUN_ENDINGS) {
            val stem = word.removeSuffix(ending)
            if (!word.endsWith(ending) || (ending.isNotEmpty() && stem.length < 4)) continue
            evidence[stem]?.let { return it }
            if (ending.isNotEmpty()) {
                val plain = stem.replace(LAST_UMLAUT) { UMLAUTS.getValue(it.value) }
                evidence[plain]?.let { return it }
            }
        }
        return evidence[word.lowercase(Locale.ROOT)]
    }

    fun stateOf(knowledge: Knowledge, token: String, sentenceStart: Boolean = false): WordState {
        val lexicon = knowledge.lexicon
        val word = normalize(token)
        val lemmas = lemmasFor(lexicon, word, sentenceStart)
        if (lemmas.isEmpty()) {
            unlistedEvidence(knowledge.evidence, word)?.let { return it }
            val isVocabulary = word.length >= 2 && word.none(::isNumeric) &&
                word.lowercase(Locale.ROOT) !in lexicon.unrated
            return if (isVocabulary) WordState.New else WordState.Unrated
        }
        val states = lemmas.mapNotNull { knowledge.evidence[it] }
        for (state in listOf(WordState.Learning, WordState.Known, WordState.New)) {
            if (state in states) return state
        }
        return if (lexicon.byLemma.getValue(lemmas[0]) < knowledge.level) WordState.Known else WordState.New
    }

    /** `\p{N}`, which is wider than [Char.isDigit]: "½" and "Ⅳ" are not vocabulary either. */
    private fun isNumeric(char: Char): Boolean = when (char.category) {
        CharCategory.DECIMAL_DIGIT_NUMBER, CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER -> true
        else -> false
    }

    /** Judges every word of [text], in order. The spans are the ones the reader makes tappable. */
    fun score(knowledge: Knowledge, text: String): TextScore {
        var end = 0
        val words = GermanTokenizer.words(text).mapIndexed { index, span ->
            val sentenceStart = index == 0 || (end until span.start).any { text[it] in SENTENCE_BREAKS }
            end = span.end
            JudgedWord(span, stateOf(knowledge, span.text, sentenceStart))
        }
        val rated = words.filter { it.state != WordState.Unrated }
        val known = rated.count { it.state == WordState.Known }
        return TextScore(
            words = words,
            percent = if (rated.isEmpty()) null else Math.round(known * 100.0 / rated.size).toInt(),
            newCount = rated.filter { it.state == WordState.New }
                .distinctBy { evidenceKey(knowledge.lexicon, it.span.text) }
                .size,
        )
    }

    /**
     * Easiest band first, so a beginner can stop early: [WORDS_PER_BAND] real words and one fake each.
     *
     * @param random returns a number in 0..<1.
     */
    fun makeLevelCheck(lexicon: Lexicon, random: () -> Double = Math::random): List<CheckItem> {
        fun <T> pick(list: MutableList<T>): T = list.removeAt((random() * list.size).toInt())
        val pseudo = PSEUDO_WORDS.toMutableList()
        val items = ArrayList<CheckItem>()
        for (band in 0 until CHECK_BANDS.size - 1) {
            val pool = (CHECK_BANDS[band] until min(CHECK_BANDS[band + 1], lexicon.lemmas.size))
                .filter { index ->
                    val lemma = lexicon.lemmas[index]
                    lexicon.classes[index] != "f" && lemma.length > 3 &&
                        lexicon.byForm.getValue(lemma.lowercase(Locale.ROOT)).size == 1 &&
                        !NOT_FOR_CHECK.containsMatchIn(lemma)
                }
                .mapTo(ArrayList()) { lexicon.lemmas[it] }
            val group = mutableListOf(CheckItem(pick(pseudo), band, real = false))
            while (group.size <= WORDS_PER_BAND && pool.isNotEmpty()) {
                group.add(CheckItem(pick(pool), band, real = true))
            }
            while (group.isNotEmpty()) items.add(pick(group))
        }
        return items
    }

    private class Band(val asked: Int, val known: Int)

    private fun hitsByBand(answers: List<CheckAnswer>): List<Band> =
        (0 until CHECK_BANDS.size - 1).map { band ->
            val real = answers.filter { it.item.real && it.item.band == band }
            Band(real.size, real.count { it.known })
        }

    /** Two bands in a row with at most one known word: everything rarer is assumed unknown. */
    fun isCheckFinished(answers: List<CheckAnswer>): Boolean =
        hitsByBand(answers)
            .map { it.asked >= WORDS_PER_BAND && it.known <= 1 }
            .zipWithNext()
            .any { (one, next) -> one && next }

    /** Vocabulary size: each band's hit rate, corrected for how often fake words were claimed. */
    fun estimateLevel(answers: List<CheckAnswer>): Int {
        val fakes = answers.filter { !it.item.real }
        val guessing = if (fakes.isEmpty()) 0.0 else fakes.count { it.known }.toDouble() / fakes.size
        var level = 0.0
        if (guessing < 1) {
            hitsByBand(answers).forEachIndexed { index, band ->
                if (band.asked == 0) return@forEachIndexed
                val rate = max(0.0, (band.known.toDouble() / band.asked - guessing) / (1 - guessing))
                level += rate * (CHECK_BANDS[index + 1] - CHECK_BANDS[index])
            }
        }
        return max(MINIMUM_LEVEL, Math.round(level / 50).toInt() * 50)
    }
}
