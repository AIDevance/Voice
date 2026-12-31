plugins {
  alias(libs.plugins.kotlin.jvm)
}

dependencies {
  // platform: Android supplies the XML pull parser at runtime.
  compileOnly("net.sf.kxml:kxml2:2.3.0")
  testImplementation("net.sf.kxml:kxml2:2.3.0")
  testImplementation(libs.junit)
}
