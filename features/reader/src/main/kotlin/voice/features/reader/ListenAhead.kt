package voice.features.reader

import android.app.Application
import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import voice.core.data.BookId
import voice.core.data.repo.BookRepository
import voice.core.initializer.AppInitializer
import voice.core.logging.api.Logger
import voice.core.playback.playstate.PlayStateManager
import voice.core.reader.ReadAlong
import voice.core.speech.SpeechModelDownloader

@ContributesIntoSet(AppScope::class)
@Inject
class ListenAhead(
  private val player: PlayStateManager,
  private val books: BookRepository,
  private val readAlong: ReadAlong,
  private val speechModel: SpeechModelDownloader,
  private val texts: ReaderTexts,
  private val scope: CoroutineScope,
) : AppInitializer {

  override fun onAppStart(application: Application) {
    scope.launch {
      player.playStateFlow.collectLatest { state ->
        if (state is PlayStateManager.PlayState.Playing) listen(application, state.bookId)
      }
    }
  }

  private suspend fun listen(context: Context, id: BookId) = coroutineScope {
    val prefs = context.getSharedPreferences("reader", Context.MODE_PRIVATE)
    fun text() = prefs.getString("file:${id.value}", null)
    // product: the listener can add the text or the speech model during playback.
    val book =
      books.flow(id).filterNotNull().first { text() != null && speechModel.model() != null }
    val time = MutableStateFlow(book.position)
    launch { books.flow(id).filterNotNull().collect { time.value = it.position } }
    launch { text()?.let { open(it) } }
    readAlong.hearNear(book.chapters, time)
  }

  // ux: the page opens at the voice at once when its text is ready.
  private suspend fun open(uri: String) {
    try {
      val text = texts.read(uri)
      withContext(Dispatchers.Default) { readAlong.open(text) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // platform: a provider of files can refuse access and throws many kinds of exceptions.
      Logger.w(e, "Cannot read the text in the background")
    }
  }
}
