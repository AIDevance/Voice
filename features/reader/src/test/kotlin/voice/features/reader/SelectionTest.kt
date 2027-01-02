package voice.features.reader

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import voice.core.reader.ShownSentence
import voice.core.ui.VoiceTheme
import voice.ebook.DefaultEbookReader

@RunWith(AndroidJUnit4::class)
class SelectionTest {
  @get:Rule val compose = createComposeRule()

  private val book =
    DefaultEbookReader()
      .read(
        "<FictionBook><body><section><p>First line.</p><p>Next line.</p></section><section><p>Last.</p></section></body></FictionBook>"
          .byteInputStream(),
      )
  private val prefs =
    ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test", 0)

  @Test
  fun selectionSurvivesPlaybackInAnotherSection() {
    prefs.edit().clear().putStringSet("marks:book", setOf("100:1:0:5")).commit()
    val time = mutableLongStateOf(0)
    compose.setContent {
      VoiceTheme {
        Column { ReaderPage(book, prefs, "book", time.longValue, true, {}, {}) }
      }
    }
    val node = compose.onNodeWithText("First line.", substring = true)
    node.performSemanticsAction(SemanticsActions.SetSelection) { check(it(2, 18, false)) }
    compose.runOnIdle { time.longValue = 120 }
    compose.waitForIdle()
    assertEquals(
      TextRange(2, 18),
      node.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
    )
  }

  @Test
  fun thePageOpensAtTheLastPlaceBeforeTheSearchEnds() {
    prefs.edit().clear().putString("place:book", "100:1:0:5").commit()
    compose.setContent {
      VoiceTheme {
        Column { ReaderPage(book, prefs, "book", 120, false, {}, {}) }
      }
    }
    compose.onNodeWithText("Last.", substring = true).assertExists()
  }

  @Test
  fun aJumpMovesThePageBeforeTheSearchEnds() {
    prefs.edit().clear().putString("place:book", "100:0:0:5").commit()
    val time = mutableLongStateOf(100)
    compose.setContent {
      VoiceTheme {
        Column { ReaderPage(book, prefs, "book", time.longValue, true, {}, {}) }
      }
    }
    val _ = compose.onNodeWithText("First line.", substring = true).assertExists()
    compose.runOnIdle { time.longValue = 600_000 }
    val _ = compose.onNodeWithText("Last.").assertExists()
  }

  @Test
  fun aMarkOfTheListenerReachesTheSearchAndIsKept() {
    prefs.edit().clear().commit()
    val marks = prefs.marks("book")
    compose.setContent {
      VoiceTheme {
        Column { ReaderPage(book, prefs, "book", 700, false, {}, {}, cues = marks) }
      }
    }
    compose.onNodeWithText("First line.", substring = true).performSemanticsAction(
      SemanticsActions.SetSelection,
    ) {
      check(it(2, 8, false))
    }
    compose.onNodeWithText("Sync audio here").performSemanticsAction(SemanticsActions.OnClick)
    compose.waitForIdle()
    assertEquals(listOf(Cue(700, 0, 2, 8)), marks.toList())
    assertEquals(marks.toList(), prefs.marks("book").toList())

    compose.onNodeWithText("Find automatically").performSemanticsAction(SemanticsActions.OnClick)
    compose.waitForIdle()
    assertEquals(emptyList(), marks.toList())
    assertEquals(emptyList(), prefs.marks("book").toList())
  }

  @Test
  fun aWrongMarkIsFoundByItsTextOrItsTime() {
    val mark = Cue(time = 100_000, section = 1, start = 10, end = 20)
    val marks = listOf(Cue(time = 0, section = 1, start = 50, end = 60), mark)
    assertEquals(mark, marks.markNear(900_000, 1, TextRange(15, 30)))
    assertEquals(mark, marks.markNear(120_000, 0, TextRange(0, 5)))
    assertEquals(null, marks.markNear(900_000, 0, TextRange(15, 30)))
  }

  @Test
  fun thePreparationStartsAndPauses() {
    val calls = mutableListOf<String>()
    var state by mutableStateOf<WorkInfo.State?>(null)
    compose.setContent {
      VoiceTheme {
        PreparationRow(
          Preparation(0.34f, state, true, { calls += "start, charging $it" }, { calls += "pause" }),
        )
      }
    }
    compose
      .onNodeWithText("Only while charging", useUnmergedTree = false)
      .performSemanticsAction(SemanticsActions.OnClick)
    compose
      .onNodeWithText("Prepare the whole book")
      .performSemanticsAction(SemanticsActions.OnClick)
    compose.runOnIdle { state = WorkInfo.State.RUNNING }
    val _ = compose.onNodeWithText("Prepared: 34%").assertExists()
    compose.onNodeWithText("Pause").performSemanticsAction(SemanticsActions.OnClick)
    assertEquals(listOf("start, charging false", "pause"), calls)
  }

  @Test
  fun theHeardSentenceOpensItsSection() {
    prefs.edit().clear().commit()
    val heard = listOf(ShownSentence(section = 1, range = 0..4, startMs = 60_000, endMs = 61_000))
    val time = mutableLongStateOf(0)
    compose.setContent {
      VoiceTheme {
        Column { ReaderPage(book, prefs, "book", time.longValue, true, {}, {}, heard) }
      }
    }
    val _ = compose.onNodeWithText("First line.", substring = true).assertExists()
    compose.runOnIdle { time.longValue = 60_500 }
    val _ = compose.onNodeWithText("Last.").assertExists()
  }

  @Test
  fun aChapterOpensBeforeItsFirstWord() {
    prefs.edit().clear().commit()
    val heard = listOf(ShownSentence(section = 1, range = 0..4, startMs = 990, endMs = 2000))
    compose.setContent {
      VoiceTheme { Column { ReaderPage(book, prefs, "book", 0, false, {}, {}, heard) } }
    }
    val _ = compose.onNodeWithText("Last.").assertExists()
  }

  @Test
  fun thePageStaysInThePauseBeforeTheNextChapter() {
    prefs.edit().clear().commit()
    val heard =
      listOf(
        ShownSentence(section = 0, range = 0..10, startMs = 0, endMs = 1000),
        ShownSentence(section = 1, range = 0..4, startMs = 5000, endMs = 6000),
      )
    val time = mutableLongStateOf(500)
    compose.setContent {
      VoiceTheme {
        Column { ReaderPage(book, prefs, "book", time.longValue, true, {}, {}, heard) }
      }
    }
    compose.runOnIdle { time.longValue = 3000 }
    val _ = compose.onNodeWithText("First line.", substring = true).assertExists()
    compose.runOnIdle { time.longValue = 5000 }
    val _ = compose.onNodeWithText("Last.").assertExists()
  }

  @Test
  fun aJumpIntoAPauseShowsTheNextSentence() {
    val first = ShownSentence(section = 0, range = 0..10, startMs = 0, endMs = 1000)
    val second = ShownSentence(section = 0, range = 13..22, startMs = 1000, endMs = 2000)
    val third = ShownSentence(section = 1, range = 0..4, startMs = 5000, endMs = 6000)
    val heard = listOf(first, second, third)
    assertEquals(third, heard.placeInPause(time = 3000, spoken = Cue(0, 0, 0, 11)))
    assertEquals(second, heard.placeInPause(time = 3000, spoken = Cue(1000, 0, 13, 23)))
    assertEquals(null, listOf(third).placeInPause(time = 7000, spoken = null))
  }
}
