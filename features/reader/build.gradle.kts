plugins {
  id("voice.feature")
}

dependencies {
  implementation(projects.core.data.api)
  implementation(projects.core.ebook)
  implementation(projects.core.initializer)
  implementation(projects.core.playback.api)
  implementation(projects.core.reader)

  implementation(libs.workManager)
}
