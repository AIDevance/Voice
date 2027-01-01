package voice.features.reader

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
  fun theHeardSentenceOpensItsSection() {
    prefs.edit().clear().commit()
    val heard = listOf(ShownSentence(section = 1, range = 0..4, startMs = 1000, endMs = 2000))
    val time = mutableLongStateOf(0)
    compose.setContent {
      VoiceTheme {
        Column { ReaderPage(book, prefs, "book", time.longValue, true, {}, {}, heard) }
      }
    }
    val _ = compose.onNodeWithText("First line.", substring = true).assertExists()
    compose.runOnIdle { time.longValue = 1500 }
    val _ = compose.onNodeWithText("Last.").assertExists()
  }
}
