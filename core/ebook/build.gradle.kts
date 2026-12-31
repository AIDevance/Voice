plugins {
  alias(libs.plugins.kotlin.jvm)
  id("voice.ktfmt")
}

kotlin {
  jvmToolchain(libs.versions.jvm.toolchain.get().toInt())
  compilerOptions {
    jvmTarget.set(
      org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget(libs.versions.jvm.bytecode.get()),
    )
  }
}

java {
  sourceCompatibility = JavaVersion.toVersion(libs.versions.jvm.bytecode.get())
  targetCompatibility = sourceCompatibility
}

tasks.register("voiceUnitTest") {
  dependsOn(tasks.test)
}

tasks.register("voiceCoreUnitTest") {
  dependsOn("voiceUnitTest")
}

dependencies {
  // platform: Android supplies the XML pull parser at runtime.
  compileOnly("net.sf.kxml:kxml2:2.3.0")
  testImplementation("net.sf.kxml:kxml2:2.3.0")
  testImplementation(libs.junit)
}
