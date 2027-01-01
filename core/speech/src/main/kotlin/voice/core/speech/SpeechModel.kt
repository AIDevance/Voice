package voice.core.speech

internal data class SpeechModel(
  val name: String,
  val url: String,
  val downloadBytes: Long,
  val unpackedBytes: Long,
  val sha256: String,
)

// mirror: the entry "en" in https://github.com/AIDevance/voice-models/blob/main/catalog.json
internal val englishModel =
  SpeechModel(
    name = "en-1",
    url = "https://github.com/AIDevance/voice-models/releases/download/v1/en-1.zip",
    downloadBytes = 28_974_676,
    unpackedBytes = 44_256_799,
    sha256 = "7147fe0371c72a06cc23a97ea177ef7b9643650c7c60ce4df7fbabaf089c8d3a",
  )
