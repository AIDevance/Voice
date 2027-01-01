package voice.core.reader

import java.io.File
import java.security.MessageDigest
import voice.core.alignment.HeardWord
import voice.core.data.Chapter

internal class HeardFiles(private val folder: File) {

  fun read(chapter: Chapter): List<HeardSound> {
    val file = file(chapter)
    return if (file.exists()) file.useLines { lines -> lines.mapNotNull(::parse).toList() }
    else emptyList()
  }

  fun add(chapter: Chapter, sound: HeardSound) {
    val _ = folder.mkdirs()
    val words = sound.words.joinToString("") { " ${it.text} ${it.startMs} ${it.endMs}" }
    file(chapter).appendText("\n${sound.fromMs} ${sound.toMs}$words$END")
  }

  private fun parse(line: String): HeardSound? {
    // guard: the phone can stop in the middle of a line.
    if (!line.endsWith(END)) return null
    val fields = line.removeSuffix(END).split(' ')
    return HeardSound(
      fromMs = fields[0].toLong(),
      toMs = fields[1].toLong(),
      words =
        fields.drop(2).chunked(3).map { (text, start, end) ->
          HeardWord(text, start.toLong(), end.toLong())
        },
    )
  }

  private fun file(chapter: Chapter): File {
    val sound =
      listOf(
        METHOD,
        chapter.id.value,
        chapter.fileLastModified.toEpochMilliseconds(),
        chapter.fileSize,
      )
    val digest = MessageDigest.getInstance("SHA-256").digest(sound.joinToString("|").toByteArray())
    return File(folder, digest.toHexString())
  }
}

private const val END = " ."

// product: words of another model or another way to cut the sound do not fit together.
private const val METHOD = "en-1, method 1"
