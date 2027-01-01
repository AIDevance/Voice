package voice.core.speech

import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import voice.core.alignment.HeardWord

suspend fun openSpeechRecognizer(model: File): SpeechRecognizer =
  withContext(Dispatchers.Default) { MoonshineRecognizer(model) }

private class MoonshineRecognizer(model: File) : SpeechRecognizer {

  private val engine =
    OfflineRecognizer(
      config =
        OfflineRecognizerConfig(
          modelConfig =
            OfflineModelConfig(
              moonshine =
                OfflineMoonshineModelConfig(
                  encoder = File(model, "encoder_model.ort").path,
                  mergedDecoder = File(model, "decoder_model_merged.ort").path,
                ),
              tokens = File(model, "tokens.txt").path,
              numThreads = 1,
            ),
        ),
    )

  override suspend fun recognize(samples: FloatArray, startMs: Long): List<HeardWord> =
    withContext(Dispatchers.Default) {
      val stream = engine.createStream()
      try {
        stream.acceptWaveform(samples, SAMPLE_RATE)
        engine.decode(stream)
        wordTimes(samples, engine.getResult(stream).text, startMs)
      } finally {
        stream.release()
      }
    }

  override fun close() {
    engine.release()
  }
}
