package voice.core.reader

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.io.File
import voice.core.data.toUri
import voice.core.speech.SoundReader
import voice.core.speech.SpeechModelDownloader
import voice.core.speech.openSpeechRecognizer
import voice.core.speech.speechEngineWorks

@BindingContainer
@ContributesTo(AppScope::class)
object ReaderModule {

  @SingleIn(AppScope::class)
  @Provides
  fun readAlong(context: Context, sound: SoundReader, model: SpeechModelDownloader): ReadAlong =
    ReadAlong(
      // perf: a backup over 25 MB does not run at all, and the app can hear the words again.
      files = HeardFiles(File(context.noBackupFilesDir, "heard")),
      pieces = { chapter, fromMs -> sound.pieces(chapter.id.toUri(), fromMs) },
      openRecognizer = {
        model.model()?.takeIf { speechEngineWorks }?.let { openSpeechRecognizer(it) }
      },
    )
}
