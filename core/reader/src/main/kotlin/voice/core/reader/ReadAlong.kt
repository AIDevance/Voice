package voice.core.reader

import java.lang.ref.WeakReference
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import voice.core.alignment.HeardWord
import voice.core.data.Chapter
import voice.core.logging.api.Logger
import voice.core.speech.Sound
import voice.core.speech.SpeechRecognizer
import voice.ebook.EbookText

@OptIn(ExperimentalCoroutinesApi::class)
class ReadAlong
internal constructor(
  private val files: HeardFiles,
  private val pieces: (Chapter, Long) -> Flow<Sound>,
  private val openRecognizer: suspend () -> SpeechRecognizer?,
) {

  // perf: a second recognizer doubles the memory, so the page and the preparation take turns.
  private val engine = Mutex()
  private val reading = MutableStateFlow<List<Chapter>?>(null)
  private val preparing = MutableStateFlow<List<Chapter>?>(null)
  private val sounds =
    mutableMapOf<List<Chapter>, WeakReference<MutableStateFlow<List<HeardSound>>>>()

  fun sentences(
    chapters: List<Chapter>,
    ebook: EbookText,
    time: StateFlow<Long>,
    marks: Flow<List<Mark>> = flowOf(emptyList()),
  ): Flow<List<ShownSentence>> = channelFlow {
    val recordings = chapters.recordings()
    val book = BookSentences(ebook)
    val heard = sounds(chapters, recordings)
    launch {
      preparing
        .map { it == chapters }
        .distinctUntilChanged()
        .collectLatest { prepared ->
          if (!prepared) engine.withLock { hear(recordings, heard, time, whole = false) }
        }
    }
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
    .onStart { reading.value = chapters }
    .onCompletion {
      val _ = reading.compareAndSet(chapters, null)
    }
    .flowOn(Dispatchers.Default)

  // product: the page of another book goes first, because someone looks at it now.
  fun prepare(chapters: List<Chapter>, time: StateFlow<Long>): Flow<Float> = channelFlow {
    val recordings = chapters.recordings()
    val heard = sounds(chapters, recordings)
    val progress = heard.progress(recordings)
    val report = launch { progress.collect { send(it) } }
    reading
      .map { it != null && it != chapters }
      .distinctUntilChanged()
      .transformLatest { busy ->
        if (!busy) {
          engine.withLock { hear(recordings, heard, time, whole = true) }
          emit(Unit)
        }
      }
      .first()
    // order: the last piece can finish before the report of it goes out.
    report.cancelAndJoin()
    send(progress.first())
  }
    .onStart { preparing.value = chapters }
    .onCompletion {
      val _ = preparing.compareAndSet(chapters, null)
    }
    .flowOn(Dispatchers.Default)

  fun progress(chapters: List<Chapter>): Flow<Float> = flow {
    val recordings = chapters.recordings()
    emitAll(sounds(chapters, recordings).progress(recordings))
  }
    .flowOn(Dispatchers.Default)

  private fun Flow<List<HeardSound>>.progress(recordings: List<Recording>): Flow<Float> {
    val length = recordings.sumOf { it.chapter.duration }.coerceAtLeast(1)
    return map { sounds -> 100 * sounds.sumOf { it.toMs - it.fromMs } / length / 100f }
      .distinctUntilChanged()
  }

  private fun sounds(chapters: List<Chapter>, recordings: List<Recording>) =
    synchronized(sounds) {
      sounds[chapters]?.get()
        ?: MutableStateFlow(
            recordings
              .flatMap { recording ->
                files.read(recording.chapter).map { it.movedBy(recording.startMs) }
              }
              .sortedBy { it.fromMs },
          )
          .also { sounds[chapters] = WeakReference(it) }
    }

  private suspend fun hear(
    recordings: List<Recording>,
    heard: MutableStateFlow<List<HeardSound>>,
    time: StateFlow<Long>,
    whole: Boolean,
  ) {
    openRecognizer()?.use { hear(recordings, heard, time, whole, it) }
  }

  private suspend fun hear(
    recordings: List<Recording>,
    heard: MutableStateFlow<List<HeardSound>>,
    time: StateFlow<Long>,
    whole: Boolean,
    recognizer: SpeechRecognizer,
  ) {
    val readable = recordings.toMutableList()
    fun next(now: Long, ahead: Long): Gap? =
      if (whole) {
        readable.nextGap(heard.value, now - BEFORE_MS, Long.MAX_VALUE)
          ?: readable.nextGap(heard.value, 0, Long.MAX_VALUE)
      } else readable.nextGap(heard.value, now - BEFORE_MS, now + ahead)
    while (true) {
      val gap =
        if (whole) next(time.value, AHEAD_MS) ?: return
        else time.mapNotNull { next(it, AHEAD_MS / 2) }.first()
      try {
        hear(gap, heard, recognizer) { from ->
          val next = next(time.value, AHEAD_MS)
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
