package voice.features.reader

import android.text.format.Formatter.formatShortFileSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import voice.core.data.repo.BookRepository
import voice.core.reader.ReadAlong
import voice.core.speech.ModelDownload
import voice.core.speech.SpeechModelDownloader

@ContributesTo(AppScope::class)
interface ReaderGraph {
  val books: BookRepository
  val readAlong: ReadAlong
  val speechModel: SpeechModelDownloader
}

internal class ModelDownloadState(
  private val model: SpeechModelDownloader,
  private val scope: CoroutineScope,
) {
  val bytes = model.downloadBytes
  var state by
    mutableStateOf<ModelDownload?>(if (model.model() == null) null else ModelDownload.Ready)
    private set

  val ready
    get() = state == ModelDownload.Ready

  fun start() {
    state = ModelDownload.Running(0)
    scope.launch { model.download().collect { state = it } }
  }
}

@Composable
internal fun rememberModelDownload(model: SpeechModelDownloader): ModelDownloadState {
  val scope = rememberCoroutineScope()
  return remember(model) { ModelDownloadState(model, scope) }
}

@Composable
internal fun ModelDownloadRow(download: ModelDownloadState, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val size = formatShortFileSize(context, download.bytes)
  Column(
    modifier.fillMaxWidth().padding(top = 10.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    val state = download.state
    if (state is ModelDownload.Running) {
      LinearProgressIndicator(
        progress = { state.loadedBytes.toFloat() / download.bytes },
        modifier = Modifier.fillMaxWidth(),
      )
      Text(
        stringResource(
          R.string.reader_model_progress,
          formatShortFileSize(context, state.loadedBytes),
          size,
        ),
        style = MaterialTheme.typography.labelMedium,
      )
    } else {
      Text(
        stringResource(
          when ((state as? ModelDownload.Failed)?.reason) {
            null -> R.string.reader_model
            ModelDownload.Reason.Connection -> R.string.reader_model_connection
            ModelDownload.Reason.WrongFile -> R.string.reader_model_wrong
            ModelDownload.Reason.NoSpace -> R.string.reader_model_space
          },
        ),
        style = MaterialTheme.typography.labelMedium,
      )
      TextButton(onClick = download::start) {
        Text(stringResource(R.string.reader_model_download, size))
      }
    }
  }
}
