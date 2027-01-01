package voice.ebook

import voice.ebook.Paragraph.Kind

internal fun readEpub(archive: Archive): EbookText {
  val container = archive.xml("META-INF/container.xml")
  val path =
    container.required("rootfiles").required("rootfile")["full-path"]
      ?: throw EbookFormatException("Missing package path")
  val opf = archive.xml(path)
  val metadata = opf.required("metadata")
  val chapters = Chapters()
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
  val contents = readContents(archive, path, opf)
  for (ref in opf.required("spine").elements) {
    if (ref.name != "itemref" || ref["linear"] == "no") continue
    val item = items[ref["idref"]] ?: throw EbookFormatException("Missing spine item")
    if ("nav" in item["properties"].orEmpty().split(Regex("\\s+"))) continue
    val href = item["href"] ?: throw EbookFormatException("Missing chapter path")
    val uri = link(path, href)
    val chapter = uri.file ?: throw EbookFormatException("Invalid chapter path")
    if (
      uri.isAbsolute || uri.authority != null || ".." in chapter.split('/') || chapter in encrypted
    ) {
      throw EbookFormatException("Invalid or locked chapter")
    }
    val body = archive.xml(chapter).required("body")
    if (contents.isEmpty()) {
      chapters.start(0)
      EpubBody(chapters, null).read(body, -1, Kind.Text)
    } else {
      val ids = body.visible().mapNotNull { it["id"] }.toSet()
      val (inside, top) = contents[chapter].orEmpty().partition { it.id in ids }
      for (entry in top) chapters.start(entry.level, entry.title)
      EpubBody(chapters, inside.groupByTo(mutableMapOf()) { it.id }).read(body, 0, Kind.Text)
    }
  }
  return EbookText(
    metadata.child("title")?.value().orEmpty(),
    metadata.elements.filter { it.name == "creator" }.map { it.value() },
    metadata.child("language")?.value(),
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
    "caption",
    "thead",
    "tbody",
    "tfoot",
    "tr",
    "th",
    "td",
    "dl",
    "dt",
    "dd",
    "hr",
  )

private fun Xml.skip() =
  name in excluded ||
    this["hidden"] != null ||
    this["aria-hidden"] == "true" ||
    listOfNotNull(this["type"], this["role"]).any { it.split(Regex("\\s+")).any(roles::contains) }

private fun Xml.visible(): Sequence<Xml> =
  elements.asSequence().filterNot(Xml::skip).flatMap { sequenceOf(it) + it.visible() }

private val aroundBreak = Regex(" *\n *")
private val spaces = Regex(" {2,}")

/** [marks] are the places where the table of contents starts a section. Without it, headings do. */
private class EpubBody(
  private val chapters: Chapters,
  private val marks: MutableMap<String?, MutableList<Entry>>?,
) {
  private fun start(depth: Int) {
    if (marks == null) chapters.start(depth)
  }

  private fun entriesAt(node: Xml): List<Entry> {
    if (marks.isNullOrEmpty()) return emptyList()
    val whole = node.name == "p" || node.name in headings
    val nodes = sequenceOf(node) + if (whole) node.visible() else emptySequence()
    return nodes.mapNotNull { marks.remove(it["id"]) }.flatten().toList()
  }

  fun read(parent: Xml, depth: Int, kind: Kind, pre: Boolean = false) {
    val text = StringBuilder()
    fun flush() {
      chapters.add(
        if (pre) text.toString() else text.replace(aroundBreak, "\n").replace(spaces, " "),
        kind,
      )
      text.clear()
    }
    fun visit(node: Xml) {
      for (part in node.content) {
        if (part is String) text.append(if (pre) part else part.flow())
        if (part !is Xml || part.skip()) continue
        val entries = entriesAt(part)
        if (entries.isNotEmpty()) flush()
        for (entry in entries) chapters.start(entry.level, entry.title)
        when (part.name) {
          "br" -> text.append('\n')
          in headings -> {
            flush()
            start(maxOf(depth, part.name.last().digitToInt() - 1))
            read(part, depth, Kind.Heading)
          }
          in blocks -> {
            flush()
            val section = part.name == "section" || part.name == "article"
            if (section) start(depth + 1)
            val childKind =
              when {
                part.name == "blockquote" -> Kind.Quote
                part.name == "pre" || part["type"] == "z3998:verse" -> Kind.Verse
                else -> kind
              }
            read(part, if (section) depth + 1 else depth, childKind, pre || part.name == "pre")
            if (section) start(maxOf(0, depth))
          }
          else -> visit(part)
        }
      }
    }
    visit(parent)
    flush()
  }
}
