package voice.core.common

import android.os.Build
import androidx.core.net.toUri

object FeedbackLinks {

  const val SOURCE = "https://github.com/AIDevance/Voice"
  const val PRIVACY = "$SOURCE/blob/main/PRIVACY.md"
  const val QUESTIONS = "$SOURCE/issues"
  const val IDEAS = "$SOURCE/issues/new"
  const val FAQ = "$SOURCE#readme"

  fun bugReport(versionName: String): String {
    return IDEAS
      .toUri()
      .buildUpon()
      .appendQueryParameter("template", "bug.yml")
      .appendQueryParameter("version", versionName)
      .appendQueryParameter("androidversion", Build.VERSION.SDK_INT.toString())
      .appendQueryParameter("device", Build.MODEL)
      .toString()
  }
}
