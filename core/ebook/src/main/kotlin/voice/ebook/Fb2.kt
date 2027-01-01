package voice.ebook

import voice.ebook.Paragraph.Kind

internal fun readFb2(root: Xml): EbookText {
  if (root.name != "FictionBook") throw EbookFormatException("Expected FictionBook")
  val info = root.child("description")?.child("title-info")
  val language = info?.child("lang")?.value()
  val chapters = Chapters()
  for (body in root.elements) {
    if (body.name != "body" || body["name"] in listOf("notes", "comments")) continue
    chapters.start(0, body.title())
    chapters.readBody(body, -1, Kind.Text)
  }
  val authors =
    info
      ?.elements
      .orEmpty()
      .filter { it.name == "author" }
      .mapNotNull { author ->
        val name =
          listOf("first-name", "middle-name", "last-name")
            .mapNotNull { author.child(it)?.value() }
            .joinToString(" ")
        name.ifBlank { author.child("nickname")?.value() }
      }
  return EbookText(
    info?.child("book-title")?.value().orEmpty(),
    authors,
    language,
    chapters.finish(),
  )
}

private fun Chapters.readBody(parent: Xml, depth: Int, kind: Kind) {
  for (node in parent.elements) {
    when (node.name) {
      "section" -> {
        start(depth + 1, node.title())
        readBody(node, depth + 1, Kind.Text)
        start(maxOf(0, depth))
      }
      "title" -> readBody(node, depth, Kind.Heading)
      "subtitle" -> add(node.inlineText().flow(), Kind.Heading)
      "cite",
      "epigraph" -> readBody(node, depth, Kind.Quote)
      "poem",
      "stanza" -> readBody(node, depth, Kind.Verse)
      "p",
      "v",
      "text-author",
      "date",
      "td",
      "th" -> add(node.inlineText().flow(), kind)
      "table",
      "tr",
      "annotation" -> readBody(node, depth, kind)
    }
  }
}

private fun Xml.title() =
  child("title")
    ?.elements
    ?.map { it.inlineText().flow().trim() }
    ?.filter(String::isNotEmpty)
    ?.joinToString(" · ")
    ?.ifEmpty { null }

private fun Xml.inlineText(): String = buildString {
  for (part in content) {
    when (part) {
      is String -> append(part)
      is Xml -> if (part.name != "a" || part["type"] != "note") append(part.inlineText())
    }
  }
}
