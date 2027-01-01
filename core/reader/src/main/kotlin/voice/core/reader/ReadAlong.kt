package voice.core.reader

import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import voice.core.alignment.HeardWord
import voice.core.data.Chapter
import voice.core.logging.api.Logger
import voice.core.speech.Sound
import voice.core.speech.SpeechRecognizer
import voice.ebook.EbookText

class ReadAlong
internal constructor(
  private val files: HeardFiles,
  private val pieces: (Chapter, Long) -> Flow<Sound>,
  private val openRecognizer: suspend () -> SpeechRecognizer?,
) {

  fun sentences(
    chapters: List<Chapter>,
    ebook: EbookText,
    time: StateFlow<Long>,
    marks: Flow<List<Mark>> = flowOf(emptyList()),
  ): Flow<List<ShownSentence>> = channelFlow {
    val recordings = chapters.recordings()
    val book = BookSentences(ebook)
    val heard =
      MutableStateFlow(
        recordings
          .flatMap { recording ->
            files.read(recording.chapter).map { it.movedBy(recording.startMs) }
          }
          .sortedBy { it.fromMs },
      )
    launch { openRecognizer()?.use { hear(recordings, heard, time, it) } }
    val words =
      combine(heard, time.map { it / STEP_MS * STEP_MS }.distinctUntilChanged()) { sounds, now ->
        sounds
          .filter { it.toMs > now - AROUND_MS && it.fromMs < now + AROUND_MS }
          .flatMap { it.words }
      }
    combine(words.distinctUntilChanged(), marks, ::Pair).conflate().collect { (around, known) ->
      send(book.find(around, known))
    }
  }
    .flowOn(Dispatchers.Default)

  private suspend fun hear(
    recordings: List<Recording>,
    heard: MutableStateFlow<List<HeardSound>>,
    time: StateFlow<Long>,
    recognizer: SpeechRecognizer,
  ) {
    val readable = recordings.toMutableList()
    while (true) {
      val gap =
        time.mapNotNull { readable.nextGap(heard.value, it - BEFORE_MS, it + AHEAD_MS / 2) }.first()
      try {
        hear(gap, heard, recognizer) { from ->
          val next = readable.nextGap(heard.value, time.value - BEFORE_MS, time.value + AHEAD_MS)
          next?.recording == gap.recording && next.fromMs in from..from + BEFORE_MS
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // platform: the decoders of a phone throw many kinds of exceptions for a damaged file.
        Logger.w(e, "Cannot read the sound of a chapter")
        val _ = readable.remove(gap.recording)
      }
    }
  }

  private suspend fun hear(
    gap: Gap,
    heard: MutableStateFlow<List<HeardSound>>,
    recognizer: SpeechRecognizer,
    isWanted: (Long) -> Boolean,
  ) {
    val start = gap.recording.startMs
    var from = gap.fromMs
    var wanted = true
    fun save(toMs: Long, words: List<HeardWord>) {
      val sound = HeardSound(from, toMs, words)
      files.add(gap.recording.chapter, sound.movedBy(-start))
      heard.update { known -> (known + sound).sortedBy { it.fromMs } }
      from = toMs
    }
    pieces(gap.recording.chapter, from - start)
      .takeWhile { sound ->
        wanted = isWanted(from)
        wanted && start + sound.startMs < gap.toMs
      }
      .collect { sound ->
        val to = min(start + sound.endMs, gap.toMs)
        if (to > from) {
          val words = recognizer.recognize(sound.samples, start + sound.startMs)
          save(to, words.filter { it.startMs in from until to })
        }
      }
    if (wanted && from < gap.toMs) save(gap.toMs, emptyList())
  }
}

private const val BEFORE_MS = 15_000L
private const val AHEAD_MS = 600_000L

// perf: a book in one file has ten hours of words, and each new piece of sound starts a search.
private const val AROUND_MS = 180_000L
private const val STEP_MS = 20_000L
