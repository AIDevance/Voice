package voice.core.speech

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import okio.ByteString.Companion.toByteString
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import voice.core.speech.ModelDownload.Failed
import voice.core.speech.ModelDownload.Ready
import voice.core.speech.ModelDownload.Reason
import voice.core.speech.ModelDownload.Running

class SpeechModelDownloaderTest {

  @get:Rule val temporary = TemporaryFolder()

  private val server = MockWebServer()
  private val files =
    mapOf("encoder.ort" to Random(1).nextBytes(300_000), "tokens.txt" to ByteArray(9))
  private val zip = zipOf(files)
  private val folder by lazy { File(temporary.root, "speech") }

  @BeforeTest
  fun setUp() {
    server.start()
  }

  @AfterTest
  fun tearDown() {
    server.close()
  }

  @Test
  fun `a download shows its progress and gives the files of the model`() = runBlocking {
    server.enqueue(wholeFile())
    val downloader = downloader()
    assertEquals(zip.size.toLong(), downloader.downloadBytes)
    assertNull(downloader.model())

    val states = downloader.download().toList()

    assertEquals(Running(0), states.first())
    assertEquals(Running(zip.size.toLong()), states.dropLast(1).last())
    assertEquals(Ready, states.last())
    val loaded = states.filterIsInstance<Running>().map { it.loadedBytes }
    assertEquals(loaded.sorted().distinct(), loaded)
    files.forEach { (name, content) ->
      assertContentEquals(content, File(downloader.model(), name).readBytes())
    }
    assertEquals(listOf("en-1"), folder.list()!!.toList())
  }

  @Test
  fun `a download continues after a break`() = runBlocking {
    server.enqueue(
      wholeFile().newBuilder().onResponseBody(SocketEffect.CloseSocket()).build(),
    )
    val downloader = downloader()
    assertEquals(Failed(Reason.Connection), downloader.download().last())
    assertNull(downloader.model())
    val loaded = File(folder, "en-1.zip").length().toInt()
    assertTrue(loaded in 1 until zip.size)

    server.enqueue(restOfFile(loaded))
    val states = downloader().download().toList()

    assertEquals(Running(loaded.toLong()), states.first())
    assertEquals(Ready, states.last())
    assertEquals("bytes=0-", server.takeRequest().headers["Range"])
    assertEquals("bytes=$loaded-", server.takeRequest().headers["Range"])
  }

  @Test
  fun `a server that sends the whole file again does not damage it`() = runBlocking {
    keepPart(zip.copyOf(1000))
    server.enqueue(wholeFile())
    assertEquals(Ready, downloader().download().last())
  }

  @Test
  fun `a complete file needs no server`() = runBlocking {
    keepPart(zip)
    assertEquals(Ready, downloader().download().last())
    assertEquals(0, server.requestCount)
  }

  @Test
  fun `a damaged file is refused and loaded again`() = runBlocking {
    val damaged = zip.copyOf().also { it[zip.size / 2]++ }
    server.enqueue(wholeFile(damaged))
    val downloader = downloader()
    assertEquals(Failed(Reason.WrongFile), downloader.download().last())
    assertNull(downloader.model())

    server.enqueue(wholeFile())
    assertEquals(Ready, downloader.download().last())
    val _ = server.takeRequest()
    assertEquals("bytes=0-", server.takeRequest().headers["Range"])
  }

  @Test
  fun `a web page instead of the file is refused and keeps the loaded part`() = runBlocking {
    keepPart(zip.copyOf(1000))
    server.enqueue(MockResponse(code = 200, body = "<html>Log in</html>"))
    assertEquals(Failed(Reason.WrongFile), downloader().download().last())

    server.enqueue(restOfFile(1000))
    assertEquals(Ready, downloader().download().last())
  }

  @Test
  fun `a server error can be tried again`() = runBlocking {
    server.enqueue(MockResponse(code = 503))
    val downloader = downloader()
    assertEquals(Failed(Reason.Connection), downloader.download().last())

    server.enqueue(wholeFile())
    assertEquals(Ready, downloader.download().last())
  }

  @Test
  fun `a model that was not unpacked completely is not ready`() = runBlocking {
    keepPart(zip)
    val unpacking = File(folder, "en-1.unpacking")
    assertTrue(unpacking.mkdirs())
    File(unpacking, "old.ort").writeText("half")
    val downloader = downloader()
    assertNull(downloader.model())

    assertEquals(Ready, downloader.download().last())
    assertEquals(files.keys, downloader.model()!!.list()!!.toSet())
  }

  @Test
  fun `a full phone is known before the download`() = runBlocking {
    val downloader =
      downloader(
        reserveBytes = { bytes ->
          assertEquals(zip.size + 300_009L, bytes)
          throw IOException("full")
        },
      )
    assertEquals(listOf(Failed(Reason.NoSpace)), downloader.download().toList())
    assertEquals(0, server.requestCount)
  }

  @Test
  fun `two downloads at once ask the server once`() = runBlocking {
    server.enqueue(wholeFile())
    val downloader = downloader()
    val first = async { downloader.download().last() }
    val second = async { downloader.download().last() }
    assertEquals(listOf(Ready, Ready), listOf(first.await(), second.await()))
    assertEquals(1, server.requestCount)
  }

  @Test
  fun `a file cannot leave its folder`() {
    val target = File(temporary.root, "target")
    for (name in listOf("../outside", "sub/../../outside", "..")) {
      val archive = temporary.newFile()
      archive.writeBytes(zipOf(mapOf(name to ByteArray(9))))
      val _ = assertFailsWith<WrongFileException>(name) { unpack(archive, target) }
    }
    assertEquals(emptyList(), target.list()!!.toList())
    assertTrue(!File(temporary.root, "outside").exists())
  }

  private fun downloader(reserveBytes: (Long) -> Unit = {}) =
    SpeechModelDownloader(
      client = OkHttpClient(),
      folder = folder,
      model =
        SpeechModel(
          name = "en-1",
          url = server.url("/en-1.zip").toString(),
          downloadBytes = zip.size.toLong(),
          unpackedBytes = 300_009,
          sha256 = zip.toByteString().sha256().hex(),
        ),
      reserveBytes = reserveBytes,
    )

  private fun keepPart(content: ByteArray) {
    assertTrue(folder.mkdirs())
    File(folder, "en-1.zip").writeBytes(content)
  }

  private fun wholeFile(content: ByteArray = zip): MockResponse =
    MockResponse.Builder().body(Buffer().write(content)).build()

  private fun restOfFile(from: Int): MockResponse =
    MockResponse.Builder().code(206).body(Buffer().write(zip, from, zip.size - from)).build()

  private fun zipOf(files: Map<String, ByteArray>): ByteArray {
    val buffer = Buffer()
    ZipOutputStream(buffer.outputStream()).use { output ->
      files.forEach { (name, content) ->
        output.putNextEntry(ZipEntry(name))
        output.write(content)
      }
    }
    return buffer.readByteArray()
  }
}
