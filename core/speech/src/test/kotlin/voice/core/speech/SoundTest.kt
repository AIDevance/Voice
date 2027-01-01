package voice.core.speech

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SoundTest {

  private val random = Random(3)

  @Test
  fun soundIsCutInTheMiddleOfAPause() {
    val pieces = cutAtPauses(voice(2000) + silence(1000) + voice(3000))
    assertEquals(2, pieces.size)
    assertEquals(0, pieces[0].first)
    assertTrue(abs(pieces[0].last / SAMPLES_PER_MS - 2225) <= 60, "${pieces[0]}")
    assertEquals(pieces[0].last + 1, pieces[1].first)
  }

  @Test
  fun longSpeechIsCutAtAQuietPlace() {
    val sound =
      voice(7000) + voice(200, loud = 0.02f) + voice(7000) + voice(200, loud = 0.02f) + voice(4000)
    val pieces = cutAtPauses(sound)
    assertTrue(pieces.all { it.count() <= 9000 * SAMPLES_PER_MS })
    assertTrue(pieces[0].last / SAMPLES_PER_MS in 7000..7200, "$pieces")
    assertEquals(sound.size / STEP * STEP, pieces.sumOf { it.count() })
  }

  @Test
  fun soundWithoutAPauseIsNotLost() {
    val sound = voice(20_010)
    assertEquals(sound.size, cutAtPauses(sound).sumOf { it.count() })
  }

  @Test
  fun silenceHasNoPieces() {
    assertEquals(emptyList(), cutAtPauses(silence(5000)))
    assertEquals(emptyList(), cutAtPauses(FloatArray(10)))
  }

  @Test
  fun wordsAreOnlyWhereTheSoundIs() {
    val sound = silence(510) + voice(990) + silence(600) + voice(990) + silence(300)
    val words = wordTimes(sound, "Mister Beaver", startMs = 10_000)
    assertEquals(listOf("mister", "beaver"), words.map { it.text })
    assertTrue(abs(words[0].startMs - 10_510) <= STEP_MS, "$words")
    assertTrue(abs(words[0].endMs - 11_500) <= STEP_MS, "$words")
    assertTrue(abs(words[1].startMs - 12_100) <= STEP_MS, "$words")
    assertTrue(abs(words[1].endMs - 13_090) <= STEP_MS, "$words")
  }

  @Test
  fun noTextGivesNoWords() {
    assertEquals(emptyList(), wordTimes(voice(1000), " … ", startMs = 0))
    assertEquals(emptyList(), wordTimes(FloatArray(10), "word", startMs = 0))
  }

  private fun voice(ms: Int, loud: Float = 0.3f) =
    FloatArray(ms * SAMPLES_PER_MS) {
      loud * sin(2 * PI * 200 * it / SAMPLE_RATE).toFloat() + noise()
    }

  private fun silence(ms: Int) = FloatArray(ms * SAMPLES_PER_MS) { noise() }

  private fun noise() = (random.nextFloat() - 0.5f) / 1000
}

private const val SAMPLES_PER_MS = SAMPLE_RATE / 1000
