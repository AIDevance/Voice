package voice.features.reader

import android.Manifest
import android.content.SharedPreferences
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import voice.core.data.BookId

internal class Preparation(
  val progress: Float,
  val state: WorkInfo.State?,
  val onlyCharging: Boolean,
  val start: (onlyCharging: Boolean) -> Unit,
  val pause: () -> Unit,
) {
  val active = state == WorkInfo.State.RUNNING || state == WorkInfo.State.ENQUEUED
  val done = progress == 1f || state == WorkInfo.State.SUCCEEDED
}

@Composable
internal fun ReaderGraph.rememberPreparation(
  audiobook: String,
  prefs: SharedPreferences,
): Preparation {
  val context = LocalContext.current
  val progress by
    remember {
        flow {
          val chapters = books.get(BookId(audiobook))?.chapters.orEmpty()
          emitAll(readAlong.progress(chapters))
        }
      }
      .collectAsStateWithLifecycle(0f)
  val state by
    remember {
        PrepareWorker.states(context).map { works ->
          works.lastOrNull { audiobook in it.tags }?.state
        }
      }
      .collectAsStateWithLifecycle(null)
  var onlyCharging by remember { mutableStateOf(prefs.getBoolean("charging", true)) }
  val askToNotify = rememberLauncherForActivityResult(RequestPermission()) {}
  return Preparation(
    progress = progress,
    state = state,
    onlyCharging = onlyCharging,
    start = {
      onlyCharging = it
      prefs.edit { putBoolean("charging", it) }
      if (Build.VERSION.SDK_INT >= 33) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
      PrepareWorker.start(context, audiobook, it)
    },
    pause = { PrepareWorker.pause(context) },
  )
}

@Composable
internal fun PreparationRow(preparation: Preparation, modifier: Modifier = Modifier) {
  var onlyCharging by remember { mutableStateOf(preparation.onlyCharging) }
  Column(modifier.fillMaxWidth().padding(top = 4.dp)) {
    if (preparation.active) {
      LinearProgressIndicator({ preparation.progress }, Modifier.fillMaxWidth())
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (preparation.active) {
        Text(
          stringResource(
            if (preparation.state == WorkInfo.State.RUNNING) R.string.reader_prepared
            else R.string.reader_prepare_waits,
            (preparation.progress * 100).roundToInt(),
          ),
          Modifier.weight(1f),
          style = MaterialTheme.typography.labelMedium,
        )
        TextButton(onClick = preparation.pause) { Text(stringResource(R.string.reader_pause)) }
      } else {
        Row(
          Modifier.weight(1f).toggleable(onlyCharging, role = Role.Checkbox) { onlyCharging = it },
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Checkbox(onlyCharging, onCheckedChange = null, Modifier.padding(8.dp))
          Text(
            stringResource(R.string.reader_prepare_charging),
            style = MaterialTheme.typography.labelMedium,
          )
        }
        TextButton(onClick = { preparation.start(onlyCharging) }) {
          Text(stringResource(R.string.reader_prepare))
        }
      }
    }
  }
}
