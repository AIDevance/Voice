package voice.core.speech

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.coroutines.executeAsync
import okio.Buffer
import okio.HashingSink
import okio.appendingSink
import okio.blackholeSink
import okio.buffer
import okio.sink
import okio.source
import voice.core.logging.api.Logger

class SpeechModelDownloader
internal constructor(
  private val client: OkHttpClient,
  private val folder: File,
  private val model: SpeechModel,
  private val reserveBytes: (Long) -> Unit,
) {

  val downloadBytes: Long = model.downloadBytes

  private val ready = File(folder, model.name)
  private val zip = File(folder, "${model.name}.zip")
  private val mutex = Mutex()

  fun model(): File? = ready.takeIf { it.isDirectory }

  fun download(): Flow<ModelDownload> = flow {
    // guard: a second tap would write into the same file.
    mutex.withLock { if (model() == null) install() }
    emit(ModelDownload.Ready)
  }
    .catch { error ->
      if (error !is IOException) throw error
      Logger.w(error, "Speech model download failed")
      emit(ModelDownload.Failed(error.reason()))
    }
    .flowOn(Dispatchers.IO)

  private suspend fun FlowCollector<ModelDownload>.install() {
    val _ = Files.createDirectories(folder.toPath())
    try {
      reserveBytes(model.downloadBytes - zip.length() + model.unpackedBytes)
    } catch (e: IOException) {
      throw NoSpaceException(e)
    }

    if (zip.length() < model.downloadBytes) fetch()
    if (zip.length() != model.downloadBytes || zip.sha256() != model.sha256) {
      val _ = zip.delete()
      throw WrongFileException()
    }

    val unpacking = File(folder, "${model.name}.unpacking")
    val _ = unpacking.deleteRecursively()
    unpack(zip, unpacking)
    // order: the model is ready when its folder has the final name, so this is the last step.
    val _ = Files.move(unpacking.toPath(), ready.toPath(), StandardCopyOption.ATOMIC_MOVE)
    val _ = zip.delete()
  }

  private suspend fun FlowCollector<ModelDownload>.fetch() {
    val start = zip.length()
    emit(ModelDownload.Running(start))
    val request = Request.Builder().url(model.url).header("Range", "bytes=$start-").build()
    client.newCall(request).executeAsync().use { response ->
      if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
      val resumed = response.code == 206
      var loaded = if (resumed) start else 0
      // guard: a login page of a public network also answers with success.
      if (loaded + response.body.contentLength() != model.downloadBytes) throw WrongFileException()

      val source = response.body.source()
      val sink = if (resumed) zip.appendingSink() else zip.sink()
      sink.use {
        val buffer = Buffer()
        while (true) {
          val count = source.read(buffer, CHUNK)
          if (count == -1L) break
          sink.write(buffer, count)
          val percent = loaded.percent()
          loaded += count
          if (loaded.percent() != percent) emit(ModelDownload.Running(loaded))
        }
      }
    }
  }

  private fun Long.percent() = this * 100 / model.downloadBytes
}

internal fun unpack(zip: File, target: File) {
  val _ = Files.createDirectories(target.toPath())
  ZipFile(zip).use { files ->
    for (entry in files.entries()) {
      val file = File(target, entry.name)
      // guard: a name such as "../file" leads out of the folder.
      if (file.canonicalFile.parentFile != target.canonicalFile) throw WrongFileException()
      file.outputStream().use { output ->
        val _ = files.getInputStream(entry).use { it.copyTo(output) }
        // guard: a phone that loses power can keep the name of the file and lose its content.
        output.fd.sync()
      }
    }
  }
}

private fun File.sha256(): String =
  HashingSink.sha256(blackholeSink()).use { sink ->
    val _ = source().buffer().use { it.readAll(sink) }
    sink.hash.hex()
  }

internal class WrongFileException : IOException("Not the speech model")

private class NoSpaceException(cause: IOException) :
  IOException("Not enough space for the speech model", cause)

private fun IOException.reason(): ModelDownload.Reason =
  when (this) {
    is WrongFileException,
    is ZipException -> ModelDownload.Reason.WrongFile
    is NoSpaceException -> ModelDownload.Reason.NoSpace
    else -> ModelDownload.Reason.Connection
  }

private const val CHUNK = 64 * 1024L
