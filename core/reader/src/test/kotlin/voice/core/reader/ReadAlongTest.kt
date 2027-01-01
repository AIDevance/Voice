package voice.core.reader

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import voice.core.alignment.HeardWord
import voice.core.data.Chapter
import voice.core.data.ChapterId
import voice.core.speech.Sound
import voice.core.speech.SpeechRecognizer
import voice.ebook.EbookText
import voice.ebook.Paragraph
import voice.ebook.Section

class ReadAlongTest {

  @get:Rule val folder = TemporaryFolder()

  private val read = mutableListOf<String>()
  private val time = MutableStateFlow(0L)

  @Test
  fun `shows the sentence that the voice reads`() {
    assertEquals(sentence(10), shownAt(10 * SENTENCE_MS + 100))
  }

  @Test
  fun `counts the time of the second file from the start of the audiobook`() {
    assertEquals(sentence(70), shownAt(70 * SENTENCE_MS + 100))
  }

  @Test
  fun `keeps the heard words`() {
    val before = shownAt(10 * SENTENCE_MS + 100)
    read.clear()

    assertEquals(before, shownAt(10 * SENTENCE_MS + 100, readAlong(recognizer = null)))
    assertEquals(emptyList(), read)
  }

  @Test
  fun `hears the new place after a jump back`() = runBlocking {
    val place = 10 * SENTENCE_MS + 100
    time.value = 90 * SENTENCE_MS

    val _ =
      readAlong().sentences(chapters, numbers, time).first { shown ->
        if (shown.isNotEmpty()) time.value = place
        shown.any { it.covers(place) }
      }
    assertEquals(listOf("two", "one"), read.take(2))
  }

  @Test
  fun `a file without sound does not stop the next one`() {
    val broken =
      readAlong(
        pieces = { chapter, from ->
          if (chapter == chapters.first()) flow { throw IOException() } else sound(chapter, from)
        },
      )

    assertEquals(sentence(70), shownAt(70 * SENTENCE_MS + 100, broken))
  }

  @Test
  fun `a mark tells which copy of the text the voice reads`() = runBlocking {
    val twice = numbers.copy(sections = numbers.sections + numbers.sections)
    val copy = numbers.sections.size
    time.value = 10 * SENTENCE_MS + 100

    val shown =
      readAlong()
        .sentences(chapters, twice, time, flowOf(listOf(Mark(5 * SENTENCE_MS, copy, 300))))
        .first { shown -> shown.any { it.covers(time.value) } }
    assertTrue(shown.all { it.section >= copy })
  }

  private fun shownAt(timeMs: Long, readAlong: ReadAlong = readAlong()): String = runBlocking {
    time.value = timeMs
    val shown =
      readAlong
        .sentences(chapters, numbers, time)
        .first { shown -> shown.any { it.covers(timeMs) } }
        .last { it.covers(timeMs) }
    numbers.sections[shown.section].text.substring(shown.range)
  }

  private fun readAlong(
    recognizer: SpeechRecognizer? = reader,
    pieces: (Chapter, Long) -> Flow<Sound> = ::sound,
  ) =
    ReadAlong(
      files = HeardFiles(folder.root),
      pieces = pieces,
      openRecognizer = { recognizer },
    )

  // format: a piece holds one sentence, and its first sample is the number of this sentence.
  private fun sound(chapter: Chapter, fromMs: Long): Flow<Sound> = flow {
    read += chapter.id.value
    val first = chapters.indexOf(chapter) * SENTENCES_IN_FILE
    for (sentence in (fromMs / SENTENCE_MS).toInt() until SENTENCES_IN_FILE) {
      val samples = FloatArray(SENTENCE_MS.toInt() * 16)
      samples[0] = (first + sentence).toFloat()
      emit(Sound(sentence * SENTENCE_MS, samples))
    }
  }
}

private fun ShownSentence.covers(timeMs: Long) = timeMs in startMs until endMs

private const val SENTENCES_IN_FILE = 60
private const val SENTENCE_MS = 3000L

private val chapters =
  listOf("one", "two").map {
    Chapter(
      id = ChapterId(it),
      name = null,
      duration = SENTENCES_IN_FILE * SENTENCE_MS,
      fileLastModified = Instant.fromEpochMilliseconds(0),
      fileSize = 1,
      markData = emptyList(),
    )
  }

private val numbers =
  EbookText(
    title = "Numbers",
    authors = emptyList(),
    language = "en",
    sections =
      (0 until 2 * SENTENCES_IN_FILE).chunked(40).map { section ->
        Section(
          title = null,
          level = 1,
          paragraphs =
            section.chunked(2).map { (one, other) ->
              val first = sentence(one)
              val text = "$first ${sentence(other)}"
              Paragraph(
                text,
                Paragraph.Kind.Text,
                listOf(first.indices, first.length + 1..text.lastIndex),
              )
            },
        )
      },
  )

private fun sentence(number: Int) =
  "After ${number * 37 + 1000} days the traveller number $number came home."

private val reader =
  object : SpeechRecognizer {
    override suspend fun recognize(samples: FloatArray, startMs: Long): List<HeardWord> {
      val words = sentence(samples[0].toInt()).removeSuffix(".").split(' ')
      val length = 2500L / words.size
      return words.mapIndexed { index, word ->
        HeardWord(word, startMs + index * length, startMs + (index + 1) * length)
      }
    }

    override fun close() = Unit
  }
