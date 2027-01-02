# Voice Reader: requirements

Voice Reader is for a person who learns English and listens to audiobooks.
They do not understand a phrase. They open the text at the current place, read it, translate it, hear it again or ask an AI. Then they listen again.

The device is a Samsung Galaxy S24 FE. Every function of Voice stays, and so does its quiet look.

## Rules for the whole app

| ID | Requirement |
| --- | --- |
| G1 | All processing is on the phone. After the models are on the phone, everything works without the internet. |
| G2 | The app has its own application ID, `com.aidevance.voicereader`, and the name Voice Reader. It installs next to Voice and never touches the data of Voice. |
| G3 | The app installs without models. A button downloads them and shows the size first. |
| G4 | If another AIDevance app already has the same model in the shared folder, the app uses it. Without the shared folder the app keeps its own copy. |
| G5 | The text on the screen is always the text of the book. Recognized words only find the place. |
| G6 | A doubtful place is shown as doubtful, or not shown. It is never shown as certain. |
| G7 | The app sends data to another app only after a tap. |
| G8 | No store release. GitHub Actions builds the APK. A new APK installs over the old one and keeps the data. |

## Books

| ID | Requirement | Accepted when |
| --- | --- | --- |
| B1 | Import EPUB and FB2. Import FB2.ZIP too. | Tests read a sample of each format that the test makes. |
| B2 | Keep the original text, punctuation, paragraphs, letter case and structure. | The joined sentences equal the source text, character for character. |
| B3 | Keep normalized words apart from the original text. Each word knows its place in the original. | A test maps every word back to its characters. |
| B4 | One library holds all ebooks. | An imported book stays after a restart. |
| B5 | Link one ebook to several audiobooks, one at a time or as a group. | One EPUB with seven works has seven linked audiobooks. |

## Finding the text

| ID | Requirement | Accepted when |
| --- | --- | --- |
| A1 | Give each sentence a time. A time for each word is desirable and does not block a release. | See "Measurement". |
| A2 | Find the work by the sound alone. Do not use the order, the titles, or the number and borders of files and chapters. | Seven works in one ebook, seven audiobooks in the order 2, 4, 5, 6, 3, 1, 7. Each finds its own work, also when it is the only one linked. |
| A3 | Survive introductions, music, missing parts, added parts, other editions, repeated sentences, recognition errors, short forms and numbers. | The benchmark has each of these cases. |
| A4 | An error in one place does not move the rest of the book. | After a bad part, the next good part is found again in the whole book. |
| A5 | Give each result a confidence. Let the person correct a place by hand. | A corrected place survives a new run. |
| A6 | The model can be replaced without a change in the other modules. | The matching code has no import of the speech engine. |

## Work in the background

| ID | Requirement |
| --- | --- |
| W1 | Show progress. Pause, continue and cancel. |
| W2 | Save each finished piece. Continue after a restart of the app or the phone. |
| W3 | Offer "only while charging". Slow down or stop when the phone is hot or low on memory. |
| W4 | Order: the current position, the current chapter, the next chapters, the rest. |
| W5 | Finished parts are useful before the whole book is done. |
| W6 | Never disturb playback. |
| W7 | Use a finished result again. Offer a new run. |
| W8 | While a book with a text plays, hear the sound ahead also when the text is closed. Stop on pause. |

Android limits long background work to 6 hours in 24 hours for each type of service. So the work is a chain of short pieces, and each piece is saved.

## Text on the screen

| ID | Requirement |
| --- | --- |
| T1 | Listening without text stays the main mode. The player gets one quiet button for the text. |
| T2 | The text opens at the current place, with the sentences around it and the current sentence or word marked. |
| T3 | A small panel and a full screen. Font size. The theme and the colors are those of the app. |
| T4 | Automatic scroll is optional. A scroll by hand or a selection stops it. A button returns to the current place. |
| T5 | A new position never clears a selection. |
| T6 | Hear the current sentence again. Go to the sound of a chosen place. |
| T7 | After a jump in the sound, the text goes at once to the probable place. The search then makes it exact. |

## Selected text

Selection goes from one word to several paragraphs. The actions are: copy, copy with context, translate, share, ask an AI, listen.

"Ask an AI" fills a template and gives it to the Android share sheet. There is no server and no key.

- The person can edit the template. The fields are `{book_title}`, `{context_before}`, `{selected_text}` and `{context_after}`.
- The person sets the size of the context and can switch off the text after the selection.
- A preview shows the request. The person can copy it.
- The selected text appears once. The context never repeats it.

## Measurement

This method was written before the first run.

- **Main number: screen right.** The share of the time of the read sentences when the screen shows the right sentence. Time with no sentence counts against it. The target is 95% or more on a recording that follows the full text.
- **Coverage.** The share of read sentences that got a time.
- **Time error.** Start of the sentence against the known start: the median, the 95th percentile, and the share within 0.3, 0.5 and 1 second. Sentences without a time count as misses in the shares.
- **False text.** The share of sound outside the book that still shows a sentence.
- **Cost.** Processing time for each second of sound, peak memory, size of the models and of the result.

The data and the program are in [research/alignment](research/alignment/README.md). Speed, memory, heat and battery count only when they come from the phone.

## Modules

Upstream modules stay as they are. Voice Reader adds these:

| Module | Task | Must not know |
| --- | --- | --- |
| `:core:ebook` | Reads EPUB and FB2 into the text model below. | Sound, database, screen |
| `:core:alignment` | Finds the place of heard words in a book and gives sentences a time. Plain Kotlin. | Speech engine, Android, screen |
| `:core:speech` | Cuts sound, runs the speech engine, downloads and checks models. | Ebooks, screen |
| `:core:reader` | Its own database, links between books, the background work. | Screen |
| `:features:reader` | The panel, the full screen, the selection and the ebook library. | Speech engine |

Voice Reader has its own database file. The database of Voice keeps its version, so its later migrations still apply.

### The text model

The contract between `:core:ebook` and the rest:

```kotlin
data class EbookText(
  val title: String,
  val authors: List<String>,
  val language: String?,
  val sections: List<Section>,
)

/** A chapter or a work. [level] is 0 for the top level, so a collection keeps its structure. */
data class Section(val title: String?, val level: Int, val paragraphs: List<Paragraph>)

data class Paragraph(val text: String, val kind: Kind, val sentences: List<IntRange>) {
  enum class Kind { Text, Heading, Verse, Quote }
}

interface EbookReader {
  /** Throws [EbookFormatException] for a file that is not an ebook or that is locked. */
  fun read(input: InputStream): EbookText
}
```

- `text` has the white space that a browser shows. A line break or several spaces in the file are one space. `br`, `pre` and verse keep their lines.
- `sentences` are character ranges in `text`. They touch each other and cover the whole `text`.
- A short form before a name, such as "Mr." or an initial, does not end a sentence.
- A sentence does not end before a small letter, so speech stays with its verb: “Is it safe?” asked Lucy.
- In a verse, a line that starts with a capital letter is a sentence.
- The sections of an EPUB come from its table of contents. Without a usable table, each heading starts a section.
- A part that holds only chapters is a section without paragraphs.
- A place in a book is `(section, paragraph, character)`. It stays valid as long as the file does not change.
- Scripts, styles, page numbers and the table of contents are not text. Footnotes are not a part of the paragraph that refers to them.

### The heard words

The contract between `:core:speech` and `:core:alignment`:

```kotlin
/** Times are milliseconds from the start of the audio file. */
data class HeardWord(val text: String, val startMs: Long, val endMs: Long)

interface SpeechRecognizer : AutoCloseable {
  suspend fun recognize(samples: FloatArray, startMs: Long): List<HeardWord>
}
```

A result belongs to the audio file, the ebook file, the model and the version of the method. If one of them changes, the app offers a new run.
