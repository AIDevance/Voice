# Voice Reader: state

Updated 1 January 2027. Stage S0 of [ROADMAP.md](ROADMAP.md).

## Phone check on 1 January 2027

We tested the local debug APK on a Samsung Galaxy S24 FE with the workspace on `task/reader-actions`.
We used `adb shell input` and `adb exec-out screencap -p` with a Narnia audiobook and the complete EPUB collection.

- Voice Reader grouped the MP3 files into one book. The reader opened the EPUB and restored the section after reopening.
- A manual selection stayed visible during playback. The actions menu and the AI preview opened. We sent no request.
- The reader did not highlight the spoken sentence automatically (task 2.4). This build uses manual marks.
  We did not test playback with a saved mark.
- The section menu showed only numbers. We had to open sections to find the matching chapter (task 5.4).
- After we removed the test entry and added the audiobook folder, the library showed no books.
  The book appeared after we left and reopened the library. The cause is unknown (task 1.4).

## Works

- Task 0.1. The unchanged fork passes every check, the smoke test included: [run 53000438119](https://github.com/shafed/Voice/actions/runs/53000438119).
- Task 0.2. Both ways reach the target of 95% on clean recordings: [run 53004158713](https://github.com/shafed/Voice/actions/runs/53004158713).

| 1.34 hours, 664 sentences, a book of 54,109 words | Screen right | Median error of the start | Start within 0.3 s | Screen right with music and hiss |
| --- | --- | --- | --- | --- |
| A. Moonshine tiny, 29 MB | 99.4% | 0.56 s | 13% | 93.1% |
| A with the forced aligner, 77 MB | 99.6% | 0.025 s | 93% | not measured |
| **B. Small CTC model, 76 MB** | **99.8%** | **0.055 s** | **97%** | **97.6%** |

- The seven Oz books in one text: each of the seven chapters found its own work. All 30-second samples were right.
  Of the 15-second samples none was wrong, and up to one in each chapter gave no answer.
- On these recordings no way put a time on a sentence that nobody read. In the Oz chapters this happened to one or two sentences of 565.
- The speed on one thread of a GitHub machine is 0.02 to 0.03 seconds for each second of sound. The phone is not measured.

The CTC model learned from recordings of the same kind as these, so its numbers can be lower on other readers.
The test with an own audiobook on the phone decides.

## In progress

- Review of the branches `task/*`. They wait for the approval of the plan (task 0.3).

## Not verified

- Speed, memory, heat and battery on a phone.
- Whether the speech engine can open a model in the shared folder without a copy.

## Needed from the repository owner

- A signing key as a repository secret, before the first APK for daily use. Without it a new APK cannot install over the old one.

## Decisions

| Decision | Reason |
| --- | --- |
| Tasks are in ROADMAP.md, not in GitHub Issues | The repository owner chose this |
| Own database next to the database of Voice | Migrations from upstream still apply |
| The matching code is plain Kotlin without the speech engine | The model can change. Tests run without a phone |
| First model: the small CTC model (`sherpa-onnx-nemo-ctc-en-conformer-small`, CC BY 4.0) | The only way above 95% in every case of the benchmark. One model gives the words and their times |
| Moonshine stays the second choice behind the same interface | AIDevance Recorder uses the same file, so a phone with Recorder needs no download. It fell to 93.1% with music and hiss |
| Speech engine: sherpa-onnx, inside the APK | It runs on Android without the internet, has an open license (Apache-2.0) and is already used on phones by AIDevance Recorder |

## Next

1. Approval of this plan and of the result (task 0.3).
2. Fix the findings of the review, then merge the branches in this order: `task/reader-identity`, `task/reader-apk`,
   `task/ebook-epub`, `task/ebook-fb2`, `task/reader-screen`, `task/reader-selection`, `task/reader-actions`.
3. Tasks 2.2 and 2.3.
