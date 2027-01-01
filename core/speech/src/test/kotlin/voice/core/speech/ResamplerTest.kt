package voice.core.speech

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResamplerTest {

  @Test
  fun aVoiceKeepsItsPitchLoudnessAndPlace() {
    for (rate in listOf(8_000, 11_025, 22_050, 24_000, 32_000, 44_100, 48_000)) {
      val resampled = Resampler(rate).resample(tone(1000, rate))
      assertTrue(abs(resampled.size - SAMPLE_RATE) < 50, "$rate: ${resampled.size}")
      val expected = tone(1000, SAMPLE_RATE)
      val error = (100 until resampled.size - 100).maxOf { abs(resampled[it] - expected[it]) }
      assertTrue(error < 0.01, "$rate: $error")
    }
  }

  @Test
  fun aHighToneDoesNotBecomeALowOne() {
    val resampled = Resampler(44_100).resample(tone(10_000, 44_100))
    val loudness = sqrt(resampled.drop(100).sumOf { it.toDouble() * it } / resampled.size)
    assertTrue(loudness < 0.001, "$loudness")
  }

  @Test
  fun partsGiveTheSameSoundAsTheWhole() {
    val sound = tone(440, 44_100)
    val whole = Resampler(44_100).resample(sound)
    val resampler = Resampler(44_100)
    val parts =
      sound.toList().chunked(1152).flatMap { resampler.resample(it.toFloatArray()).toList() }
    assertEquals(whole.toList(), parts)
  }

  private fun tone(hertz: Int, rate: Int) =
    FloatArray(rate) { (0.5 * sin(2 * PI * hertz * it / rate)).toFloat() }
}
