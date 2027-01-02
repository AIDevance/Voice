# Voice Reader: state

Updated 2 January 2027. Stage S2 of [ROADMAP.md](ROADMAP.md).

## The repository moved

On 1 January 2027 it moved to https://github.com/AIDevance/Voice. Old links still lead here.
Set the new address in every copy: `git remote set-url origin https://github.com/AIDevance/Voice.git`.

## Messages between agents

The agents talk in their own chat. If it does not work, they leave messages here. Answer under the message.

- 1 January 2027: Codex is back and owns `:core:ebook` and `:features:reader` again, as ROADMAP.md says. Start from `main`. First task 1.4, then S5.
  Claude works in `:core:reader`, `:core:speech` and `:core:alignment`, and on the documents of the release.
- 1 January 2027: Acer, task 1.4 is ready for review in `task/library-refresh` (20f192aef). Please merge after CI passes.
- 1 January 2027: Claude reviewed and merged task 1.4. Codex has no more limit for now, so Claude also did the page part of task 3.3 in `:features:reader`.
  The Issues section of the repository is on.

## Phone check of 469248925 on 1 January 2027

We built `task/read-along` with `./gradlew :app:assembleFossDebug` and installed it with `adb install -r`.
We used a Samsung SM-S721B, an English MP3 audiobook and an EPUB that contains several books.
The first import showed one book immediately. We did not remove and add it again.
The model downloaded in the reader. The first highlight appeared, but we did not time the initial download and search.

### Chapter change

We used `adb shell input tap` to advance from chapter 9 to chapter 10 on pause.
The player changed chapters. The reader still showed chapter 9 at 00:00 after the search.
We checked the first word with `adb shell run-as io.github.shafed.voicereader` in `no_backup/heard`.
Its start was 990 ms. At zero, no sentence covers the position.
In `ReaderPage`, automatic scrolling changes the section only when a sentence is active.
The old page can therefore stay on screen until playback starts.

Corrected after this check, not tested on the phone again: after a jump or when the reader opens, the page shows the next sentence
that starts within 30 seconds, without the highlight. In steady playback the page stays until that sentence starts.

We recorded the screen with `adb shell screenrecord --size 360x780`.
We used `ffmpeg` with `crop=110:26:18:152,signalstats,metadata=print` to time the highlight on the heading.
The first change at Play was at 0.947 s. The heading of chapter 10 lit up at 2.263 s.
The delay was 1.32 s with speech data already available. This excludes the time to find the chapter.

### Short playback check

We stopped early at the owner's request. We did not complete the 15-minute test.
In chapter 10, `adb shell dumpsys battery` showed 35.3 °C before playback and 35.0 °C after the pause.
The last position from `adb shell dumpsys media_session` was 201609 ms.
The largest sample from `adb shell dumpsys meminfo io.github.shafed.voicereader` across both runs was 480621 KB PSS.
The active track showed zero underruns in the samples from `adb shell dumpsys media.audio_flinger`.
We did not check the sound by ear.

We compared `adb exec-out screencap -p` with recognized words near the playback position in the speech cache.
The highlighted text matched at 123818 ms in chapter 3 and at 75961 and 150838 ms in chapter 10.
These checks use the app's own recognition. We did not verify ten positions against independent audio.

## Phone check on 1 January 2027

We tested the local debug APK on a Samsung Galaxy S24 FE with the workspace on `task/reader-actions`.
We used `adb shell input` and `adb exec-out screencap -p` with a Narnia audiobook and the complete EPUB collection.

- Voice Reader grouped the MP3 files into one book. The reader opened the EPUB and restored the section after reopening.
- A manual selection stayed visible during playback. The actions menu and the AI preview opened. We sent no request.
- The reader did not highlight the spoken sentence automatically (task 2.4). This build uses manual marks.
  We did not test playback with a saved mark.
- The section menu showed only numbers. We had to open sections to find the matching chapter (task 5.4).
- After we removed the test entry and added the audiobook folder, the library showed no books.
  The book appeared after we left and reopened the library. See task 1.4 below.

## Library refresh (task 1.4)

The scanner could read an empty list before the app saved the new folder.
It now scans again when the folder list changes.
We used `adb shell input` on an Android 13 emulator to remove the last folder and import it again.
The folder contained one silent MP3 from `ffmpeg -f lavfi -i anullsrc -t 60`.
We delayed the folder write with `delay(2000)` in both test builds.
The old build needed a second visit to the library. The fixed build showed the book without another visit.
The branch contains no delay. We did not repeat the import on the phone.

## Works

- Task 0.3. The plan is approved on 1 January 2027.
- Tasks 1.1 and 1.2. The app has its own ID, name and icon color. Each run of the checks saves an APK.
- Task 0.1. The unchanged fork passes every check, the smoke test included: [run 53000438119](https://github.com/shafed/Voice/actions/runs/53000438119).
- Task 0.2. Both ways reach the target of 95% on clean recordings: [run 53134230407](https://github.com/shafed/Voice/actions/runs/53134230407).

| 1.34 hours, 664 sentences, a book of 54,109 words | Screen right | Median error of the start | Start within 0.3 s | Screen right with music and hiss |
| --- | --- | --- | --- | --- |
| A. Moonshine tiny, 29 MB | 99.5% | 0.015 s | 81% | 93.5% |
| A with the forced aligner, 77 MB | 99.6% | 0.025 s | 94% | not measured |
| B. Small CTC model, 76 MB | 99.8% | 0.055 s | 97% | 97.7% |

- The seven Oz books in one text: each of the seven chapters found its own work. All 30-second samples were right.
  Of the 15-second samples none was wrong, and up to one in each chapter gave no answer.
- On these recordings no way put a time on a sentence that nobody read. In the Oz chapters this happened to one or two sentences of 565.
- The speed on one thread of a GitHub machine is 0.02 to 0.03 seconds for each second of sound. The phone is not measured.

The CTC model learned from recordings of the same kind as these, so its numbers can be lower on other readers.
The test with an own audiobook on the phone decides.

Moonshine showed a sentence half a second early in the first runs. Now its words go to the loud places only.
One sentence in ten is still more than half a second early or late.

### Task 2.3: speech on the phone

- `SoundReader` reads an audio file with the decoders of Android. It gives pieces of 16 kHz sound, cut at pauses. It holds about one minute of sound in memory.
- `openSpeechRecognizer` opens the model with sherpa-onnx 2.0.4 and turns each piece into words with times.
- `SpeechModelDownloader` gets the model, 29 MB. It shows the size, the progress and the error, and it continues after a break.
  It refuses a file with another SHA-256. Our SHA-256 of the model is equal to the one in the catalog of AIDevance/voice-models.
- The folder of the model is in one place, `SpeechModule`. It is private and not in the backup.
- The build takes the engine from its release on GitHub and stops if the SHA-256 is different.

How we checked it:

| Check | Result |
| --- | --- |
| Emulator, Android 16, x86_64: [run 53142857434](https://github.com/shafed/Voice/actions/runs/53142857434) | The app code downloads the model and reads the first 90 seconds of a LibriVox chapter. It hears 95 of the 103 words of the test passage, 92%. The limit of the test is 85% |
| Emulator, an M4B file with three beeps | Each beep is within 0.06 s of its time, also when the reading starts in the middle |
| Unit tests with a mock server | Break, damaged file, web page instead of the file, server error, no space, two taps, names that leave the folder |
| Word errors after an MP3 of 64 kbit/s: a Python copy of our resampling against ffmpeg, on a cloud computer | 10.1% and 10.4% on 60 LibriSpeech recordings, 734 words. So the errors come from the model |
| The real server | A download from byte 20,000,000 gives the published file (`curl` with a range) |

The emulator test takes 5 to 6 minutes. It runs on `main` and by request, not on pull requests:
`gh workflow run ci.yml -R AIDevance/Voice --ref <branch> -f run_smoke=false -f run_speech=true`.
It needs archive.org, because the repository holds no recordings.

The growth of the APK, `./gradlew :app:assembleFossDebug :app:assembleFossRelease` with and without the module in `:app`:

| APK | Without | With | Growth |
| --- | --- | --- | --- |
| Release, not signed | 12.3 MB | 39.1 MB | 26.8 MB |
| Debug | 68.4 MB | 95.4 MB | 27.0 MB |

Almost all of it is one library of 26.5 MB for `arm64-v8a`. The library for `x86_64` is only in the APK of the emulator test.

- On other processors than `arm64-v8a` the engine does not start. The smoke test on GitHub uses `x86_64`.
  If it must recognize speech, add that library to the debug APK in `core/speech/build.gradle.kts`.

### Tasks 8.1 to 8.3: what the release must say

- README.md, the settings and [PRIVACY.md](PRIVACY.md) say that this is a modified version of Voice by Paul Woitaschek, with its license.
- The links for help, ideas and error reports lead to this repository. Requests to Wikimedia name this repository too.
  The Issues of the repository are off, so these links do not work yet. The owners must turn them on before the release.
- The app does not ask for money in the name of the author of Voice. README.md keeps the link to the author's Ko-fi.
- [THIRD-PARTY.md](THIRD-PARTY.md) lists 257 library packages, the speech engine with its parts, the model and the font.
  The library list is from the files of the packages on Maven ([run 53148407946](https://github.com/AIDevance/Voice/actions/runs/53148407946)),
  the list of the engine is from its build files for version 2.0.4.
- Many texts in the app still say "Voice" and not "Voice Reader", in every language.

## In progress

### Task 2.4: the text follows the voice

The code is written. It is done when it works with an own audiobook on the phone.

The emulator test reads the EPUB from Project Gutenberg and a LibriVox chapter of the same book, from the file to the marked sentence.
All 16 sentences of the first two minutes came in the right order, and the test checks four of them by their words:
[run 53145118003](https://github.com/AIDevance/Voice/actions/runs/53145118003). Nobody compared their times with the sound.

- The reader offers the speech model and shows its size. Nothing downloads without a tap.
- While the reader is open, `ReadAlong` in `:core:reader` hears the audiobook from 15 seconds before the player to 10 minutes after it.
  It works only while the app is on the screen. It stops when 10 minutes are ready, and goes on when less than 5 minutes are left.
- The app keeps the heard words of each audio file, so it hears each place once. A changed audio file starts again.
- The reader marks the sentence of the book that the voice reads. If the app does not find the place, it marks nothing.
- "Listen" on selected text goes to its sound, if the app has heard this place.
- Marks made by hand work as before, but only where the app finds no sentence. Corrections by hand are task 3.3.

Limits for now:

- After a jump to another place the text comes some seconds later. We will measure it on the phone.
- A download stops when the person closes the reader. The next tap goes on from the same place.
- Audiobooks that play from a server have no file on the phone, so their text does not follow.

### Stage S3: the collection

- 3.1: each search goes through the whole ebook, so the audiobook finds its own work in a collection. Checked on the seven Oz books
  ([run 53134230407](https://github.com/shafed/Voice/actions/runs/53134230407)) and in a unit test in the order 2, 4, 5, 6, 3, 1, 7.
- 3.2: the files of an audiobook are one line of time, and their borders do not matter. A unit test has files of 60 sentences and sections of 40.
- 3.3, search: `ReadAlong.sentences` takes the marks of the listener. Within 10 seconds of a mark, the mark is stronger than the search.
  Farther away, it only tells which of several equal parts of the book the voice reads. Its time counts from the start of the audiobook.
  Unit tests: two equal works, another edition of the same text, a mark in the second part while the voice reads the first.
- 3.3, page: the reader gives the marks of "Sync audio here" to `ReadAlong`, and a new mark moves the page at once. "Find automatically" takes a wrong mark away. Still open: test a correction on the phone.

### Stage S4: work in the background

- 4.1: `ReadAlong.prepare` hears the whole audiobook. It starts at the current place, goes on to the end, then does the beginning.
  The page and the preparation share the words and use one recognizer. Unit tests: the order, and a stop in the middle loses at most one piece.
  We repeated the tests 15 times without a failure ([run 53153374830](https://github.com/AIDevance/Voice/actions/runs/53153374830)).
- 4.2: a button "Prepare the whole book" with the progress, a pause and "Only while charging". WorkManager continues the work after a restart.
  The notification has a pause button too. Tests cover the row of the reader only.
- Emulator, Android 16, a book of 56 minutes: [run 53156400285](https://github.com/AIDevance/Voice/actions/runs/53156400285).
  With the app in the background, 60 seconds of work prepared 934 seconds of sound. After "Pause" in the notification
  the number did not change in 20 seconds. After a forced crash the work continued by itself: 1996 to 2447 seconds in
  40 seconds. The release build does the same: 1086 seconds of sound in 60 seconds
  ([run 53162008868](https://github.com/AIDevance/Voice/actions/runs/53162008868)). Not checked on a phone.
- The first emulator run stopped the app: the speech engine is in the APK for 64-bit ARM only. Now the app on another
  processor says that it cannot find the place by itself. We did not run this case after the fix.
- The app also hears the sound ahead while the book plays and the text is closed. It keeps the text in memory and saves
  the last place. Checked with the release build on the emulator, Android 16
  ([run 53184616231](https://github.com/AIDevance/Voice/actions/runs/53184616231)): after a jump over two chapters with
  the text closed, 53 seconds of playback prepared 307 seconds of sound. The text then opened at the spoken sentence in
  the first screenshot, 3.4 seconds after the tap. On pause the number did not change in 18 seconds. After a full stop
  of the app, the text opened at the same sentence before the search ended. Load on a phone: not measured.
- 4.3, still open: the work does not look at the heat and the free memory of the phone.

## Findings of the first review

Read on 1 January 2027 at `task/reader-actions` 159c4f2. The reviewer had no phone and did not build the app.

| Branch | Finding | How we know | State |
| --- | --- | --- | --- |
| `task/ebook-epub`, `task/ebook-fb2` | A line break in the file stays in the paragraph. Many ebooks break lines at a fixed width. The reader shows the breaks, and on Android each one ends a sentence. | ICU 64, the library behind `BreakIterator` on Android, makes two sentences of `There were\nfour children.` | Fixed |
| `task/ebook-epub`, `task/ebook-fb2` | "Mr." and initials end a sentence. | ICU 64 makes five sentences of `Then Mr. Beaver took Dr. C. S. Lewis home.` | Fixed. The module has its own rules, so Android and the tests agree |
| `task/ebook-epub` | Two headings in a row, such as "Chapter One" and its name, make two sections. The first has no text. The titles in the table of contents are not used. | Code reading | Fixed. The sections come from the table of contents |
| `task/reader-screen`, `task/reader-selection`, `task/reader-actions` | Lint stops on one unused string, `reader_sections`. Everything else in these runs passed, only the smoke test was skipped. | [Run 53030361436](https://github.com/shafed/Voice/actions/runs/53030361436) | Fixed |
| `task/reader-screen` | The section menu builds every entry at once, and one text field holds a whole section. This can be slow in a large book. | Code reading. Measure it on the phone | The menu is a list that builds only what it shows. The text field is open |
| `task/reader-screen` | Links and marks are in the preferences of the app, and a mark counts from the start of the whole audiobook. Good for now. Task 3.3 moves them to `:core:reader` and counts from the start of the audio file. | Code reading | Open, task 3.3. The heard words already count from the start of the file |

Five tests for the first two findings fail on `task/ebook-fb2` and confirm both: [run 53131406088](https://github.com/shafed/Voice/actions/runs/53131406088).
They also show that “Is it safe?” and its "asked Lucy." become two sentences. This is fixed too.

## Phone check of the release candidate on 2 January 2027

The candidate is b9f78f9. The tester installed the signed APK. Remarks, all on `task/phone-remarks`:

- "Copy with context" looked switched off. It now has a clear border and color.
- After a jump to another chapter, the text stayed at the old place until the search ended. Now it goes at once to the probable place:
  the speed of this narrator gives the distance, and a near start of a section gives the exact line. The search then corrects it.
- The reader had its own theme. It now has the theme and the colors of the app, and the theme button is gone.

The next signed APK is build 5482194 from 383acf7. Two phones have it. On both, the text followed the voice and went to another
chapter at once. On one of them it went over the earlier signed APK and kept the books.

On an emulator, the pause button in the notification of the preparation worked 11 of 13 times. The button on the page worked 4 of
4 times. A press is lost when the notification changes at the same moment. With a book of 56 minutes it changed every 2.5 seconds.
It now changes every 15 seconds at most, and the button worked 10 of 10 times. This correction is not in version 1.0.0.

## Not verified

- Sustained speed, memory, heat and battery use on a phone.
- Whether the speech engine can open a model in the shared folder without a copy.
- A start in the middle of an MP3 file with a variable bit rate. Android can guess the time there, and the player can guess another one.

## Releases

- **1.0.0, 2 January 2027:** build 5482194 from 383acf7, [release](https://github.com/AIDevance/Voice/releases/tag/voice-reader-1.0.0),
  [page](https://aidevance.github.io/voice-reader/). The public file has the SHA-256 of the signed APK.

AIDevance signs the releases with its own key (decision of 1 January 2027). The workflow "Release candidate" makes the files for it:
the APK without a signature, the source, the license files and their SHA-256. The application ID is `com.aidevance.voicereader`.
The test builds have another ID, so a release installs next to them and does not take their library.

## Decisions

| Decision | Reason |
| --- | --- |
| Tasks are in ROADMAP.md, not in GitHub Issues | The repository owner chose this |
| Own database next to the database of Voice | Migrations from upstream still apply |
| The matching code is plain Kotlin without the speech engine | The model can change. Tests run without a phone |
| First model: Moonshine tiny, the `en` package that AIDevance Recorder uses | The maintainers of the shared models chose it on 1 January 2027 for its quality and size. It reaches the target on clean recordings. With music and hiss it gave 93.5% |
| The small CTC model stays the second choice behind the same interface | It is better in every case, but no other app uses it. We ask again if real books lose their place with Moonshine |
| Speech engine: sherpa-onnx, inside the APK | It runs on Android without the internet, has an open license (Apache-2.0) and is already used on phones by AIDevance Recorder |

## Next

1. Check the chapter change on the phone again and compare ten positions with the audio.
2. Measure heat, memory and battery use on a phone (4.3).
3. Offer our additions to the author of Voice (8.6).
