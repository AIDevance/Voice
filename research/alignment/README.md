# Tying a recording to the text of a book

This benchmark answers one question before the app is built: can a phone without the internet find the place of an
audiobook in an ebook, and give every sentence a time?

It runs on GitHub Actions, see `.github/workflows/alignment_benchmark.yml`. The result is the `alignment-result` artifact.

## The steps

1. Cut the sound at pauses.
2. Recognize rough words on the device.
3. Find the place in the whole book by groups of four words. The order of works, chapters and files plays no part.
4. Align the words with a small window of the book. A bad block is searched again in the whole book, so an error in one
   place does not move the rest.
5. Optionally, ask a forced aligner for the time of each word of the known text.

A sentence gets a time only if at least half of its words matched. The rest stay without a time.

## The ways compared

| Way | Models | Download |
| --- | --- | --- |
| A | Moonshine tiny for words, english_mfa 3.1.0 for times | 29 MB + 48 MB |
| B | A small CTC model for words and times | 76 MB |

Each way is measured with and without the forced aligner.

## The data

- **Times.** The longest recordings of LibriSpeech dev-clean, joined from utterances. The start of each utterance is
  known, because the benchmark joins them itself. The book holds the text of every dev-clean recording in random order.
  About 3% of the utterances are read but absent from the book, and about 3% are in the book but not read.
- **Collection.** Seven Oz books in one text, in the order of the story. One LibriVox chapter from each, in another
  order. The program is not told which work it hears.

## The measures

- *Screen right* is the main one: the share of the time of the known sentences when the screen shows the right one.
  Nothing is left out: sentences without a time count as *blank*, not as skipped.
- *Start within 0.3 s, 0.5 s, 1 s* counts all sentences, those without a time as failures.
- The speed is that of one thread of a GitHub machine. It says how the ways compare. It is not the speed of a phone.
