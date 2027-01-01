package voice.core.speech

import android.content.Context
import android.os.storage.StorageManager
import androidx.core.content.getSystemService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.io.File
import okhttp3.OkHttpClient

@BindingContainer
@ContributesTo(AppScope::class)
object SpeechModule {

  @Provides
  @SingleIn(AppScope::class)
  fun modelDownloader(client: OkHttpClient, context: Context): SpeechModelDownloader {
    // perf: a backup over 25 MB does not run at all, so the model stays out of it.
    val folder = File(context.noBackupFilesDir, "speech")
    val storage = context.getSystemService<StorageManager>()!!
    return SpeechModelDownloader(
      client = client,
      folder = folder,
      model = englishModel,
      reserveBytes = { storage.allocateBytes(storage.getUuidForPath(folder), it) },
    )
  }
}
