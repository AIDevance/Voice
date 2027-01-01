package voice.core.speech

sealed interface ModelDownload {

  data class Running(val loadedBytes: Long) : ModelDownload

  data object Ready : ModelDownload

  data class Failed(val reason: Reason) : ModelDownload

  enum class Reason {
    Connection,
    WrongFile,
    NoSpace,
  }
}
