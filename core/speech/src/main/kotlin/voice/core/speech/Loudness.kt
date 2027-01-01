package voice.core.speech

import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.min

internal const val SAMPLE_RATE = 16_000
internal const val STEP_MS = 30
internal const val STEP = SAMPLE_RATE / 1000 * STEP_MS

internal fun loudness(sound: FloatArray): DoubleArray =
  DoubleArray(sound.size / STEP) { step ->
    var energy = 0.0
    for (index in step * STEP until (step + 1) * STEP) {
      energy += sound[index].toDouble() * sound[index]
    }
    10 * log10(energy / STEP + 1e-12)
  }

internal fun DoubleArray.percentile(share: Double): Double {
  val sorted = sortedArray()
  val position = share * sorted.lastIndex
  val lower = floor(position).toInt()
  val upper = min(lower + 1, sorted.lastIndex)
  return sorted[lower] + (sorted[upper] - sorted[lower]) * (position - lower)
}
