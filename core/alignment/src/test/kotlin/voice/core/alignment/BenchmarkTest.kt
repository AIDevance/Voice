package voice.core.alignment

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

class BenchmarkTest {

  // mirror: .github/workflows/alignment_benchmark.yml makes these files from real recordings.
  private val folder = System.getenv("ALIGNMENT_EXPORT")?.let(::File)

  @Test
  fun realRecordingsGiveTheSameTimesAsTheBenchmark() {
    assumeTrue(folder != null)
    val files = folder!!.listFiles { file -> file.name.endsWith(".heard.tsv") }.orEmpty()
    assertTrue(files.size >= 7)
    val book = BookIndex(File(folder, "sentences.txt").readLines())
    for (file in files.sorted()) {
      val heard =
        rows(file).map { (text, start, end) -> HeardWord(text, start.toLong(), end.toLong()) }
      val expected =
        rows(File(folder, file.name.replace("heard", "expected"))).associate { (sentence, start) ->
          sentence.toInt() to start.toLong()
        }
      val times = book.sentenceTimes(heard).associate { it.sentence to it.startMs }
      val same = expected.count { (sentence, start) ->
        times[sentence]?.let { abs(it - start) <= 50 } == true
      }
      println("${file.name}: $same of ${expected.size}, ${times.size} found")
      assertTrue(same >= 0.99 * expected.size)
      assertTrue(times.size <= 1.01 * expected.size)
    }
  }

  private fun rows(file: File) = file.readLines().map { it.split('\t') }
}
