package voice.features.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import voice.core.ui.bookText
import voice.ebook.EbookText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SelectionActions(
  book: EbookText,
  index: Int,
  text: String,
  selection: TextRange,
  prefs: SharedPreferences,
  dismiss: () -> Unit,
) {
  val context = LocalContext.current
  var count by remember { mutableIntStateOf(prefs.getInt("context", 200)) }
  var after by remember { mutableStateOf(prefs.getBoolean("after", true)) }
  var ask by remember { mutableStateOf(false) }
  val template =
    rememberTextFieldState(
      prefs.getString("template", null) ?: stringResource(R.string.reader_default),
    )
  val passage =
    remember(index, selection, count, after) {
      book.excerpt(index, text, selection.min, selection.max, count, after)
    }
  val request = passage.request(template.text.toString())
  fun act(value: String, action: String) {
    if (value.length > 80000) {
      Toast.makeText(context, R.string.reader_long, Toast.LENGTH_SHORT).show()
      return
    }
    try {
      if (action == "copy") {
        context
          .getSystemService(ClipboardManager::class.java)
          ?.setPrimaryClip(ClipData.newPlainText(null, value))
      } else {
        val intent =
          when {
            action == Intent.ACTION_PROCESS_TEXT ->
              Intent(action)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, value)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            action == Intent.ACTION_SEND ->
              Intent(action).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value)
            else -> Intent(action).putExtra(Intent.EXTRA_TEXT, value)
          }
        context.startActivity(Intent.createChooser(intent, null))
      }
      if (ask) prefs.edit { putString("template", template.text.toString()) }
      dismiss()
    } catch (_: android.content.ActivityNotFoundException) {
      Toast.makeText(context, R.string.reader_missing, Toast.LENGTH_SHORT).show()
    }
  }
  ModalBottomSheet(
    onDismissRequest = dismiss,
    sheetState =
      rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
      ),
  ) {
    Column(
      Modifier.fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (ask) {
        Text(stringResource(R.string.reader_ask), style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
          state = template,
          modifier = Modifier.fillMaxWidth(),
          label = { Text(stringResource(R.string.reader_template)) },
          isError = request == null,
        )
        if (request == null)
          Text(stringResource(R.string.reader_invalid), color = MaterialTheme.colorScheme.error)
      } else {
        Text(
          passage.selected,
          style = MaterialTheme.typography.titleLarge.bookText(),
          maxLines = 4,
          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        FlowRow {
          TextButton(onClick = { act(passage.selected, "copy") }) {
            Text(stringResource(R.string.reader_copy))
          }
          TextButton(
            onClick = {
              act(
                passage.selected,
                if (android.os.Build.VERSION.SDK_INT >= 29) Intent.ACTION_TRANSLATE
                else Intent.ACTION_PROCESS_TEXT,
              )
            },
          ) {
            Text(stringResource(R.string.reader_translate))
          }
          TextButton(onClick = { act(passage.selected, Intent.ACTION_SEND) }) {
            Text(stringResource(R.string.reader_share))
          }
        }
      }
      HorizontalDivider()
      Text(stringResource(R.string.reader_count, count))
      val slider = rememberSliderState(value = count.toFloat(), trackRange = 0f..1000f)
      Slider(
        state = slider,
        onValueChange = {
          slider.value = it
          count = it.toInt()
        },
        onValueChangeFinished = { prefs.edit { putInt("context", count) } },
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.reader_after), Modifier.weight(1f))
        Switch(
          checked = after,
          onCheckedChange = {
            after = it
            prefs.edit { putBoolean("after", it) }
          },
        )
      }
      if (ask) {
        Text(stringResource(R.string.reader_preview), color = MaterialTheme.colorScheme.primary)
        Text(request.orEmpty())
        Button(
          enabled = request != null,
          onClick = { request?.let { act(it, Intent.ACTION_SEND) } },
        ) {
          Text(stringResource(R.string.reader_share))
        }
      } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { act(passage.before + passage.selected + passage.after, "copy") },
            // ux: in the quiet colors this button looked switched off.
            colors =
              ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.primary,
              ),
          ) {
            Text(stringResource(R.string.reader_context))
          }
          Button(onClick = { ask = true }) { Text(stringResource(R.string.reader_ask)) }
        }
      }
    }
  }
}
