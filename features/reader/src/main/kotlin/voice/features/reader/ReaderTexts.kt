package voice.features.reader

import android.content.Context
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import voice.ebook.DefaultEbookReader
import voice.ebook.EbookText

@SingleIn(AppScope::class)
@Inject
class ReaderTexts(private val context: Context) {

  private val mutex = Mutex()
  private var last: Pair<String, EbookText>? = null

  suspend fun read(uri: String, again: Boolean = false): EbookText =
    mutex.withLock {
      last?.takeIf { it.first == uri && !again }?.second
        ?: withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openInputStream(uri.toUri()) ?: error("No stream")
            stream.use { DefaultEbookReader().read(it) }
          }
          .also { last = uri to it }
    }
}
