package voice.core.speech

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import dev.zacsweers.metro.Inject
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

@Inject
class SoundReader(private val context: Context) {

  // perf: the recognizer is slower than the decoder, so only one piece waits in memory.
  fun pieces(audio: Uri, fromMs: Long): Flow<Sound> = flow {
    decode(audio, fromMs)
  }
    .cutAtPauses()
    .flowOn(Dispatchers.IO)
    .buffer(1)

  private suspend fun FlowCollector<Sound>.decode(audio: Uri, fromMs: Long) {
    val extractor = MediaExtractor()
    try {
      extractor.setDataSource(context, audio, null)
      val track =
        (0 until extractor.trackCount).firstOrNull {
          extractor.getTrackFormat(it).mime().startsWith("audio/")
        } ?: throw IOException("No sound in the file")
      extractor.selectTrack(track)
      extractor.seekTo(fromMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      val format = extractor.getTrackFormat(track)
      val codec = MediaCodec.createDecoderByType(format.mime())
      try {
        codec.configure(format, null, null, 0)
        codec.start()
        decode(extractor, codec, format)
      } finally {
        codec.release()
      }
    } finally {
      extractor.release()
    }
  }

  private suspend fun FlowCollector<Sound>.decode(
    extractor: MediaExtractor,
    codec: MediaCodec,
    trackFormat: MediaFormat,
  ) {
    val info = MediaCodec.BufferInfo()
    var fileEnded = false
    var format = trackFormat
    var resampler = Resampler(format.sampleRate())
    while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
      currentCoroutineContext().ensureActive()
      if (!fileEnded) fileEnded = codec.feed(extractor)
      val index = codec.dequeueOutputBuffer(info, WAIT_US)
      if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        // platform: only the decoder knows that HE-AAC has twice the sample rate of its track.
        format = codec.outputFormat
        resampler = Resampler(format.sampleRate())
      } else if (index >= 0) {
        val sound = codec.getOutputBuffer(index)!!.mono(format)
        codec.releaseOutputBuffer(index, false)
        emit(Sound(info.presentationTimeUs / 1000, resampler.resample(sound)))
      }
    }
  }
}

private fun MediaCodec.feed(extractor: MediaExtractor): Boolean {
  val index = dequeueInputBuffer(WAIT_US)
  if (index < 0) return false
  val size = extractor.readSampleData(getInputBuffer(index)!!, 0)
  if (size < 0) {
    queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
    return true
  }
  queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
  val _ = extractor.advance()
  return false
}

private fun ByteBuffer.mono(format: MediaFormat): FloatArray {
  val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
  val pcm = order(ByteOrder.nativeOrder())
  val samples =
    when (val encoding = format.encoding()) {
      AudioFormat.ENCODING_PCM_16BIT ->
        pcm.asShortBuffer().let { shorts -> FloatArray(shorts.remaining()) { shorts[it] / 32768f } }
      AudioFormat.ENCODING_PCM_FLOAT ->
        pcm.asFloatBuffer().let { floats -> FloatArray(floats.remaining()) { floats[it] } }
      else -> throw IOException("Unknown sound encoding $encoding")
    }
  if (channels == 1) return samples
  return FloatArray(samples.size / channels) { frame ->
    var sum = 0f
    for (channel in 0 until channels) sum += samples[frame * channels + channel]
    sum / channels
  }
}

private fun MediaFormat.mime(): String = getString(MediaFormat.KEY_MIME)!!

private fun MediaFormat.sampleRate(): Int = getInteger(MediaFormat.KEY_SAMPLE_RATE)

private fun MediaFormat.encoding(): Int =
  if (containsKey(MediaFormat.KEY_PCM_ENCODING)) getInteger(MediaFormat.KEY_PCM_ENCODING)
  else AudioFormat.ENCODING_PCM_16BIT

private const val WAIT_US = 10_000L
