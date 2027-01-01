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
  testImplementation(libs.junit)
  testImplementation(libs.kotlin.testJunit)
}
