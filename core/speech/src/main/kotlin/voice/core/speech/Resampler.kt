package voice.core.speech

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal class Resampler(sampleRate: Int) {

  private val divisor = greatestCommonDivisor(sampleRate, SAMPLE_RATE)
  private val step = sampleRate / divisor
  private val phases = SAMPLE_RATE / divisor

  // platform: sound above half of the new rate comes back as a false low tone, so it has to go.
  private val cutoff = 0.95 * min(1.0, phases.toDouble() / step)
  private val reach = ceil(ZERO_CROSSINGS / cutoff).toInt()
  private val weights =
    Array(phases) { phase ->
      FloatArray(2 * reach) { weight(it + 1 - reach - phase.toDouble() / phases) }
    }

  private var pending = FloatArray(reach - 1)
  private var phase = 0

  fun resample(sound: FloatArray): FloatArray {
    if (step == phases) return sound
    pending += sound
    var position = 0
    val resampled = FloatArray(((pending.size.toLong() * phases) / step + 1).toInt())
    var count = 0
    while (position + 2 * reach <= pending.size) {
      val weights = weights[phase]
      var sample = 0f
      for (index in weights.indices) sample += weights[index] * pending[position + index]
      resampled[count++] = sample
      position += (phase + step) / phases
      phase = (phase + step) % phases
    }
    pending = pending.copyOfRange(position, pending.size)
    return resampled.copyOf(count)
  }

  private fun weight(distance: Double): Float {
    val window = reach.toDouble()
    if (abs(distance) >= window) return 0f
    val angle = PI * cutoff * distance
    val sinc = if (angle == 0.0) 1.0 else sin(angle) / angle
    return (cutoff * sinc * (0.5 + 0.5 * cos(PI * distance / window))).toFloat()
  }
}

private const val ZERO_CROSSINGS = 12

private tailrec fun greatestCommonDivisor(a: Int, b: Int): Int =
  if (b == 0) a else greatestCommonDivisor(b, a % b)
