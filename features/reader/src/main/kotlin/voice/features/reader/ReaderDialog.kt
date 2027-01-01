package voice.features.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import voice.core.common.rootGraphAs
import voice.core.speech.speechEngineWorks
import voice.core.ui.R as Ui
import voice.core.ui.ThemeMode
import voice.core.ui.VoiceTheme
import voice.ebook.DefaultEbookReader
import voice.ebook.EbookText

@Composable
fun ReaderDialog(
  id: String,
  time: Long,
  playing: Boolean,
  toggle: () -> Unit,
  listen: (Long) -> Unit,
  close: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val prefs = remember { context.getSharedPreferences("reader", Context.MODE_PRIVATE) }
  var uri by rememberSaveable(id) { mutableStateOf(prefs.getString("file:$id", null)) }
  var book by remember { mutableStateOf<EbookText?>(null) }
  var failed by remember { mutableStateOf(false) }
  var generation by remember { mutableIntStateOf(0) }
  var mode by remember {
    mutableStateOf(ThemeMode.entries[prefs.getInt("mode", ThemeMode.FollowSystem.ordinal)])
  }
  val picker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked: Uri? ->
      if (picked != null) {
        uri = picked.toString()
        generation++
      }
    }
  LaunchedEffect(uri, generation) {
    val source = uri?.toUri() ?: return@LaunchedEffect
    failed = false
    book = null
    try {
      book =
        withContext(Dispatchers.IO) {
          val stream = context.contentResolver.openInputStream(source) ?: error("No stream")
          stream.use { DefaultEbookReader().read(it) }
        }
      try {
        context.contentResolver.takePersistableUriPermission(
          source,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        prefs.edit { putString("file:$id", source.toString()) }
      } catch (_: SecurityException) {
        // platform: Some providers only grant access for the current session.
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      failed = true
    }
  }
  Dialog(
    onDismissRequest = close,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    VoiceTheme(themeMode = mode) {
      val view = androidx.compose.ui.platform.LocalView.current
      val light = MaterialTheme.colorScheme.surface.red > .5f
      SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        if (window != null) {
          val bars = androidx.core.view.WindowCompat.getInsetsController(window, view)
          bars.isAppearanceLightStatusBars = light
          bars.isAppearanceLightNavigationBars = light
        }
      }
      Surface(modifier.fillMaxSize()) {
        Column(
          Modifier.safeDrawingPadding()
            .widthIn(max = 720.dp)
            .fillMaxHeight()
            .padding(horizontal = 16.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          val loaded = book
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ReaderIcon(Ui.drawable.ic_close, R.string.reader_close, close)
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
              Text(stringResource(R.string.reader_choose))
            }
            Spacer(Modifier.weight(1f))
            val dark = MaterialTheme.colorScheme.surface.let { it.red < .5f }
            ReaderIcon(
              Ui.drawable.ic_light_mode,
              R.string.reader_theme,
              {
                mode = if (dark) ThemeMode.Light else ThemeMode.Dark
                prefs.edit { putInt("mode", mode.ordinal) }
              },
            )
          }
          if (loaded == null) {
            Spacer(Modifier.weight(1f))
            if (uri != null && !failed) CircularProgressIndicator()
            else {
              Text(
                stringResource(R.string.reader_title),
                style = MaterialTheme.typography.headlineMedium,
              )
              Text(
                stringResource(if (failed) R.string.reader_failed else R.string.reader_intro),
                Modifier.padding(24.dp),
              )
              Button(onClick = { picker.launch(arrayOf("*/*")) }) {
                Text(stringResource(R.string.reader_choose))
              }
            }
            Spacer(Modifier.weight(1f))
          } else
            key(uri, generation) {
              val graph = remember { rootGraphAs<ReaderGraph>() }
              val download =
                if (speechEngineWorks) rememberModelDownload(graph.speechModel) else null
              val marks = remember { prefs.marks("$id|$uri") }
              val heard by graph.rememberSentences(id, loaded, time, download?.ready == true, marks)
              ReaderPage(
                loaded,
                prefs,
                "$id|$uri",
                time,
                playing,
                toggle,
                listen,
                heard,
                download,
                marks,
                if (speechEngineWorks) graph.rememberPreparation(id, prefs) else null,
              )
            }
        }
      }
    }
  }
}

@Composable
internal fun ReaderIcon(icon: Int, label: Int, click: () -> Unit, enabled: Boolean = true) {
  IconButton(onClick = click, enabled = enabled) {
    Icon(painterResource(icon), stringResource(label))
  }
}
