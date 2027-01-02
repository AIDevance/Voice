package voice.features.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import voice.core.reader.ShownSentence
import voice.ebook.EbookText
import voice.ebook.Paragraph
import voice.ebook.Section

class PlaceGuessTest {

  // format: with the break after a paragraph, each section has 1000 characters.
  private val book =
    EbookText(
      title = "Book",
      authors = emptyList(),
      language = null,
      sections =
        List(4) {
          Section(null, 1, listOf(Paragraph("a".repeat(998), Paragraph.Kind.Text, emptyList())))
        },
    )
  private val guess = PlaceGuess(book)
  private val known = Cue(time = 0, section = 0, start = 0, end = 5)

  @Test
  fun aNewChapterOpensAtTheStartOfTheNearSection() {
    val place = guess.place(known, time = 210_000, pace = 0.01f, chapters = listOf(0, 210_000))
    assertEquals(Cue(210_000, 2, 0, 1), place)
  }

  @Test
  fun aChapterFarFromEachSectionUsesTheSpeedOfTheVoice() {
    val place = guess.place(known, time = 150_000, pace = 0.01f, chapters = listOf(0, 150_000))
    assertEquals(Cue(150_000, 1, 500, 501), place)
  }

  @Test
  fun aJumpInsideAChapterUsesTheSpeedOfTheVoice() {
    val place = guess.place(known, time = 210_000, pace = 0.01f, chapters = listOf(0))
    assertEquals(Cue(210_000, 2, 100, 101), place)
  }

  @Test
  fun aJumpBackFindsTheStartOfTheFormerChapter() {
    val late = Cue(time = 350_000, section = 3, start = 400, end = 410)
    val chapters = listOf(0L, 100_000, 300_000)
    val place = guess.place(late, time = 105_000, pace = 0.01f, chapters)
    assertEquals(Cue(105_000, 1, 50, 51), place)
  }

  @Test
  fun theGuessStaysInTheBook() {
    assertEquals(3, guess.place(known, 9_000_000, 0.01f, emptyList()).section)
    val last = Cue(time = 100_000, section = 1, start = 0, end = 5)
    assertEquals(0, guess.place(last, 0, 0.1f, emptyList()).start)
  }

  @Test
  fun theSpeedComesFromTheHeardSentences() {
    fun heard(section: Int, start: Int, time: Long) =
      ShownSentence(section, start..start + 9, startMs = time, endMs = time + 1000)
    assertEquals(0.02f, guess.pace(listOf(heard(0, 500, 0), heard(1, 700, 60_000))))
    // product: two works of one ebook, so the distance says nothing about the voice.
    assertEquals(null, guess.pace(listOf(heard(0, 0, 0), heard(3, 900, 60_000))))
    assertEquals(null, guess.pace(listOf(heard(0, 0, 0), heard(0, 300, 20_000))))
    assertEquals(null, guess.pace(emptyList()))
  }
}
