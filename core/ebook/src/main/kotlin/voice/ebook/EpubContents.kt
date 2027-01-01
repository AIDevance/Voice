package voice.ebook

import java.net.URI

/** A line of the table of contents. Without an [id], the section starts at the top of its file. */
internal class Entry(val level: Int, val title: String, val id: String?)

internal fun link(from: String, href: String): URI =
  URI(null, null, "/$from", null).resolve(href.trim().replace(" ", "%20"))

internal val URI.file
  get() = path?.removePrefix("/")

/** The entries by the path of the file. Empty when the book has no table that can be used. */
internal fun readContents(archive: Archive, path: String, opf: Xml): Map<String, List<Entry>> {
  val items = opf.required("manifest").elements
  val item =
    items.firstOrNull { "nav" in it["properties"].orEmpty().split(' ') }
      ?: items.firstOrNull { it["media-type"] == "application/x-dtbncx+xml" }
      ?: return emptyMap()
  val spine = opf.required("spine").elements.mapNotNull { it["idref"] }.toSet()
  val entries =
    try {
      val files =
        items.filter { it["id"] in spine }.mapNotNull { link(path, it["href"].orEmpty()).file }
      val table = link(path, item["href"].orEmpty()).file.orEmpty()
      readEntries(archive, table).filter { it.first in files }
    } catch (_: Exception) {
      // compat: Many books have a broken table of contents and a good text.
      emptyList()
    }
  return if (entries.size < 2) emptyMap() else entries.groupBy({ it.first }, { it.second })
}

private fun readEntries(archive: Archive, path: String): List<Pair<String, Entry>> = buildList {
  fun visit(node: Xml, level: Int) {
    for (part in node.elements) {
      val line = part.name == "li" || part.name == "navPoint"
      if (line) {
        val href = part.child("a")?.get("href") ?: part.child("content")?.get("src")
        val title = (part.child("a") ?: part.child("navLabel"))?.value().orEmpty()
        if (href != null && title.isNotEmpty()) {
          val uri = link(path, href)
          uri.file?.let { add(it to Entry(level, title, uri.fragment)) }
        }
      }
      visit(part, if (line) level + 1 else level)
    }
  }
  val root = archive.xml(path)
  visit(root.child("navMap") ?: root.required("body").toc() ?: return@buildList, 0)
}

private fun Xml.toc(): Xml? =
  if (name == "nav" && "toc" in this["type"].orEmpty().split(' ')) this
  else elements.firstNotNullOfOrNull(Xml::toc)
