package voice.core.speech

import voice.core.alignment.HeardWord

interface SpeechRecognizer : AutoCloseable {
  suspend fun recognize(samples: FloatArray, startMs: Long): List<HeardWord>
}
