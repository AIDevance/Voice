package voice.core.alignment

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SentenceTimesTest {

  private val random = Random(7)
  private val vocabulary = List(1500) { word() }.distinct()
  private val works = List(7) { List(250) { sentence() } }
  private val collection = BookIndex(works.flatten())

  @Test
  fun eachWorkOfACollectionIsFoundAlone() {
    for (work in listOf(2, 4, 5, 6, 3, 1, 7)) {
      val read = 250 * (work - 1) until 250 * work
      checkTimes(collection, read(read), least = 0.97)
    }
  }

  @Test
  fun speechOutsideTheBookGetsNoSentence() {
    val reading = Reading()
    reading.say(foreign(80))
    (300..360).forEach { reading.read(it) }
    reading.say(foreign(80))
    (361..420).forEach { reading.read(it) }
    checkTimes(collection, reading, least = 0.97)

    val times = collection.sentenceTimes(reading.heard)
    val beforePause = times.single { it.sentence == 360 }
    assertTrue(beforePause.hideMs - beforePause.endMs <= 3000)
  }

  @Test
  fun aMissingPartDoesNotMoveTheRest() {
    val reading = Reading()
    (500..560).forEach { reading.read(it) }
    (640..720).forEach { reading.read(it) }
    checkTimes(collection, reading, least = 0.97)
  }

  @Test
  fun aBadPartDoesNotMoveTheRest() {
    val reading = Reading()
    (900..950).forEach { reading.read(it) }
    (951..980).forEach { reading.read(it, errors = 0.9, counts = false) }
    (981..1040).forEach { reading.read(it) }
    checkTimes(collection, reading, least = 0.97)
  }

  @Test
  fun repeatedSentencesStayInTheirPlace() {
    val sentences = works.first().toMutableList()
    for (index in 10 until sentences.size step 10) sentences[index] = sentences[random.nextInt(10)]
    val book = BookIndex(sentences)
    checkTimes(book, read(sentences.indices, sentences), least = 0.97)
  }

  @Test
  fun aPlaceSetByHandDecidesBetweenTwoEqualWorks() {
    val work = works.first()
    val second = 2 * work.size
    val book = BookIndex(work + works[1] + work)
    val reading = read(20..150, work)
    assertEquals(emptyList(), book.sentenceTimes(reading.heard))

    val known = KnownPlace(reading.starts.getValue(60) + 2000, second + 60)
    val times = book.sentenceTimes(reading.heard, listOf(known))
    assertEquals(emptySet(), times.map { it.sentence - second }.toSet() - reading.all)
    assertTrue(times.size >= 0.97 * reading.all.size, "${times.size} of ${reading.all.size}")

    val later = reading.heard.filter { it.startMs > reading.starts.getValue(110) }
    assertTrue(book.sentenceTimes(later, listOf(known)).all { it.sentence >= second + 109 })
    assertTrue(book.sentenceTimes(later, listOf(known)).size >= 38)
  }

  @Test
  fun aPlaceSetInTheSecondCopyDoesNotMoveTheFirst() {
    val work = works.first()
    val twice = work + work
    val reading = read(twice.indices, twice)
    val known = KnownPlace(reading.starts.getValue(400), 400)
    for (part in listOf(20..120, 300..390)) {
      val from = reading.starts.getValue(part.first)
      val to = reading.starts.getValue(part.last)
      val heard = reading.heard.filter { it.startMs in from..to }
      val times = BookIndex(twice).sentenceTimes(heard, listOf(known))
      assertEquals(emptySet(), times.map { it.sentence }.toSet() - part.toSet())
      assertTrue(times.size >= 0.95 * part.count(), "${times.size} of ${part.count()}")
    }
  }

  @Test
  fun aPlaceSetByHandIsStrongerThanTheSearch() {
    val work = works.first()
    val edition =
      work.map { text ->
        text.split(' ').joinToString(" ") { if (random.nextDouble() < 0.25) word() else it }
      }
    val book = BookIndex(work + edition)
    val reading = read(20..100, work)
    assertTrue(book.sentenceTimes(reading.heard).all { it.sentence < work.size })

    val known = KnownPlace(reading.starts.getValue(50), work.size + 50)
    val after =
      book.sentenceTimes(reading.heard, listOf(known)).filter { it.startMs >= known.timeMs }
    assertTrue(after.size > 35, "${after.size}")
    assertTrue(after.all { it.sentence >= work.size + 49 })
  }

  @Test
  fun shortFormsAndNumbersMatchTheirSpokenWords() {
    val book = BookIndex(listOf("Mr. Beaver didn’t see 42 fish in the café."))
    val heard =
      "mister beaver didn't see forty two fish in the cafe".split(' ').mapIndexed { index, word ->
        HeardWord(word, index * 300L, index * 300L + 300)
      }
    assertEquals(listOf(SentenceTime(0, 0, 3000, 6000, 1f)), book.sentenceTimes(heard))
  }

  @Test
  fun aNumberSaidInTheIntroductionDoesNotMoveTheChapterName() {
    val intro =
      "chapter five of the road to us by l frankbam this labor ox recording is in the public " +
        "domain chapter"
    val chapter =
      listOf("5.", "The Rainbow's Daughter", "Toto, now allowed to run about, was glad to be free.")
    val read = "five the rainbows daughter toto now allowed to run about was glad to be free"
    val heard =
      "$intro $read".split(' ').mapIndexed { index, word ->
        HeardWord(word, index * 300L, index * 300L + 300)
      }
    val start = intro.split(' ').size * 300L
    assertEquals(
      listOf(start, start + 300, start + 1200),
      BookIndex(chapter).sentenceTimes(heard).map { it.startMs },
    )
  }

  @Test
  fun nothingIsFoundInSilenceOrInAnEmptyBook() {
    assertEquals(emptyList(), collection.sentenceTimes(emptyList()))
    assertEquals(emptyList(), BookIndex(emptyList()).sentenceTimes(read(0..20).heard))
    assertEquals(emptyList(), collection.sentenceTimes(Reading().apply { say(foreign(300)) }.heard))
  }

  private fun checkTimes(book: BookIndex, reading: Reading, least: Double) {
    val times = book.sentenceTimes(reading.heard)
    val near = times.count { time ->
      reading.starts[time.sentence]?.let { abs(it - time.startMs) <= 700 } == true
    }
    assertTrue(near >= least * reading.starts.size, "$near of ${reading.starts.size}")
    assertEquals(emptySet(), times.map { it.sentence }.toSet() - reading.all)
    assertEquals(times.map { it.startMs }.sorted(), times.map { it.startMs })
    times.zipWithNext().forEach { (one, next) -> assertTrue(one.hideMs <= next.startMs) }
  }

  private fun read(sentences: IntRange, from: List<String> = works.flatten()) =
    Reading(from).apply { sentences.forEach { read(it) } }

  private inner class Reading(private val from: List<String> = works.flatten()) {
    val heard = mutableListOf<HeardWord>()
    val starts = mutableMapOf<Int, Long>()
    val all = mutableSetOf<Int>()
    private var now = 0L

    fun read(sentence: Int, errors: Double = 0.1, counts: Boolean = true) {
      if (counts) starts[sentence] = now
      all += sentence
      say(from[sentence].split(' '), errors)
      now += 400
    }

    fun say(words: List<String>, errors: Double = 0.0) {
      for (word in words) {
        val end = now + 40 * word.length + 100
        if (random.nextDouble() >= errors) {
          heard += HeardWord(word, now, end)
        } else if (random.nextBoolean()) {
          heard += HeardWord(word(), now, end)
        }
        now = end
      }
    }
  }

  private fun foreign(count: Int) = List(count) { "x" + word() }

  private fun sentence() =
    List(random.nextInt(4, 16)) { vocabulary.random(random) }.joinToString(" ")

  private fun word() =
    List(random.nextInt(1, 4)) {
        "bcdfghklmnprstvwz".random(random).toString() + "aeiou".random(random)
      }
      .joinToString("")
}
