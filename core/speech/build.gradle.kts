import com.android.build.api.variant.DeviceTestBuilder
import java.security.MessageDigest
import java.util.HexFormat
import javax.inject.Inject

plugins {
  id("voice.library")
}

android {
  defaultConfig {
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    consumerProguardFiles("consumer-rules.pro")
  }
}

@DisableCachingByDefault(because = "Unpacking is faster than the cache")
abstract class UnpackSpeechEngine : DefaultTask() {

  @get:InputFiles
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val engine: ConfigurableFileCollection

  @get:Input abstract val sha256: Property<String>

  @get:Input abstract val cpu: Property<String>

  @get:OutputDirectory abstract val libraries: DirectoryProperty

  @get:OutputDirectory abstract val classes: DirectoryProperty

  @get:Inject abstract val files: FileSystemOperations

  @get:Inject abstract val archives: ArchiveOperations

  @TaskAction
  fun unpack() {
    val aar = engine.singleFile
    val digest = MessageDigest.getInstance("SHA-256").digest(aar.readBytes())
    val actual = HexFormat.of().formatHex(digest)
    check(actual == sha256.get()) { "${aar.name} has the SHA-256 $actual" }
    val content = archives.zipTree(aar)
    files.sync {
      from(content) {
        include("jni/${cpu.get()}/*.so")
        eachFile { path = path.removePrefix("jni/") }
        includeEmptyDirs = false
      }
      into(libraries)
    }
    files.sync {
      from(content) { include("classes.jar") }
      into(classes)
    }
  }
}

val speechEngine = configurations.create("speechEngine") { isCanBeConsumed = false }

fun unpackSpeechEngine(name: String, cpu: String) =
  tasks.register<UnpackSpeechEngine>(name) {
    engine.from(speechEngine)
    sha256 = "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087"
    this.cpu = cpu
    classes = layout.buildDirectory.dir("speechEngine/$name")
  }

val phoneEngine = unpackSpeechEngine("unpackPhoneSpeechEngine", cpu = "arm64-v8a")
val emulatorEngine = unpackSpeechEngine("unpackEmulatorSpeechEngine", cpu = "x86_64")

androidComponents {
  onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(
      phoneEngine,
      UnpackSpeechEngine::libraries,
    )
    if (variant.buildType == "debug") {
      variant.sources.jniLibs?.addGeneratedSourceDirectory(
        emulatorEngine,
        UnpackSpeechEngine::libraries,
      )
    }
    variant.deviceTests[DeviceTestBuilder.ANDROID_TEST_TYPE]
      ?.sources
      ?.jniLibs
      ?.addGeneratedSourceDirectory(emulatorEngine, UnpackSpeechEngine::libraries)
  }
}

dependencies {
  speechEngine(variantOf(libs.sherpaOnnx) { artifactType("aar") })

  api(projects.core.alignment)
  implementation(files(phoneEngine.map { it.classes.file("classes.jar") }))
  implementation(libs.okhttp)

  testImplementation(libs.okhttp.mockwebserver)

  androidTestImplementation(projects.core.reader)
  androidTestImplementation(libs.androidX.test.junit)
  androidTestImplementation(libs.androidX.test.runner)
  androidTestImplementation(libs.coroutines.test)
  androidTestImplementation(libs.kotlin.testJunit)
}
