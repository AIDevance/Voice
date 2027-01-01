package voice.ebook

import org.junit.Assert.assertEquals
import org.junit.Test

class SentencesTest {
  private fun check(vararg expected: String) {
    val text = expected.joinToString("")
    assertEquals(expected.toList(), sentences(text).map { text.substring(it) })
  }

  @Test
  fun aShortFormOrAnInitialDoesNotEndASentence() {
    check("Then Mr. Beaver took Dr. C. S. Lewis home. ", "He slept.")
    check("Он приехал в г. Москву к А. С. Пушкину. ", "Потом уехал.")
  }

  @Test
  fun theWordIEndsASentence() {
    check("It was I. ", "He knew.")
  }

  @Test
  fun speechStaysWithItsVerb() {
    check("“Is it safe?” asked Lucy. ", "“Safe?” said Mr. Beaver. ", "“Who said that?”")
    check("«Да!» — сказал он. ", "«Нет?» ", "Он ждал.")
  }

  @Test
  fun aPauseDoesNotEndASentence() {
    check("Well... maybe. ", "And then… ", "Nothing!")
  }

  @Test
  fun aNumberStaysWithItsHeading() {
    check("1. The Wrong Door")
  }

  @Test
  fun eachLineOfAVerseIsASentence() {
    check("Wrong will be right,\n", "At the sound of his roar,\nsorrows will be no more.")
  }

  @Test
  fun aSentenceCanEndWithoutASpace() {
    check("你好。", "再见！")
  }

  @Test
  fun aTextWithoutAnEndIsOneSentence() {
    check("Chapter One")
    check("...")
  }
}
