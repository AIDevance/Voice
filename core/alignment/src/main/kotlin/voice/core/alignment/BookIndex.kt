package voice.core.alignment

import kotlin.math.abs
import kotlin.math.max

class BookIndex(sentences: List<String>) {

  internal val words: List<String>
  internal val firstWords = IntArray(sentences.size)
  private val ids = HashMap<String, Int>()
  private val phrases: LongArray

  init {
    words = buildList {
      sentences.forEachIndexed { index, sentence ->
        firstWords[index] = size
        spokenWords(sentence).mapTo(this) { it.text }
      }
    }
    val sequence = IntArray(words.size) { ids.getOrPut(words[it]) { ids.size } }
    // perf: a map of phrases takes ten times the memory in a collection of several novels.
    phrases = LongArray(max(0, words.size - PHRASE + 1)) { phraseKey(sequence, it) or it.toLong() }
    phrases.sort()
  }

  internal fun sentenceWords(sentence: Int): IntRange =
    firstWords[sentence] until (firstWords.getOrNull(sentence + 1) ?: words.size)

  internal fun sentenceOf(word: Int): Int {
    var low = 0
    var high = firstWords.size
    while (low < high) {
      val middle = (low + high) ushr 1
      if (firstWords[middle] <= word) low = middle + 1 else high = middle
    }
    return low - 1
  }

  internal fun find(heard: List<String>, expected: Int? = null): Place? {
    val sequence = IntArray(heard.size) { ids[heard[it]] ?: -1 }
    val votes = LinkedHashMap<Int, Double>()
    for (start in 0..heard.size - PHRASE) {
      val places = placesOf(sequence, start)
      for (place in places) {
        votes.merge(Math.floorDiv(place - start, BUCKET), 1.0 / places.size, Double::plus)
      }
    }
    if (votes.isEmpty()) return null
    val joined = votes.mapValues { (bucket, vote) ->
      vote + (votes[bucket + 1] ?: 0.0) + (votes[bucket - 1] ?: 0.0)
    }
    val highest = joined.values.max()
    // product: a place set by hand tells which copy of the same text the voice reads.
    val equal = if (expected == null) emptySet() else joined.filterValues { it >= 0.8 * highest }.keys
    val best =
      if (expected == null) joined.maxBy { it.value }.key
      else equal.minBy { abs(it * BUCKET - expected) }
    val score = joined.getValue(best)
    val second =
      joined.filterKeys { abs(it - best) > 10 && it !in equal }.values.maxOrNull() ?: 0.0
    return Place(
      word = best * BUCKET,
      share = score / (heard.size - PHRASE + 1),
      lead = score / (second + 0.5),
    )
  }

  private fun placesOf(sequence: IntArray, start: Int): List<Int> {
    if ((start until start + PHRASE).any { sequence[it] < 0 }) return emptyList()
    val key = phraseKey(sequence, start)
    val first = phrases.binarySearch(key).let { if (it < 0) -it - 1 else it }
    var end = first
    while (end < phrases.size && phrases[end] ushr WORD_BITS == key ushr WORD_BITS) end++
    // product: a phrase that is all over the book says little about the place.
    if (end - first > 20) return emptyList()
    return (first until end).map { (phrases[it] and WORD_MASK).toInt() }
  }
}

internal data class Place(val word: Int, val share: Double, val lead: Double) {
  val certain
    get() = share >= 0.06 && lead >= 2
}

private const val PHRASE = 4
private const val BUCKET = 40
private const val WORD_BITS = 21
private const val WORD_MASK = (1L shl WORD_BITS) - 1

private fun phraseKey(sequence: IntArray, start: Int): Long {
  var hash = 0L
  for (offset in 0 until PHRASE) hash = hash * 1_000_003 + sequence[start + offset]
  return (hash * -0x61c8864680b583ebL) and WORD_MASK.inv()
}
