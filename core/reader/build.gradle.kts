plugins {
  id("voice.library")
}

dependencies {
  api(projects.core.data.api)
  api(projects.core.ebook)
  api(projects.core.speech)
}
