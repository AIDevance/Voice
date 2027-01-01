package voice.core.alignment

import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenWordsTest {

  private fun spoken(text: String) = spokenWords(text).map { it.text }

  @Test
  fun wordsAreTheWayTheyAreSaid() {
    assertEquals(listOf("mister", "obrien", "dont", "know"), spoken("Mr. O’Brien don't know!"))
    assertEquals(listOf("well", "known", "cafe"), spoken("WELL-known café…"))
    assertEquals(emptyList(), spoken("— ' …"))
  }

  @Test
  fun numbersBecomeWords() {
    assertEquals(listOf("zero", "nineteen", "twenty"), spoken("0 19 20"))
    assertEquals("one thousand nine hundred forty two".split(' '), spoken("1942"))
    assertEquals(listOf("12345678901234"), spoken("12345678901234"))
  }

  @Test
  fun eachWordKnowsItsPlaceInTheText() {
    val text = "  Dr. Café\u0301 — 42."
    assertEquals(
      listOf("Dr", "Café\u0301", "42", "42"),
      spokenWords(text).map { text.substring(it.range) },
    )
  }
}
