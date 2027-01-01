package voice.core.reader

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import voice.core.alignment.HeardWord
import voice.core.data.Chapter
import voice.core.data.ChapterId

class HeardSoundTest {

  @get:Rule val folder = TemporaryFolder()

  private val sound =
    HeardSound(0, 2000, listOf(HeardWord("don't", 100, 400), HeardWord("stop", 500, 900)))

  @Test
  fun `a file keeps every sound`() {
    val files = HeardFiles(folder.root)
    files.add(chapter("one"), sound)
    files.add(chapter("one"), HeardSound(2000, 3000, emptyList()))

    assertEquals(
      listOf(sound, HeardSound(2000, 3000, emptyList())),
      files.read(chapter("one")),
    )
    assertEquals(emptyList(), files.read(chapter("two")))
  }

  @Test
  fun `a changed audio file starts again`() {
    val files = HeardFiles(folder.root)
    files.add(chapter("one"), sound)

    assertEquals(emptyList(), files.read(chapter("one").copy(fileSize = 2)))
  }

  @Test
  fun `a line that was not finished costs only itself`() {
    val files = HeardFiles(folder.root)
    files.add(chapter("one"), sound)
    val file: File = folder.root.listFiles()!!.single()
    file.appendText("\n2000 3000 half 2100 22")
    files.add(chapter("one"), sound.movedBy(3000))

    assertEquals(listOf(sound, sound.movedBy(3000)), files.read(chapter("one")))
  }

  @Test
  fun `the next gap skips what is heard and goes to the next file`() {
    val recordings = listOf(chapter("one"), chapter("two")).recordings()
    val heard = listOf(HeardSound(0, 4000, emptyList()), HeardSound(6000, 10_000, emptyList()))

    val inside = recordings.nextGap(heard, fromMs = 1000, untilMs = 20_000)!!
    assertEquals(4000L to 6000L, inside.fromMs to inside.toMs)

    val next = recordings.nextGap(heard, fromMs = 7000, untilMs = 20_000)!!
    assertEquals("two", next.recording.chapter.id.value)
    assertEquals(10_000L to 20_000L, next.fromMs to next.toMs)

    assertNull(recordings.nextGap(heard, fromMs = 7000, untilMs = 9000))
    assertNull(recordings.nextGap(heard, fromMs = 20_000, untilMs = 90_000))
  }

  private fun chapter(name: String) =
    Chapter(
      id = ChapterId(name),
      name = null,
      duration = 10_000,
      fileLastModified = Instant.fromEpochMilliseconds(0),
      fileSize = 1,
      markData = emptyList(),
    )
}
