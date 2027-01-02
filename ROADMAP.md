# Voice Reader: tasks

Each stage gives something that a person can check. The state is in [PROGRESS.md](PROGRESS.md), the requirements are in [SPEC.md](SPEC.md).

**Critical path:** S0 → S1 → S2 → S3 → S4 → S7. S5 and S6 can go next to it.

## S0. Plan and check of the main risk

| Task | Depends on | Done when |
| --- | --- | --- |
| 0.1 Build and test the unchanged fork | | CI is green on `main` |
| 0.2 Compare two ways to find the text | | The benchmark gives numbers for both on the same data |
| 0.3 Requirements, tasks and rules | 0.2 | The plan and the result are approved |

## S1. A separate app

| Task | Depends on | Done when |
| --- | --- | --- |
| 1.1 Own application ID, name and icon color | 0.3 | The APK installs next to Voice |
| 1.2 An APK from GitHub Actions for each merge | 1.1 | The APK is an artifact of the run |
| 1.3 One permanent signing key. AIDevance signs each release on its own computer, and the key stays there | AIDevance | A second APK installs over the first one and keeps the data |
| 1.4 Check library updates after import | 1.1 | Remove the last entry and import a folder. The book appears without reopening the library. |

## S2. One book from start to end

| Task | Depends on | Done when |
| --- | --- | --- |
| 2.1 `:core:ebook` reads EPUB | 0.3 | B1 to B3 pass for EPUB |
| 2.2 `:core:alignment` in Kotlin | 0.2 | The Kotlin code gives the same result as the benchmark on the same heard words |
| 2.3 `:core:speech`: engine, model download, checksums | 0.2 | An emulator test turns a known recording into the known words |
| 2.4 The text panel in the player, sentence mark | 2.1, 2.2, 2.3 | One linked EPUB shows the right sentence during playback |

## S3. The collection

| Task | Depends on | Done when |
| --- | --- | --- |
| 3.1 Find the work by samples from several places of the audiobook | 2.4 | A2 passes for all seven |
| 3.2 Books of several files, other chapter borders | 3.1 | The test book with other borders passes |
| 3.3 Confidence, recovery, correction by hand | 3.1 | A4 and A5 pass |

## S4. Work in the background

| Task | Depends on | Done when |
| --- | --- | --- |
| 4.1 Saved pieces, order of work, continue after a restart | 2.4 | A test stops the process in the middle and loses at most one piece |
| 4.2 Progress, pause, cancel, only while charging | 4.1 | W1 and W3 pass |
| 4.3 Heat, memory and load control, built-in report | 4.1 | The report shows speed, memory and temperature on the phone |

## S5. Reading and asking

| Task | Depends on | Done when |
| --- | --- | --- |
| 5.1 Full screen, scroll, font size, theme of the app | 2.4 | T3 and T4 pass |
| 5.2 Selection that survives playback | 5.1 | T5 passes in a UI test |
| 5.3 Copy, translate, share, ask an AI, listen | 5.2 | The request tests pass, also at the start and end of a book |
| 5.4 Show section titles in the reader menu | 5.1 | Listeners can find a chapter by title. An EPUB without headings takes the titles from its table of contents. Sections without titles keep their numbers. |

## S6. More books

| Task | Depends on | Done when |
| --- | --- | --- |
| 6.1 FB2 and FB2.ZIP | 2.1 | B1 passes for both |
| 6.2 The ebook library, one ebook for several audiobooks, group link | 2.4 | B4 and B5 pass |
| 6.3 Models from the shared folder | 2.3 | G4 passes, or a measurement shows why it cannot |

## S7. Check and release

| Task | Depends on | Done when |
| --- | --- | --- |
| 7.1 Measurements on the Galaxy S24 FE | S3, S4 | The numbers are in PROGRESS.md |
| 7.2 Independent review of the code and the requirements | S1 to S6 | Each finding is fixed or has a reason |
| 7.3 Instructions, APK, list of limits | 7.2 | The repository owner uses the APK with an own book |

The first useful version is S1 to S4 with the panel of 2.4. S5 and S6 complete the requirements.

## S8. Publication

The app is a modified version of Voice under GPL-3.0. The first public version comes after S2.

| Task | Depends on | Done when |
| --- | --- | --- |
| 8.1 README: a modified version of Voice by Paul Woitaschek, since when, what we added, the license, no connection with the author | 0.3 | A reader of the first screen knows all of this |
| 8.2 The same in the app. Questions and error reports go to this repository. Own privacy text. The support screen says that the money goes to the author of Voice, or it is not there | 1.1 | No link in the app sends our users to the author of Voice by mistake |
| 8.3 A list of everything taken from others: speech engine, model, fonts, libraries, each with its license | 2.3 | Each part of the APK is in the list |
| 8.4 A release: a tag on the exact source, the signed APK, its SHA-256, the license, the list from 8.3, a link to the source | 1.3, 2.4, 8.1 to 8.3 | The APK from the link installs, and the tag builds the same version |
| 8.5 A page with a description, screenshots and the download link, in English and Russian | 8.4 | The link on the page gives the released file |
| 8.6 Offer our additions to the author of Voice, in parts. The author decides. Before this, the repository owners lift the rule against upstream pull requests in AGENTS.md | 8.5 | The author has an offer with a working example |

## Later

- A mark for each word instead of each sentence, if the phone is fast enough.
- Audiobooks that play from an Audiobookshelf server and are not on the phone.
- Other languages.

## Who does what

One agent works in a module at a time. No module has two writers.

| Area | Owner |
| --- | --- |
| Architecture, `:core:alignment`, `:core:speech`, `:core:reader`, merges | Claude |
| `:core:ebook` (2.1, 6.1), application ID and APK (1.1, 1.2), `:features:reader` (S5), checks on the phone | Codex |
| Independent review (7.2) | An agent that did not write the code |
