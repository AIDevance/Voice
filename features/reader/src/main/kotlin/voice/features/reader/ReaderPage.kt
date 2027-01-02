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
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import kotlin.math.abs
import voice.core.reader.ShownSentence
import voice.core.reader.text
import voice.core.ui.R as Ui
import voice.core.ui.bookText
import voice.ebook.EbookText

internal data class Cue(val time: Long, val section: Int, val start: Int, val end: Int)

internal fun SharedPreferences.marks(key: String): SnapshotStateList<Cue> =
  getStringSet("marks:$key", emptySet())
    .orEmpty()
    .map { it.toCue() }
    .sortedBy { it.time }
    .toMutableStateList()

private fun SharedPreferences.saveMarks(key: String, marks: List<Cue>) = edit {
  putStringSet(
    "marks:$key",
    marks.map { it.toText() }.toSet(),
  )
}

private fun Cue.toText() = "$time:$section:$start:$end"

private fun String.toCue(): Cue {
  val fields = split(':')
  return Cue(fields[0].toLong(), fields[1].toInt(), fields[2].toInt(), fields[3].toInt())
}

// ux: a wrong mark moves the page to another text, so the time finds the mark as well as the text.
internal fun List<Cue>.markNear(time: Long, section: Int, selection: TextRange): Cue? =
  firstOrNull { it.section == section && selection.intersects(TextRange(it.start, it.end)) }
    ?: minByOrNull { abs(it.time - time) }?.takeIf { abs(it.time - time) < NEAR_MARK_MS }

private const val NEAR_MARK_MS = 60_000L

private fun ShownSentence.cue() = Cue(startMs, section, range.first, range.last + 1)

// ux: after a jump the page shows where the voice goes on, but in steady playback it must not leave
// the last sentence before the next one starts.
internal fun List<ShownSentence>.placeInPause(time: Long, spoken: Cue?): ShownSentence? {
  val before = lastOrNull { it.startMs <= time }
  val steady =
    before != null && before.section == spoken?.section && before.range.first == spoken.start
  return if (steady) before else firstOrNull { it.startMs in time..time + LONGEST_PAUSE_MS }
}

private const val LONGEST_PAUSE_MS = 30_000L

@Composable
internal fun ColumnScope.ReaderPage(
  book: EbookText,
  prefs: SharedPreferences,
  key: String,
  time: Long,
  playing: Boolean,
  toggle: () -> Unit,
  listen: (Long) -> Unit,
  heard: List<ShownSentence> = emptyList(),
  download: ModelDownloadState? = null,
  cues: SnapshotStateList<Cue> = remember { prefs.marks(key) },
  preparation: Preparation? = null,
  chapters: List<Long> = emptyList(),
) {
  var size by remember { mutableIntStateOf(prefs.getInt("size", 20)) }
  var index by remember {
    mutableIntStateOf(prefs.getInt("page:$key", 0).coerceIn(book.sections.indices))
  }
  var menu by remember { mutableStateOf(false) }
  var follow by remember { mutableStateOf(true) }
  // product: a place from the sound is exact, so the page shows a mark itself only without it.
  val active =
    if (heard.isEmpty()) cues.lastOrNull { it.time <= time && it.section in book.sections.indices }
    else heard.lastOrNull { time in it.startMs until it.endMs }?.cue()
  var spoken by remember { mutableStateOf(prefs.getString("place:$key", null)?.toCue()) }
  val guess = remember { PlaceGuess(book) }
  var pace by remember {
    mutableFloatStateOf(prefs.getFloat("pace:$key", PlaceGuess.DEFAULT_PACE))
  }
  LaunchedEffect(active) {
    if (active != null) {
      spoken = active
      pace = guess.pace(heard) ?: pace
      prefs.edit {
        putString("place:$key", active.toText())
        putFloat("pace:$key", pace)
      }
    }
  }
  var last by remember { mutableLongStateOf(time) }
  var landed by remember { mutableLongStateOf(time) }
  LaunchedEffect(time) {
    if (abs(time - last) >= NEAR_MARK_MS) landed = time
    last = time
  }
  val shown =
    active
      ?: heard.placeInPause(time, spoken)?.cue()
      // ux: the search takes a moment, and until then the last place is the best one.
      ?: spoken?.takeIf {
        heard.isEmpty() && abs(it.time - time) < NEAR_MARK_MS && it.section in book.sections.indices
      }
      ?: remember(landed, spoken, chapters) {
          spoken
            ?.takeIf { it.section in book.sections.indices }
            ?.let { guess.place(it, landed, pace, chapters) }
        }
        // ux: without a result the page waits for the listener and does not run away.
        ?.takeIf {
          abs(time - landed) < NEAR_MARK_MS &&
            heard.none { sentence -> abs(sentence.startMs - time) < NEAR_MARK_MS }
        }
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
  LaunchedEffect(shown, follow, layout, selection) {
    if (!follow || shown == null || !selection.collapsed) return@LaunchedEffect
    if (index != shown.section) index = shown.section
    else if (shown.start in text.indices) {
      val result = layout ?: return@LaunchedEffect
      val top = result.getLineTop(result.getLineForOffset(shown.start))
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
          prefs.saveMarks(key, cues)
        },
      ) {
        Text(stringResource(R.string.reader_link))
      }
      if (match != null)
        TextButton(onClick = { listen(match.time) }) {
          Text(stringResource(R.string.reader_listen))
        }
    }
    val wrong = cues.markNear(time, index, selection)
    if (wrong != null)
      TextButton(
        onClick = {
          cues.remove(wrong)
          prefs.saveMarks(key, cues)
        },
      ) {
        Text(stringResource(R.string.reader_unlink))
      }
  } else if (shown != null && !follow) {
    TextButton(onClick = { follow = true }) { Text(stringResource(R.string.reader_follow)) }
  } else if (download?.ready == false) {
    ModelDownloadRow(download)
  } else if (heard.isEmpty() && cues.isEmpty()) {
    Text(
      stringResource(
        if (download == null) R.string.reader_hint_no_engine else R.string.reader_hint,
      ),
      Modifier.padding(top = 10.dp),
      style = MaterialTheme.typography.labelMedium,
    )
  } else if (preparation?.done == false) {
    PreparationRow(preparation)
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
