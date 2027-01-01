package voice.core.speech

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SoundReaderTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val beeps = File(context.cacheDir, "beeps.m4b")

  init {
    javaClass.getResourceAsStream("/beeps.m4b")!!.use { input ->
      beeps.outputStream().use {
        val _ = input.copyTo(it)
      }
    }
  }

  @Test
  fun beepsAreHeardAtTheirTime() {
    assertTimes(listOf(2_000, 10_000, 70_000), beepTimes(fromMs = 0))
  }

  @Test
  fun readingStartsInTheMiddle() {
    assertTimes(listOf(70_000), beepTimes(fromMs = 30_000))
  }

  private fun beepTimes(fromMs: Long): List<Long> = runBlocking {
    SoundReader(context).pieces(Uri.fromFile(beeps), fromMs).toList().map { piece ->
      piece.startMs + loudness(piece.samples).indexOfFirst { it > -30 } * STEP_MS
    }
  }

  private fun assertTimes(expected: List<Long>, actual: List<Long>) {
    assertEquals(expected.size, actual.size, "$actual")
    assertTrue(expected.zip(actual).all { (a, b) -> abs(a - b) <= 2 * STEP_MS }, "$actual")
  }
}
