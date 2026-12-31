package voice.ebook

import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParserException

class DefaultEbookReader : EbookReader {
  override fun read(input: InputStream): EbookText {
    try {
      val stream = input.buffered()
      stream.mark(2)
      val zipped = stream.read() == 'P'.code && stream.read() == 'K'.code
      stream.reset()
      return if (zipped) readArchive(stream) else readFb2(parseXml(LimitedInput(stream, MAX_XML)))
    } catch (e: EbookFormatException) {
      throw e
    } catch (e: java.util.zip.ZipException) {
      throw EbookFormatException("Invalid or locked archive", e)
    } catch (e: XmlPullParserException) {
      throw EbookFormatException("Invalid XML", e)
    } catch (e: IllegalArgumentException) {
      throw EbookFormatException("Invalid ebook", e)
    }
  }

  private fun readArchive(input: InputStream): EbookText {
    val file = File.createTempFile("ebook-", ".zip")
    try {
      file.outputStream().use { LimitedInput(input, 256L * 1024 * 1024).copyTo(it) }
      return ZipFile(file).use { zip ->
        val archive = Archive(zip)
        if (archive.contains("META-INF/container.xml")) {
          readEpub(archive)
        } else {
          val entry =
            zip.entries().asSequence().singleOrNull {
              !it.isDirectory && it.name.endsWith(".fb2", ignoreCase = true)
            } ?: throw EbookFormatException("Expected one FB2 file")
          readFb2(archive.xml(entry.name))
        }
      }
    } finally {
      file.delete()
    }
  }
}

private const val MAX_XML = 16L * 1024 * 1024

internal class Archive(private val zip: ZipFile) {
  private var remaining = 64L * 1024 * 1024

  fun contains(path: String) = zip.getEntry(path) != null

  fun xml(path: String): Xml {
    val entry = zip.getEntry(path) ?: throw EbookFormatException("Missing book entry")
    if (entry.size !in 0..minOf(remaining, MAX_XML)) throw EbookFormatException("Entry too large")
    remaining -= entry.size
    return zip.getInputStream(entry).use { parseXml(LimitedInput(it, entry.size).buffered()) }
  }
}
