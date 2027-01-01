package voice.features.reader

import android.content.SharedPreferences
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import voice.core.common.rootGraphAs
import voice.core.data.BookId
import voice.core.reader.ShownSentence
import voice.core.reader.text
import voice.core.ui.R as Ui
import voice.core.ui.bookText
import voice.ebook.EbookText

internal data class Cue(val time: Long, val section: Int, val start: Int, val end: Int)

private fun ShownSentence.cue() = Cue(startMs, section, range.first, range.last + 1)

@Composable
internal fun ColumnScope.ReaderPage(
  book: EbookText,
  prefs: SharedPreferences,
  audiobook: String,
  file: String,
  time: Long,
  playing: Boolean,
  toggle: () -> Unit,
  listen: (Long) -> Unit,
) {
  val key = "$audiobook|$file"
  val graph = remember { rootGraphAs<ReaderGraph>() }
  val download = rememberModelDownload(graph.speechModel)
  val clock = remember { MutableStateFlow(time) }
  SideEffect { clock.value = time }
  val heard by
    remember(download.ready) {
        flow {
          val chapters = graph.books.get(BookId(audiobook))?.chapters.orEmpty()
          emitAll(graph.readAlong.sentences(chapters, book, clock))
        }
      }
      .collectAsStateWithLifecycle(emptyList())
  var size by remember { mutableIntStateOf(prefs.getInt("size", 20)) }
  var index by remember {
    mutableIntStateOf(prefs.getInt("page:$key", 0).coerceIn(book.sections.indices))
  }
  var menu by remember { mutableStateOf(false) }
  var follow by remember { mutableStateOf(true) }
  val cues = remember {
    mutableStateListOf<Cue>().apply {
      for (item in prefs.getStringSet("marks:$key", emptySet()).orEmpty()) {
        val fields = item.split(':')
        add(Cue(fields[0].toLong(), fields[1].toInt(), fields[2].toInt(), fields[3].toInt()))
      }
      sortBy { it.time }
    }
  }
  // product: a place from the sound is exact, so marks made by hand help only without it.
  val active =
    if (heard.isEmpty()) cues.lastOrNull { it.time <= time && it.section in book.sections.indices }
    else heard.lastOrNull { time in it.startMs until it.endMs }?.cue()
  val section = book.sections[index]
  val text =
    remember(index) {
      section.text.ifEmpty { section.title.orEmpty() }
    }
  val field = remember(index) { TextFieldState(text, TextRange.Zero) }
  val selection = field.selection
  LaunchedEffect(selection) { if (!selection.collapsed) follow = false }
  val scroll = key(index) { rememberScrollState() }
  val dragging by scroll.interactionSource.collectIsDraggedAsState()
  var layout by remember(index) { mutableStateOf<TextLayoutResult?>(null) }
  fun change(next: Int) {
    follow = false
    index = next
  }
  LaunchedEffect(index) { prefs.edit { putInt("page:$key", index) } }
  LaunchedEffect(dragging) { if (dragging) follow = false }
  LaunchedEffect(active, follow, layout, selection) {
    if (!follow || active == null || !selection.collapsed) return@LaunchedEffect
    if (index != active.section) index = active.section
    else if (active.start in text.indices) {
      val result = layout ?: return@LaunchedEffect
      val top = result.getLineTop(result.getLineForOffset(active.start))
      scroll.scrollTo((top.toInt() - scroll.viewportSize / 3).coerceAtLeast(0))
    }
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(
        book.title.ifBlank { stringResource(R.string.reader_title) },
        style = MaterialTheme.typography.titleLarge.bookText(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        section.title?.takeUnless { text.startsWith(it) }
          ?: stringResource(R.string.reader_position, index + 1, book.sections.size),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    fun resize(delta: Int) {
      size += delta
      prefs.edit { putInt("size", size) }
    }
    ReaderIcon(Ui.drawable.ic_remove, R.string.reader_smaller, { resize(-2) }, size > 14)
    ReaderIcon(Ui.drawable.ic_add, R.string.reader_larger, { resize(2) }, size < 38)
  }
  HorizontalDivider(Modifier.padding(vertical = 12.dp))
  val highlight = MaterialTheme.colorScheme.primaryContainer
  Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
    BasicTextField(
      state = field,
      modifier =
        Modifier.fillMaxWidth().padding(horizontal = 6.dp).drawBehind {
          if (active != null && active.section == index && active.end <= text.length) {
            layout?.let { drawPath(it.getPathForRange(active.start, active.end), highlight) }
          }
        },
      readOnly = true,
      textStyle =
        MaterialTheme.typography.bodyLarge
          .bookText()
          .copy(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = size.sp,
            lineHeight = (size * 1.55).sp,
          ),
      onTextLayout = { layout = it() },
    )
  }
  if (!selection.collapsed) {
    var actions by remember { mutableStateOf(false) }
    if (actions) SelectionActions(book, index, text, selection, prefs) { actions = false }
    val match =
      (heard.map { it.cue() } + cues).firstOrNull {
        it.section == index && selection.min in it.start until it.end
      }
    Row {
      TextButton(onClick = { actions = true }) { Text(stringResource(R.string.reader_actions)) }
      TextButton(
        onClick = {
          cues.removeAll { it.time == time || (it.section == index && it.start == selection.min) }
          cues.add(Cue(time, index, selection.min, selection.max))
          cues.sortBy { it.time }
          prefs.edit {
            putStringSet(
              "marks:$key",
              cues.map { "${it.time}:${it.section}:${it.start}:${it.end}" }.toSet(),
            )
          }
        },
      ) {
        Text(stringResource(R.string.reader_link))
      }
      if (match != null)
        TextButton(onClick = { listen(match.time) }) {
          Text(stringResource(R.string.reader_listen))
        }
    }
  } else if (active != null && !follow) {
    TextButton(onClick = { follow = true }) { Text(stringResource(R.string.reader_follow)) }
  } else if (!download.ready) {
    ModelDownloadRow(download)
  } else if (heard.isEmpty() && cues.isEmpty()) {
    Text(
      stringResource(R.string.reader_hint),
      Modifier.padding(top = 10.dp),
      style = MaterialTheme.typography.labelMedium,
    )
  }
  if (menu) {
    SectionSheet(
      book.sections,
      index,
      {
        menu = false
        change(it)
      },
    ) {
      menu = false
    }
  }
  Row(
    Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    ReaderIcon(
      Ui.drawable.ic_chevron_left,
      R.string.reader_previous,
      { change(index - 1) },
      index > 0,
    )
    TextButton(onClick = { menu = true }) {
      Text(stringResource(R.string.reader_position, index + 1, book.sections.size))
    }
    FilledIconButton(onClick = toggle) {
      Icon(
        androidx.compose.ui.res.painterResource(
          if (playing) Ui.drawable.ic_pause else Ui.drawable.ic_play_arrow,
        ),
        stringResource(if (playing) R.string.reader_pause else R.string.reader_play),
      )
    }
    ReaderIcon(
      Ui.drawable.ic_chevron_right,
      R.string.reader_next,
      { change(index + 1) },
      index < book.sections.lastIndex,
    )
  }
}
