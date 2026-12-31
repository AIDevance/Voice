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
- **Harder cases** on the same recordings:
  - *other edition*: one word in twelve is changed, left out or added in the book;
  - *repeated sentences*: one sentence in ten stands in the book twice more;
  - *music and hiss*: 30 seconds of chords, then the reading with noise 10 dB under the voice.
- **Collection.** Seven Oz books in one text, in the order of the story. One LibriVox chapter from each, in another
  order. The program is not told which work it hears. The sentences of the chapter are known from its headings.

## The measures

- *Screen right* is the main one: the share of the time of the known sentences when the screen shows the right one.
  Nothing is left out: sentences without a time count as *blank*, not as skipped.
- *Start within 0.3 s, 0.5 s, 1 s* counts all sentences, those without a time as failures.
- *Two ways compared* is the difference between two independent models on real sentences. It is not an accuracy: both
  can be wrong in the same place.
- The speed is that of one thread of a GitHub machine. It says how the ways compare. It is not the speed of a phone.

## What changed after the first run

The first run is [53001436109](https://github.com/shafed/Voice/actions/runs/53001436109). Its numbers looked wrong in two places, so the second run measures them again:

- The start of an utterance was the first sound louder than the loudest place minus 35 dB. In a noisy recording this is
  the silence before the first word. The second rule also measures the background. The result gives both.
- The share of the sentences of a chapter counted from the first to the last sentence that was found. Now it counts from
  the heading of the chapter to the next heading.
- A sentence now leaves the screen when the reader says words that are not in the book.
