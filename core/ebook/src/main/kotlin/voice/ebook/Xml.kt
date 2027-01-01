package voice.ebook

import java.io.InputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

internal class Xml(val name: String, private val attributes: Map<String, String>) {
  val content = mutableListOf<Any>()
  val elements
    get() = content.filterIsInstance<Xml>()

  operator fun get(key: String) = attributes[key]

  fun child(tag: String) = elements.firstOrNull { it.name == tag }

  fun required(tag: String) = child(tag) ?: throw EbookFormatException("Missing $tag")

  fun value(): String = buildString { appendText(this@Xml) }.flow().trim()

  private fun StringBuilder.appendText(node: Xml) {
    for (part in node.content) if (part is Xml) appendText(part) else append(part)
  }
}

private val space = Regex("[ \t\r\n\u000C]+")

// format: A file breaks its lines at any place. This is the white space that a browser shows.
internal fun String.flow() = replace(space, " ")

internal fun parseXml(input: InputStream): Xml {
  val parser = XmlPullParserFactory.newInstance().newPullParser()
  parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
  parser.setInput(input, null)
  parser.defineEntityReplacementText("nbsp", "\u00a0")
  val root = Xml("", emptyMap())
  val stack = mutableListOf(root)
  var nodes = 0
  while (true) {
    if (++nodes > 400000) throw EbookFormatException("Too many XML events")
    when (parser.nextToken()) {
      XmlPullParser.END_DOCUMENT -> break
      XmlPullParser.DOCDECL -> {
        if ('[' in parser.text.orEmpty()) throw EbookFormatException("Unsupported XML declarations")
      }
      XmlPullParser.START_TAG -> {
        if (stack.size > 96) throw EbookFormatException("XML is too complex")
        val element =
          Xml(
            parser.name,
            (0 until parser.attributeCount).associate {
              parser.getAttributeName(it) to parser.getAttributeValue(it)
            },
          )
        stack.last().content.add(element)
        stack.add(element)
      }
      XmlPullParser.END_TAG -> stack.removeAt(stack.lastIndex)
      XmlPullParser.TEXT,
      XmlPullParser.CDSECT -> {
        if (stack.size == 1 && parser.text.isNotBlank())
          throw EbookFormatException("Text outside root")
        if (stack.last().name != "binary") stack.last().content.add(parser.text)
      }
      XmlPullParser.ENTITY_REF -> {
        val value =
          parser.text
            ?: when (parser.name) {
              "nbsp" -> "\u00a0"
              else -> throw EbookFormatException("Unknown XML entity")
            }
        stack.last().content.add(value)
      }
    }
  }
  if (stack.size != 1) throw EbookFormatException("Incomplete XML")
  return root.elements.singleOrNull() ?: throw EbookFormatException("Expected one XML root")
}

internal class LimitedInput(input: InputStream, private var remaining: Long) :
  java.io.FilterInputStream(input) {
  override fun read(): Int {
    val result = super.read()
    if (result >= 0) count(1)
    return result
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    val result = super.read(buffer, offset, minOf(length.toLong(), remaining + 1).toInt())
    if (result > 0) count(result)
    return result
  }

  private fun count(amount: Int) {
    remaining -= amount
    if (remaining < 0) throw EbookFormatException("Book exceeds size limit")
  }
}
