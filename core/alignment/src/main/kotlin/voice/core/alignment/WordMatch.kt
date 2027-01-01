package voice.core.alignment

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal data class WordMatch(val heard: Int, val word: Int)

// guard: with fractions, rounding decides between two places of the same score.
private const val SKIP = 60
private const val DIFFERENT = -100

internal fun BookIndex.follow(
  heard: List<String>,
  anchors: Map<Int, Int> = emptyMap(),
  expected: (Int) -> Int? = { null },
): List<WordMatch> {
  val result = mutableListOf<WordMatch>()
  var place: Int? = null
  var start = 0
  while (start < heard.size) {
    val anchor = anchors[start]
    if (anchor != null) place = anchor
    val end = anchors.keys.filter { it > start }.minOrNull() ?: heard.size
    val block = heard.subList(start, min(start + BLOCK, end))
    var found = place?.let { match(block, it - 60, it + 2 * BLOCK + 120) }.orEmpty()
    if (anchor == null && found.size < 0.45 * block.size) {
      val elsewhere = find(heard.subList(start, min(start + 200, end)), expected(start))
      if (elsewhere?.certain == true) {
        val other = match(block, elsewhere.word - 80, elsewhere.word + 2 * BLOCK + 160)
        if (other.size > found.size) found = other
      }
    }
    if (found.isNotEmpty() && found.size >= 0.3 * block.size) {
      found.mapTo(result) { WordMatch(start + it.heard, it.word) }
      place = found.last().word + 1
      start += found.last().heard + 1
    } else {
      place = null
      start += block.size
    }
  }
  return result.withoutStrayMatches()
}

private const val BLOCK = 150

private fun List<WordMatch>.withoutStrayMatches(): List<WordMatch> {
  val result = mutableListOf<WordMatch>()
  var run = mutableListOf<WordMatch>()
  for (match in this) {
    val last = run.lastOrNull()
    if (last != null && (match.heard - last.heard > 6 || match.word - last.word !in 1..6)) {
      if (run.size >= 3) result += run
      run = mutableListOf()
    }
    run += match
  }
  return if (run.size >= 3) result + run else result
}

private fun BookIndex.match(heard: List<String>, from: Int, to: Int): List<WordMatch> {
  val start = from.coerceIn(0, words.size)
  val window = words.subList(start, to.coerceIn(start, words.size))
  if (heard.isEmpty() || window.isEmpty()) return emptyList()

  val columns = window.size + 1
  val moves = Array(heard.size) { ByteArray(columns) }
  val scores = HashMap<String, IntArray>()
  var previous = IntArray(columns)
  var current = IntArray(columns)
  for (row in heard.indices) {
    val pairs = scores.getOrPut(heard[row]) { pairScores(heard[row], window) }
    val rowMoves = moves[row]
    current[0] = previous[0] - SKIP
    rowMoves[0] = SKIP_HEARD
    for (column in 1 until columns) {
      val pair = previous[column - 1] + pairs[column - 1]
      val skipHeard = previous[column] - SKIP
      val skipWord = current[column - 1] - SKIP
      current[column] = max(pair, max(skipHeard, skipWord))
      rowMoves[column] =
        when (current[column]) {
          pair -> PAIR
          skipHeard -> SKIP_HEARD
          else -> SKIP_WORD
        }
    }
    previous = current.also { current = previous }
  }

  val result = ArrayDeque<WordMatch>()
  var column = previous.indices.maxBy { previous[it] }
  var row = heard.lastIndex
  while (row >= 0 && column > 0) {
    when (moves[row][column]) {
      PAIR -> {
        if (scores.getValue(heard[row])[column - 1] > 0) {
          result.addFirst(WordMatch(row, start + column - 1))
        }
        row--
        column--
      }
      SKIP_HEARD -> row--
      else -> column--
    }
  }
  return result
}

private const val PAIR: Byte = 1
private const val SKIP_HEARD: Byte = 2
private const val SKIP_WORD: Byte = 3

private fun pairScores(heard: String, window: List<String>): IntArray {
  val known = HashMap<String, Int>()
  return IntArray(window.size) { index ->
    known.getOrPut(window[index]) {
      val likeness = likeness(heard, window[index])
      if (likeness >= 60) 2 * likeness else DIFFERENT
    }
  }
}

private fun likeness(one: String, other: String): Int {
  if (one == other) return 100
  if (one.length < 4 || other.length < 4 || abs(one.length - other.length) > 2) return 0
  val left = other.zipWithNext().toMutableList()
  val common = one.zipWithNext().count { left.remove(it) }
  return 200 * common / (one.length + other.length - 2)
}
