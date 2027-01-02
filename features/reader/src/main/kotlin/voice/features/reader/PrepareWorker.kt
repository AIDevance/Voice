package voice.features.reader

import android.content.Context
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.PendingIntentCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import voice.core.common.rootGraphAs
import voice.core.data.BookId
import voice.core.logging.api.Logger

class PrepareWorker(private val context: Context, parameters: WorkerParameters) :
  CoroutineWorker(context, parameters) {

  override suspend fun doWork(): Result = coroutineScope {
    val graph = rootGraphAs<ReaderGraph>()
    val id = BookId(inputData.getString(BOOK).orEmpty())
    val book = graph.books.get(id) ?: return@coroutineScope Result.failure()
    val time = MutableStateFlow(book.position)
    val player = launch {
      graph.books.flow(id).collect { if (it != null) time.value = it.position }
    }
    var shownAt = -SHOW_EVERY_MS
    graph.readAlong.prepare(book.chapters, time).collect { progress ->
      // platform: Android loses a press on a button while the notification changes.
      val now = SystemClock.elapsedRealtime()
      if (now - shownAt >= SHOW_EVERY_MS) {
        shownAt = now
        show(book.name, progress)
      }
    }
    player.cancel()
    Result.success()
  }

  private suspend fun show(book: String, progress: Float) {
    try {
      setForeground(notification(book, progress))
    } catch (e: CancellationException) {
      throw e
    } catch (e: IllegalStateException) {
      // platform: Android forbids this after a start in the background and after six hours in a
      // day.
      // The work then goes on in pieces of ten minutes.
      Logger.w(e, "The preparation runs without a notification")
    }
  }

  private fun notification(book: String, progress: Float): ForegroundInfo {
    NotificationManagerCompat.from(context)
      .createNotificationChannel(
        NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
          .setName(context.getString(R.string.reader_prepare_channel))
          .build(),
      )
    val percent = (progress * 100).roundToInt()
    val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
    val notification =
      NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_notify_sync)
        .setContentTitle(book)
        .setContentText(context.getString(R.string.reader_prepared, percent))
        .setProgress(100, percent, false)
        .setContentIntent(open?.let { PendingIntentCompat.getActivity(context, 0, it, 0, false) })
        .addAction(
          0,
          context.getString(R.string.reader_pause),
          WorkManager.getInstance(context).createCancelPendingIntent(this.id),
        )
        .setOngoing(true)
        .setSilent(true)
        .build()
    val type = if (Build.VERSION.SDK_INT >= 29) FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
    return ForegroundInfo(NOTIFICATION, notification, type)
  }

  companion object {
    fun start(context: Context, audiobook: String, onlyCharging: Boolean) {
      val constraints =
        Constraints.Builder()
          .setRequiresCharging(onlyCharging)
          .setRequiresBatteryNotLow(true)
          .build()
      val request =
        OneTimeWorkRequestBuilder<PrepareWorker>()
          .setInputData(workDataOf(BOOK to audiobook))
          .setConstraints(constraints)
          .addTag(audiobook)
          .build()
      // product: the phone prepares one book at a time, and the pieces of the other one stay.
      val _ =
        WorkManager.getInstance(context)
          .enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    fun pause(context: Context) {
      val _ = WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    fun states(context: Context) =
      WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK)
  }
}

private const val WORK = "prepare"
private const val BOOK = "book"
private const val CHANNEL = "prepare"
private const val NOTIFICATION = 4250
private const val SHOW_EVERY_MS = 15_000L
