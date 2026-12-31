package voice.ebook

import java.net.URI
import voice.ebook.Paragraph.Kind

internal fun readEpub(archive: Archive): EbookText {
  val container = archive.xml("META-INF/container.xml")
  val path =
    container.required("rootfiles").required("rootfile")["full-path"]
      ?: throw EbookFormatException("Missing package path")
  val opf = archive.xml(path)
  val metadata = opf.required("metadata")
  val language = metadata.child("language")?.value()?.trim()
  val chapters = Chapters(language)
  val items = opf.required("manifest").elements.associateBy { it["id"] }
  val encrypted =
    if (archive.contains("META-INF/encryption.xml")) {
      archive
        .xml("META-INF/encryption.xml")
        .elements
        .map {
          it.required("CipherData").required("CipherReference")["URI"]
        }
        .also { if (it.isEmpty()) throw EbookFormatException("Invalid encryption descriptor") }
    } else emptyList()
  val base = URI(null, null, "/$path", null)
  for (ref in opf.required("spine").elements) {
    if (ref.name != "itemref" || ref["linear"] == "no") continue
    val item = items[ref["idref"]] ?: throw EbookFormatException("Missing spine item")
    if ("nav" in item["properties"].orEmpty().split(Regex("\\s+"))) continue
    val href = item["href"] ?: throw EbookFormatException("Missing chapter path")
    val uri = base.resolve(href)
    val chapter = uri.path?.removePrefix("/") ?: throw EbookFormatException("Invalid chapter path")
    if (
      uri.isAbsolute || uri.authority != null || ".." in chapter.split('/') || chapter in encrypted
    ) {
      throw EbookFormatException("Invalid or locked chapter")
    }
    chapters.start(0)
    val body = archive.xml(chapter).required("body")
    readBlocks(body, chapters, -1, Kind.Text)
  }
  return EbookText(
    metadata.child("title")?.value()?.trim().orEmpty(),
    metadata.elements.filter { it.name == "creator" }.map { it.value().trim() },
    language,
    chapters.finish(),
  )
}

private val excluded = setOf("script", "style", "nav", "noscript", "svg", "template")
private val roles =
  setOf(
    "toc",
    "pagebreak",
    "noteref",
    "footnote",
    "endnote",
    "footnotes",
    "endnotes",
    "doc-pagebreak",
    "doc-noteref",
    "doc-footnote",
    "doc-endnote",
    "doc-toc",
  )
private val headings = setOf("h1", "h2", "h3", "h4", "h5", "h6")
private val blocks =
  setOf(
    "p",
    "div",
    "section",
    "article",
    "blockquote",
    "pre",
    "li",
    "ul",
    "ol",
    "header",
    "main",
    "aside",
    "figure",
    "figcaption",
    "table",
    "tbody",
    "tr",
    "td",
  )

private fun Xml.skip() =
  name in excluded ||
    this["hidden"] != null ||
    this["aria-hidden"] == "true" ||
    listOfNotNull(this["type"], this["role"]).any { it.split(Regex("\\s+")).any(roles::contains) }

private fun readBlocks(parent: Xml, chapters: Chapters, depth: Int, kind: Kind) {
  val text = StringBuilder()
  fun flush() {
    chapters.add(text.toString(), kind)
    text.clear()
  }
  fun visit(node: Xml) {
    for (part in node.content) {
      when {
        part is String -> text.append(part)
        part !is Xml || part.skip() -> continue
        part.name == "br" -> text.append('\n')
        part.name in headings -> {
          flush()
          chapters.start(maxOf(depth, part.name.last().digitToInt() - 1))
          readBlocks(part, chapters, depth, Kind.Heading)
        }
        part.name in blocks -> {
          flush()
          val section = part.name == "section" || part.name == "article"
          if (section) chapters.start(depth + 1)
          val childKind =
            when {
              part.name == "blockquote" -> Kind.Quote
              part.name == "pre" || part["type"] == "z3998:verse" -> Kind.Verse
              else -> kind
            }
          readBlocks(part, chapters, if (section) depth + 1 else depth, childKind)
          if (section) chapters.start(maxOf(0, depth))
        }
        else -> visit(part)
      }
    }
  }
  visit(parent)
  flush()
}
