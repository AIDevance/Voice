package voice.core.reader

import kotlin.math.max
import kotlin.math.min
import voice.core.alignment.HeardWord
import voice.core.data.Chapter

internal data class HeardSound(val fromMs: Long, val toMs: Long, val words: List<HeardWord>) {

  fun movedBy(ms: Long) =
    HeardSound(
      fromMs = fromMs + ms,
      toMs = toMs + ms,
      words = words.map { it.copy(startMs = it.startMs + ms, endMs = it.endMs + ms) },
    )
}

internal class Recording(val chapter: Chapter, val startMs: Long) {
  val endMs = startMs + chapter.duration
}

internal fun List<Chapter>.recordings(): List<Recording> {
  var start = 0L
  return map { chapter -> Recording(chapter, start).also { start = it.endMs } }
}

internal class Gap(val recording: Recording, val fromMs: Long, val toMs: Long)

internal fun List<Recording>.nextGap(heard: List<HeardSound>, fromMs: Long, untilMs: Long): Gap? {
  for (recording in this) {
    var from = max(fromMs, recording.startMs)
    for (sound in heard) if (from in sound.fromMs until sound.toMs) from = sound.toMs
    if (from >= recording.endMs) continue
    if (from >= untilMs) return null
    val known = heard.firstOrNull { it.fromMs > from }?.fromMs ?: recording.endMs
    return Gap(recording, from, min(known, recording.endMs))
  }
  return null
}
