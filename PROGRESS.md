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

- Task 0.1 in part. The unchanged fork passes type check, comment check, lint and core unit tests: [run 53000438119](https://github.com/shafed/Voice/actions/runs/53000438119). App unit tests and the smoke test still ran at the time of writing.

## In progress

- Task 0.2: the benchmark in the branch `research/alignment`.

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
| Speech engine: sherpa-onnx, inside the APK | It runs on Android without the internet, has an open license (Apache-2.0) and is already used on phones by AIDevance Recorder |

## Next

1. Read the result of the benchmark and choose the models.
2. Merge the plan.
3. Task 1.1.
