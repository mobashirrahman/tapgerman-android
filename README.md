# TapGerman

An Android companion to the [TapGerman](https://github.com/mobashirrahman/tapgerman) Chrome
extension: the same word-level learning loop it does for subtitles, applied to German newspaper
and web articles.

Share an article from Chrome. Read it in German. Tap any word to see what it means. Keep the word
together with the sentence it came from. Send it to AnkiDroid.

No full-page machine translation. The article stays in German.

The name says what to do: tap any German word to learn it. The mark is a highlighted line of text.

| | |
|---|---|
| ![The library, with an address to paste and a list of what you have read](screenshots/library.png) | ![A word looked up in the dictionary, with its senses, grammatical tags and a translated usage example](screenshots/lookup.png) |
| **Library** — share or paste an article. | **A word** — senses, tags, the example in context, and the tables underneath. |

## The loop

1. Find a German article in your browser.
2. **Share → TapGerman** (or paste the address on the library screen, or type a word on **Words →
   Dictionary** to look one up without reading anything first).
3. Read the article in German. Every word is a tap target.
4. Tap a word → lemma, part of speech, IPA, English glosses, the exact sentence it came from, the
   grammatical tags Kaikki carries (`neuter · strong`, `transitive · class 7`) and worked examples
   with their own translations. If the word is an inflected form ("höchste", "sagte"), the glosses
   come from its lemma ("hoch", "sagen") — otherwise every conjugated verb in a German article
   would resolve to a restatement of its own inflection.
   Verbs get a **conjugation** table and nouns a **declension** table, both folded away behind a
   line of the forms you actually want ("geht · ging · gegangen"). Etymology and antonyms are there
   too, and the related words are chips you can tap to go straight to them.
5. Pick which meaning you actually met — **Save** keeps it locally, **Anki** creates or grows an
   AnkiDroid card. The card carries only the sense you picked, so *Schloss* the castle and
   *Schloss* the lock stay on separate cards.
6. **Words → Send to Anki** for anything not sent yet, or **Export TSV** as the fallback when
   AnkiDroid is not installed.

## Building

JDK 17, `minSdk 26` (Android 8.0), `compileSdk`/`targetSdk` 36. Android Studio Ladybug or newer
will read the project as-is; every version is pinned in `gradle/libs.versions.toml` with the
reason it is pinned, so read that file first if something fails to resolve.

```bash
./gradlew :app:assembleDebug          # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest      # 252 tests, incl. parity against the web extension
./gradlew :app:lintDebug              # 0 issues
```

### Installing the APK

`assembleDebug` produces a debug-signed APK that installs on any device running Android 8.0 or
newer. Copy it and
open it, allowing your file manager to install from unknown sources if it asks.

For a release build, put a keystore and a `keystore.properties` in the repository root (both are
gitignored):

```properties
storeFile=release.jks
storePassword=…
keyAlias=tapgerman
keyPassword=…
```

```bash
keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 4096 -validity 10000 -alias tapgerman
./gradlew :app:assembleRelease
```

> The `release.jks` currently in use predates the TapGerman rename and still carries the
> `glossline` key alias. Keep using that file and alias for Play uploads so sideloaded
> testers upgrade cleanly; the example above is for a fresh key only.

Without that file, `assembleRelease` still succeeds and produces an unsigned APK rather than
failing, which is usually what you want in CI. R8 is off: the app is a few thousand lines with
two runtime dependencies, so shrinking buys little and a misconfigured keep rule would quietly
break the AnkiDroid ContentProvider contract.

## Design

The interface is a Material 3 Expressive design: indigo into violet, a round shape scale from 8dp
to 34dp, spring-based motion, and an electric lime accent reserved for the four things it has to
mean. Every token lives in `app/src/main/java/com/tapgerman/reader/ui/theme/`, and
`app/src/main/res/values/strings.xml` holds all 167 user-facing strings.

Two decisions worth knowing about, because both are counter-intuitive:

**The accent is not a Material role.** `primary` and `primaryContainer` are load-bearing for
contrast, and flooding them with chartreuse would make the app's one real affordance — which words
are tappable, and which you have already saved — arbitrary. It is a separate `LingoColors`
extension instead, with those four jobs listed in its own KDoc.

**The Anki cards are amber; the app is violet.** `anki/AnkiTemplates.kt` is generated from the
Chrome extension and asserted byte-for-byte by `NoteIdentityTest` against `goldens.json`. It is not
a design surface this project owns, so re-theming the app deliberately leaves it alone. If you
change the brand, change the extension and regenerate.

Material 3 Expressive is not reachable from a stable release: in material3 1.4.0 both
`MaterialExpressiveTheme` and `MotionScheme` are `internal`, and the Expressive components first
appear in 1.5.0-alpha, which requires `compileSdk 37` and AGP 9. The tokens it would have supplied
are owned directly instead — see `ui/components/Expressive.kt` for the four components worth
having, and the note in `gradle/libs.versions.toml` for when to swap them for the real thing.

### Typography

Literata for everything the reader reads, Inter for everything it operates, both as variable fonts
in one ~900 KB binary each so `wght` 200..900 covers the whole range and Material's emphasised
type roles cost no extra assets. Literata's `opsz` axis is why it is the reading face. Both fonts
have their OFL text shipped in `res/raw/` and reachable from **Settings → About → font licences**.

### Screens

`ui/nav/AppShell.kt` holds the shell — three tabs, the reader pushed on top, and `AnimatedContent`
transitions. One package per destination: `library/`, `reader/`, `words/`, `settings/`.

The one interaction that matters most is in `reader/ReaderScreen.kt`: words that are new to you are
violet, words you are learning are green and underlined (before the first level check, every word
carries a subtle tint instead), and the word under your
finger gets a filled highlight with a haptic tick. Before the redesign, nothing at all indicated
that any word was tappable.

## Testing

```bash
./gradlew :app:testDebugUnitTest        # 252 tests
./gradlew :app:recordRoborazziDebug     # re-record the screenshot baselines
./gradlew :app:verifyRoborazziDebug     # compare against them
```

`app/src/test/screenshots/` holds 23 baselines covering the screens, the lookup card and its grammar
tables, and the reader before and after a level check. They are committed, because a screenshot test that does not commit its images is
a test that cannot fail. Robolectric fetches its Android runtime on first run, which is why that
run is slow and the rest are not.

`tools/render_icon.py` rasterises the launcher icon vectors against circle, squircle and
full-bleed masks at 512, 192, 96 and 48px, and asserts the mark fits inside Android's 33dp key
line. It exists because the first version of the icon overflowed the mask and could only be found
by looking.

## AnkiDroid

Cards use the note type **`TapGerman Context v2`** with the same ten fields, templates and CSS as
the Chrome extension, so a card saved on the phone looks exactly like one saved from the browser.

The app talks to `content://com.ichi2.anki.flashcards` directly (AnkiDroid's published
`FlashCardsContract`) and declares `com.ichi2.anki.permission.READ_WRITE_DATABASE`. On first
**Send to Anki** Android asks for that permission.

"Cards that grow" works the same way as on desktop: saving the same word in the same sense appends
the new sentence to the existing note, while a genuinely different sense (Schloss the castle vs.
Schloss the lock) gets its own card. Note identity is a port of the extension's `buildAnkiStableId`
and `buildSenseTag`, and the tests below are what prove the two agree.

If AnkiDroid is not installed, **Words → Export all as Anki TSV** produces the same `#separator:Tab` /
`#html:true` / `#columns:…` file the extension exports.

## Known words

After a two-minute level check (**Words → Check my level**), the reader colours the words that are new
to you, underlines the ones you are learning, and shows how much of each article you already know. Every
word is judged by its dictionary form, so knowing *gehen* covers *ging*. The strongest evidence wins:

1. words you mark with **I know this word** on the lookup card
2. TapGerman cards with an interval of 21 days or more, after **Words → Update from Anki**
3. saved words and younger cards, which count as learning
4. words you mark as unknown, here or in the level check
5. how common the word is, against the vocabulary size the level check estimated

Names, numbers and foreign words are never counted. A split verb such as *ruft … an* counts as *rufen*,
and a rare name or compound missing from the 20,000-lemma list counts as new until you say otherwise.

## Dictionary

Definitions come from [Kaikki](https://kaikki.org/)'s English Wiktionary extraction
(`https://kaikki.org/dictionary/…`), CC BY-SA 4.0. Only the tapped word is sent; the article body
never leaves the device. Lookups are cached in memory for 24h, and missing entries are cached
negatively for 5 min so they are not hammered.

The attribution is shown in two places, in the reader's footer and at the end of the word list,
and in full in Settings → About. It is not on the lookup card, which would put a licence line in
front of the reader a hundred times over, but it is a condition of using the definitions so it is
never more than one scroll away from where they are shown.

## Parity with the Chrome extension

The app was renamed GlossLine → TapGerman for the Play launch: application id
`com.tapgerman.reader`, note type `TapGerman Context v2`, `tapgerman-v1-` StableId prefix,
`tapgerman` Anki tag. **This is a breaking change for existing collections** — the identity
strings are part of the note identity, so a word saved before the rename and the same word saved
after land on two different notes (the third such break after LexiCue → LingoDeck →
GlossLine). Both sides were fully renamed together in this change so they still merge
with each other.

Previously, the extension was renamed LingoDeck → GlossLine and this app followed it with the
same class of breaking change.

The interesting requirement here is that a word saved on the phone and the same word saved from
the browser must land on one Anki note. So the parts that decide card identity are not reimplemented
from memory — they are generated from the extension and asserted against it:

| Piece | Ported from | Verified by |
| --- | --- | --- |
| `buildAnkiStableId`, `buildSenseTag`, `buildLanguageTag`, `normalizeStablePart` | `extension/src/anki.js` | `NoteIdentityTest` against `goldens.json` |
| `escapeHtml`, `escapeRegExp`, `highlightSurface`, `toAnkiTsvCell`, `buildMeaning`, `buildAnkiNote` | `extension/src/anki.js` | `AnkiCardsTest` against `goldens.json` |
| Note type CSS and card templates | `extension/src/anki.js` | `AnkiTemplates.kt` is **generated** from it |
| `normalizeLookupWord`, `buildKaikkiUrl`, `parseKaikkiJsonl` | `extension/src/dictionary.js` | `KaikkiParserTest` against `goldens.json` |
| TSV export preamble and columns | `extension/popup.js` | `AnkiCardsTest` |
| Which words count as known, learning or new; the level check; the bundled lexicon | `extension/src/known-words.js`, `extension/data/de-lexicon.txt` | `KnownWordsTest` against `goldens.json` |
| Which glosses a card carries, sense narrowing | `extension/content.js` `renderDictionary` | `LookupCardBuilderTest` |

**`anki/`, `dict/`, `util/Escaping.kt` and `data/LookupCardBuilder.kt` are off limits to UI work.**
They are hash- and URL-parity-locked and asserted byte-for-byte. `VocabItem.id` in particular is
the Anki StableId and is derived in `anki/VocabMapping.kt`; nothing else may set it.

Two subtleties worth keeping in mind if you touch this code:

- **Whitespace is ECMAScript's, not Java's.** ES `trim()`/`\s` keep NBSP, figure and narrow spaces and
  the BOM in the set and drop U+001C–U+001F; `Character.isWhitespace` does the opposite. Article text
  is full of `&nbsp;`, so `util/Escaping.kt` implements the ES set (`esTrim`, `esTrimStart`,
  `esCollapseWhitespace`) and everything that feeds a hash uses it.
- **`escapeRegExp` is a character loop.** JavaScript treats `[` as a literal inside a character class;
  Java starts a nested class. Re-deriving that regex from the JS source would silently change what
  `highlightSurface` matches.

### Regenerating the shared fixtures

```bash
node tools/generate-goldens.mjs     # runs ../tapgerman/extension/src/*.js → goldens.json, copies the lexicon
node tools/generate-templates.mjs   # goldens.json → AnkiTemplates.kt
```

Both scripts expect the `tapgerman` repository checked out as a sibling directory. Commit the
regenerated `goldens.json`, `AnkiTemplates.kt` and `app/src/main/assets/de-lexicon.txt` together so the two can never drift apart.

## Privacy

- The article URL and body are fetched on demand and stored only in app-private storage. The shelf is
  capped at 50 articles and the word list at 1000 entries.
- Only a tapped word is sent to Kaikki. Nothing is sent anywhere else, and there is no account, no
  analytics, and no sync.
- Translations on the lookup card are the dictionary's own: Wiktionary supplies an English
  translation with most of its usage examples, and those are stored in the payload already. No
  translation service is contacted, and the article text is never sent to one.
- Anki export is a local file handed to the system share sheet.
- Settings are the only thing in DataStore; they never leave the device.

## Layout

```
app/src/main/java/com/tapgerman/reader/
  util/Escaping.kt            ES-compatible trim/escape/encode primitives
  util/ReadingStats.kt        word counts, reading time, search/filter/sort  (unit tested)
  text/GermanTokenizer.kt     BreakIterator word + sentence segmentation
  known/KnownWords.kt         which words are known, learning or new  (port of known-words.js)
  dict/KaikkiParser.kt        Kaikki URL + JSONL parsing  (port of dictionary.js)
  dict/KaikkiClient.kt        fetch, bounds, TTL cache, German case ladder
  anki/NoteIdentity.kt        StableId / sense tag hashing  (port of anki.js)  — off limits
  anki/AnkiTemplates.kt       GENERATED note type CSS + templates           — off limits
  anki/AnkiCards.kt           field rendering, highlighting, TSV cells       — off limits
  anki/AnkiDroid.kt           flashcards ContentProvider access
  anki/AnkiSaver.kt           create-or-grow save flow
  anki/TsvExport.kt           Anki-importable TSV  (port of popup.js)
  data/                       Article model, fetching, readability, lookup card building
  store/Store.kt              JSON persistence
  store/SettingsStore.kt      DataStore preferences
  ui/MainActivity.kt          the Activity: window, splash, share target
  ui/MainViewModel.kt         one StateFlow, every action
  ui/UiText.kt                resource ids the view model originates
  ui/theme/                   Color, Type, Shape, Motion, LingoColors, Theme
  ui/components/              Expressive (rebuilt) and the shared component set
  ui/nav/AppShell.kt          tabs, the pushed reader, transitions, snackbars
  ui/library/  ui/reader/  ui/words/  ui/settings/  ui/brand/
app/src/main/res/
  font/                       Literata and Inter, variable
  raw/                        the OFL texts, reachable from Settings
  mipmap-anydpi-v26/          the adaptive icon
app/src/test/                 unit tests, goldens, screenshot baselines
app/src/test/screenshots/     committed Roborazzi baselines
tools/                        fixture generators, icon renderer
```

## Limitations

- German → English only for now. The dictionary and tokenizer are language-parameterised; the UI is not.
- Pronunciation is played from Wiktionary's own recordings of native speakers when they exist, and
  falls back to the device's synthesised voice. The Anki card still carries no audio: AnkiDroid's
  ContentProvider has no media API, so the file cannot be attached from here.
- Paywalled or heavily client-rendered pages extract poorly. The reader tells you and you can fall
  back to the browser.
- The AnkiDroid permission is requested mid-flow, on the first **Send to Anki**. It is the one
  rough edge the redesign does not fix: moving it would need a pre-permission screen, which costs
  more than it is worth for a single permission.
- Screenshot tests cover the four screens but not the bottom navigation or the lookup card, which
  lives in a `Popup` and is a separate window. See the header of `AppScreenshotTest.kt`.

## License

MIT, except `app/src/main/assets/de-lexicon.txt`, which derives from LanguageTool's german-pos-dict and
FrequencyWords and is CC BY-SA 4.0. Dictionary content comes from Kaikki / English Wiktionary under
CC BY-SA 4.0; see the
[third-party notices](https://github.com/mobashirrahman/tapgerman/blob/main/THIRD_PARTY_NOTICES.md)
in the main repository. Bundled fonts are under the SIL Open Font Licence 1.1.
