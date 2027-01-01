package voice.core.speech

import kotlin.math.max
import kotlin.math.min

fun cutAtPauses(sound: FloatArray): List<IntRange> {
  val levels = loudness(sound)
  if (levels.isEmpty()) return emptyList()
  // guard: sound without a pause is as loud at its tenth percentile as anywhere else.
  val silence = max(min(levels.percentile(0.1) + 8, levels.percentile(0.95) - 3), -58.0)
  val pieces = mutableListOf<IntRange>()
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
    pieces += start until end
    start = end
  }
  if (start < levels.size) pieces += start until levels.size
  return pieces
    .filter { piece -> piece.any { levels[it] >= silence } }
    .map { it.first * STEP until (it.last + 1) * STEP }
}

// platform: the model gives an empty text for more than about nine seconds of sound.
private const val LONGEST = 9000 / STEP_MS
private const val SHORTEST = 1000 / STEP_MS
private const val PAUSE = 450 / STEP_MS

private fun quietestStep(levels: DoubleArray, steps: IntRange): Int =
  steps.minBy { step ->
    (step - 1..step + 1).sumOf { if (it in steps) levels[it] else 0.0 }
  }
