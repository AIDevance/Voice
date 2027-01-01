package voice.core.speech

import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class Sound(val startMs: Long, val samples: FloatArray) {
  val endMs: Long
    get() = startMs + samples.size / (SAMPLE_RATE / 1000)
}

fun cutAtPauses(sound: FloatArray): List<IntRange> {
  val cuts = Cuts(sound)
  return cuts.spoken(cuts.ended.plusElement(cuts.open))
}

internal fun Flow<Sound>.cutAtPauses(): Flow<Sound> = flow {
  val waiting = mutableListOf<Sound>()
  var size = 0
  collect { sound ->
    waiting += sound
    size += sound.samples.size
    if (size >= PART) {
      val part = waiting.joined()
      val cuts = Cuts(part.samples)
      cuts.spoken(cuts.ended).forEach { emit(part.piece(it)) }
      val rest = part.piece(cuts.open.first * STEP until size)
      waiting.clear()
      waiting += rest
      size = rest.samples.size
    }
  }
  if (waiting.isNotEmpty()) {
    val part = waiting.joined()
    cutAtPauses(part.samples).forEach { emit(part.piece(it)) }
  }
}

private fun List<Sound>.joined(): Sound {
  val samples = FloatArray(sumOf { it.samples.size })
  var end = 0
  forEach {
    val _ = it.samples.copyInto(samples, end)
    end += it.samples.size
  }
  return Sound(first().startMs, samples)
}

private fun Sound.piece(range: IntRange) =
  Sound(
    startMs = startMs + range.first / (SAMPLE_RATE / 1000),
    samples = samples.copyOfRange(range.first, range.last + 1),
  )

private class Cuts(sound: FloatArray) {

  private val levels = loudness(sound)
  // guard: sound without a pause is as loud at its tenth percentile as anywhere else.
  private val silence =
    if (levels.isEmpty()) 0.0
    else max(min(levels.percentile(0.1) + 8, levels.percentile(0.95) - 3), -58.0)

  val ended = mutableListOf<IntRange>()
  val open: IntRange

  init {
    var start = 0
    var quiet = 0
    for (step in levels.indices) {
      quiet = if (levels[step] < silence) quiet + 1 else 0
      val length = step + 1 - start
      val end =
        when {
          quiet >= PAUSE && length >= SHORTEST -> step + 1 - quiet / 2
          length >= LONGEST ->
            quietestStep(levels, max(start + SHORTEST, step + 1 - LONGEST / 2)..step)
          else -> continue
        }
      ended += start until end
      start = end
    }
    open = start until levels.size
  }

  fun spoken(pieces: List<IntRange>): List<IntRange> =
    pieces
      .filter { piece -> piece.any { levels[it] >= silence } }
      .map { it.first * STEP until (it.last + 1) * STEP }
}

// perf: a minute of sound is long enough to tell a pause from speech, and takes 4 MB.
private const val PART = 60 * SAMPLE_RATE

// platform: the model gives an empty text for more than about nine seconds of sound.
private const val LONGEST = 9000 / STEP_MS
private const val SHORTEST = 1000 / STEP_MS
private const val PAUSE = 450 / STEP_MS

private fun quietestStep(levels: DoubleArray, steps: IntRange): Int = steps.minBy { step ->
  (step - 1..step + 1).sumOf { if (it in steps) levels[it] else 0.0 }
}
