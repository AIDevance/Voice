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

## The result

Second run, [53004158713](https://github.com/shafed/Voice/actions/runs/53004158713): 12 recordings, 1.34 hours, 664 sentences, a book of 54,109 words, sherpa-onnx 2.0.4.

| | A | A + aligner | B | B + aligner |
| --- | --- | --- | --- | --- |
| Screen right | 99.4% | 99.6% | 99.8% | 99.6% |
| Median error of the start | 0.56 s | 0.025 s | 0.055 s | 0.025 s |
| 95% of the errors are below | 0.88 s | 0.38 s | 0.15 s | 0.38 s |
| Start within 0.3 s | 13% | 93% | 97% | 94% |
| Start within 1 s | 97% | 98% | 99.6% | 98% |
| Text shown over sound that is not in the book | 2% | 9% | 9% | 28% |
| Sentences with a time that nobody read | 0 | 0 | 0 | 0 |
| Seconds of work for one second of sound | 0.021 | 0.029 | 0.026 | 0.033 |

| Harder cases, screen right | A | B |
| --- | --- | --- |
| Other edition | 99.3% | 99.6% |
| Repeated sentences | 99.4% | 99.8% |
| Music and hiss | 93.1% | 97.6% |

- Collection: every chapter found its own work. Of the samples of 30 and 60 seconds all were right. Of the samples of 15 seconds
  none was wrong, and up to one in each chapter gave no answer. Between 94% and 100% of the sentences of a chapter got a time.
  In one chapter one sentence (A) or two sentences (B) of another chapter got a time.
- The two ways differ by 0.02 to 0.04 seconds in the median on the Oz chapters, and by less than 0.3 seconds in 95% to 98% of the sentences.
- Peak memory of the whole Python process is 228 MB for A, 258 MB for B and 290 MB for the aligner. 148 MB of it is there before the model.
- The text of Moonshine on sherpa-onnx 1.13.8 and on 2.0.4 is equal in all 493 pieces.

B without the aligner is the only way above 95% in every case, and it needs one model.
Its authors trained it on LibriSpeech and other open speech, so these recordings suit it. Other readers can give lower numbers.

**Choice: A without the aligner.** Other AIDevance apps use the same 29 MB file, so a phone needs one model for all of them.
It reaches the target on clean recordings. B stays ready if real books lose their place.

## After the second run

- A spread the words of a piece over its silence too, so sentences started half a second early. Now only the loud places count.
- After a jump in the text the rest of the block was lost. Now it is searched again.

The fourth run, [53134230407](https://github.com/shafed/Voice/actions/runs/53134230407), measures both on the same recordings.
It also has the whole-number scores described below:

| | A, second run | A, fourth run | B, fourth run |
| --- | --- | --- | --- |
| Screen right | 99.4% | 99.5% | 99.8% |
| Median error of the start | 0.56 s | 0.015 s | 0.055 s |
| 95% of the errors are below | 0.88 s | 0.67 s | 0.13 s |
| Start within 0.3 s | 13% | 81% | 97% |
| Start within 1 s | 97% | 98% | 99.8% |
| Screen right, other edition | 99.3% | 99.5% | 99.6% |
| Screen right, music and hiss | 93.1% | 93.5% | 97.7% |

A still shows one sentence in ten more than half a second early or late. Music and hiss stay below the target of 95%.

## The Kotlin code

The same run gives the heard words of the seven Oz recordings, as both models heard them, to `:core:alignment`.
For each of the 14 pairs the test asks that 99% of the sentences get the same time within 0.05 seconds. It passes.
The first comparison, in the third run, failed at the start of a chapter. The reader says "chapter five" in the introduction and again before the chapter,
so two places had the same score, and the rounding of fractions chose the wrong one.
Since then the scores are whole numbers in both versions.

## What changed after the first run

The first run is [53001436109](https://github.com/shafed/Voice/actions/runs/53001436109). Its numbers looked wrong in two places, so the second run measures them again:

- The start of an utterance was the first sound louder than the loudest place minus 35 dB. In a noisy recording this is
  the silence before the first word. The second rule also measures the background. The result gives both.
- The share of the sentences of a chapter counted from the first to the last sentence that was found. Now it counts from
  the heading of the chapter to the next heading.
- A sentence now leaves the screen when the reader says words that are not in the book.
