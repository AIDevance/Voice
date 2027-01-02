package voice.features.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import voice.core.data.BookId
import voice.core.data.repo.BookRepository
import voice.core.reader.Mark
import voice.core.reader.ReadAlong
import voice.core.reader.ShownSentence
import voice.core.speech.SpeechModelDownloader
import voice.ebook.EbookText

@ContributesTo(AppScope::class)
interface ReaderGraph {
  val books: BookRepository
  val readAlong: ReadAlong
  val speechModel: SpeechModelDownloader
  val texts: ReaderTexts
}

@Composable
internal fun ReaderGraph.rememberSentences(
  audiobook: String,
  ebook: EbookText,
  time: Long,
  modelReady: Boolean,
  cues: List<Cue>,
): State<List<ShownSentence>> {
  val clock = remember { MutableStateFlow(time) }
  SideEffect { clock.value = time }
  return remember(modelReady) {
      flow {
        val chapters = books.get(BookId(audiobook))?.chapters.orEmpty()
        val marks = snapshotFlow { cues.map { Mark(it.time, it.section, it.start) } }
        emitAll(readAlong.sentences(chapters, ebook, clock, marks))
      }
    }
    .collectAsStateWithLifecycle(emptyList())
}

@Composable
internal fun ReaderGraph.rememberChapterStarts(audiobook: String): State<List<Long>> =
  produceState(emptyList(), audiobook) {
    var start = 0L
    value =
      books.get(BookId(audiobook))?.chapters.orEmpty().flatMap { chapter ->
        val from = start
        start += chapter.duration
        chapter.chapterMarks.map { from + it.startMs }
      }
  }
