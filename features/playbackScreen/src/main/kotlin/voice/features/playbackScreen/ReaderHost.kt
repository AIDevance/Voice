@file:Suppress("ComposeCompositionLocalUsage")

package voice.features.playbackScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

val LocalReaderHost =
  staticCompositionLocalOf<
    @Composable
    (String, Long, Boolean, () -> Unit, (Long) -> Unit, () -> Unit) -> Unit,
  > {
    { _, _, _, _, _, _ -> }
  }
internal val LocalOpenReader = staticCompositionLocalOf<(() -> Unit)?> { null }
