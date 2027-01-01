package voice.core.speech

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.sink
import org.junit.Test
import org.junit.runner.RunWith
import voice.core.alignment.HeardWord
import voice.core.alignment.spokenWords

@RunWith(AndroidJUnit4::class)
class SpeechRecognizerTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val client = OkHttpClient()

  @Test
  fun aKnownRecordingBecomesItsWords() = runBlocking {
    assertTrue(context.noBackupFilesDir.deleteRecursively())
    val downloader = SpeechModule.modelDownloader(client, context)
    assertEquals(ModelDownload.Ready, downloader.download().last())

    val heard = recognize(recording(), downloader.model()!!)

    val expected = spokenWords(PASSAGE).map { it.text }
    val found = longestCommonPart(expected, heard.map { it.text })
    val result = "$found of ${expected.size} words in: ${heard.joinToString(" ") { it.text }}"
    Log.i("SpeechTest", result)
    // platform: this small model hears about one word in ten wrong.
    assertTrue(found >= 0.85 * expected.size, result)
    assertEquals(heard.sortedBy { it.startMs }, heard)
  }

  @Test
  fun aFolderWithoutAModelIsRefused() {
    val _ =
      assertFailsWith<IllegalArgumentException> {
        runBlocking { openSpeechRecognizer(context.cacheDir).close() }
      }
  }

  private suspend fun recognize(audio: File, model: File): List<HeardWord> =
    openSpeechRecognizer(model).use { recognizer ->
      SoundReader(context)
        .pieces(Uri.fromFile(audio), fromMs = 0)
        .takeWhile { it.startMs < 90_000 }
        .map { recognizer.recognize(it.samples, it.startMs) }
        .toList()
        .flatten()
    }

  private fun recording(): File {
    val file = File(context.cacheDir, "recording.mp3")
    client.newCall(Request.Builder().url(RECORDING).build()).execute().use { response ->
      assertEquals(200, response.code)
      file.sink().use {
        val _ = response.body.source().readAll(it)
      }
    }
    return file
  }
}

private fun longestCommonPart(a: List<String>, b: List<String>): Int {
  var previous = IntArray(b.size + 1)
  for (word in a) {
    val current = IntArray(b.size + 1)
    for (index in b.indices) {
      current[index + 1] =
        if (b[index] == word) previous[index] + 1 else maxOf(previous[index + 1], current[index])
    }
    previous = current
  }
  return previous.last()
}

// format: LibriVox puts its recordings into the public domain. The repository holds no recordings,
// so the test downloads chapter 4 of "The Wonderful Wizard of Oz", version 6.
private const val RECORDING =
  "https://archive.org/download/wonderfulwizardoz6_1705_librivox/wizardoz6_04_baum_64kb.mp3"

private const val PASSAGE =
  "After a few hours the road began to be rough, and the walking grew so difficult that the " +
    "Scarecrow often stumbled over the yellow bricks, which were here very uneven. Sometimes, " +
    "indeed, they were broken or missing altogether, leaving holes that Toto jumped across and " +
    "Dorothy walked around. As for the Scarecrow, having no brains, he walked straight ahead, " +
    "and so stepped into the holes and fell at full length on the hard bricks. It never hurt " +
    "him, however, and Dorothy would pick him up and set him upon his feet again, while he " +
    "joined her in laughing merrily at his own mishap."
