package voice.ebook

import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParserException

class DefaultEbookReader : EbookReader {
  override fun read(input: InputStream): EbookText {
    try {
      return readArchive(input)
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
      return ZipFile(file).use { zip -> readEpub(Archive(zip)) }
    } finally {
      file.delete()
    }
  }
}

internal class Archive(private val zip: ZipFile) {
  private var remaining = 64L * 1024 * 1024

  fun contains(path: String) = zip.getEntry(path) != null

  fun xml(path: String): Xml {
    val entry = zip.getEntry(path) ?: throw EbookFormatException("Missing book entry")
    if (entry.size !in 0..minOf(remaining, 16777216L)) throw EbookFormatException("Entry too large")
    remaining -= entry.size
    return zip.getInputStream(entry).use { parseXml(LimitedInput(it, entry.size).buffered()) }
  }
}
