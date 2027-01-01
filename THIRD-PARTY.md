# Third-party parts

Voice Reader is made of the parts below. Voice Reader itself is under the [GNU GPL, version 3](LICENSE.md). All licenses in this list allow that.
The full license texts that must go with the app are in [THIRD-PARTY-LICENSES.txt](THIRD-PARTY-LICENSES.txt).

Checked on 1 January 2027. Check the list again before each release.

## The app that we change

| Part | Author | License |
|---|---|---|
| [Voice](https://github.com/PaulWoitaschek/Voice), the audiobook player | Paul Woitaschek and contributors | GPL-3.0 |

## Speech engine

The app contains `sherpa-onnx` 2.0.4 for Android without changes. Its build takes these parts:

| Part | License |
|---|---|
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 2.0.4 | Apache-2.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) 1.28.2, with [its own parts](https://github.com/microsoft/onnxruntime/blob/main/ThirdPartyNotices.txt) | MIT |
| [kaldi-decoder](https://github.com/k2-fsa/kaldi-decoder) 0.6.5 | Apache-2.0 |
| [kaldi-hmm-gmm](https://github.com/csukuangfj/kaldi-hmm-gmm) 1.4.0 | Apache-2.0 |
| [kaldi-native-fbank](https://github.com/csukuangfj/kaldi-native-fbank) 1.23.3 | Apache-2.0 |
| [kaldi_native_io](https://github.com/csukuangfj/kaldi_native_io) 1.23.2 | Apache-2.0 |
| [kaldifst](https://github.com/k2-fsa/kaldifst) 1.9.2 | Apache-2.0 |
| [OpenFst](https://github.com/csukuangfj/openfst) 1.8.5 | Apache-2.0 |
| [simple-sentencepiece](https://github.com/pkufool/simple-sentencepiece) 0.7 | Apache-2.0 |
| [Eigen](https://gitlab.com/libeigen/eigen) 5.0.1 | MPL-2.0 |
| [JSON for Modern C++](https://github.com/nlohmann/json) 3.12.0 | MIT |
| [utf8proc](https://github.com/JuliaStrings/utf8proc) 2.12.0 | MIT |
| [hclust-cpp](https://github.com/csukuangfj/hclust-cpp) 2026-02-25 | BSD-2-Clause |
| [KISS FFT](https://github.com/mborgerding/kissfft) | BSD-3-Clause |

## Speech model

The model is not in the APK. The app downloads it when the reader asks for it.

| Part | License |
|---|---|
| [Moonshine tiny, English](https://github.com/moonshine-ai/moonshine), from [AIDevance voice models](https://github.com/AIDevance/voice-models) | MIT |

## Font and pictures

| Part | License |
|---|---|
| [Literata](https://github.com/googlefonts/literata) | OFL-1.1 |
| Icons and pictures | They come with Voice, GPL-3.0. We changed the app icon |

## Libraries

These are the libraries of the release APK without Google services (`fossReleaseRuntimeClasspath`), with the license from the file of each library.

| Group | Libraries | Version | License |
|---|---|---|---|
| `androidx.activity` | `activity`, `activity-compose`, `activity-ktx` | 1.13.1 | Apache-2.0 |
| `androidx.annotation` | `annotation`, `annotation-experimental` | 1.11.0, 1.5.0 | Apache-2.0 |
| `androidx.appcompat` | `appcompat`, `appcompat-resources` | 1.8.0 | Apache-2.0 |
| `androidx.arch.core` | `core-common`, `core-runtime` | 2.2.0 | Apache-2.0 |
| `androidx.autofill` | `autofill` | 1.0.0 | Apache-2.0 |
| `androidx.collection` | `collection`, `collection-ktx` | 1.6.0 | Apache-2.0 |
| `androidx.compose` | `compose-bom` | 2026.12.00 | Apache-2.0 |
| `androidx.compose.animation` | `animation`, `animation-core`, `animation-graphics` | 1.13.1 | Apache-2.0 |
| `androidx.compose.foundation` | `foundation`, `foundation-layout` | 1.13.1 | Apache-2.0 |
| `androidx.compose.material` | `material-ripple` | 1.13.1 | Apache-2.0 |
| `androidx.compose.material3` | `material3`, `material3-ripple` | 1.5.0 | Apache-2.0 |
| `androidx.compose.runtime` | `runtime`, `runtime-annotation`, `runtime-retain`, `runtime-saveable` | 1.13.1 | Apache-2.0 |
| `androidx.compose.ui` | 7 libraries | 1.13.1 | Apache-2.0 |
| `androidx.concurrent` | `concurrent-futures`, `concurrent-futures-ktx` | 1.2.0 | Apache-2.0 |
| `androidx.core` | `core`, `core-ktx`, `core-remoteviews`, `core-viewtree` | 1.0.0, 1.1.0, 1.20.0 | Apache-2.0 |
| `androidx.cursoradapter` | `cursoradapter` | 1.0.0 | Apache-2.0 |
| `androidx.customview` | `customview`, `customview-poolingcontainer` | 1.0.0 | Apache-2.0 |
| `androidx.datastore` | 6 libraries | 1.3.0 | Apache-2.0 |
| `androidx.datastore` | `datastore-preferences-external-protobuf` | 1.3.0 | BSD-3-Clause |
| `androidx.documentfile` | `documentfile` | 1.1.0 | Apache-2.0 |
| `androidx.drawerlayout` | `drawerlayout` | 1.0.0 | Apache-2.0 |
| `androidx.emoji2` | `emoji2`, `emoji2-views-helper` | 1.7.0 | Apache-2.0 |
| `androidx.exifinterface` | `exifinterface` | 1.4.2 | Apache-2.0 |
| `androidx.fragment` | `fragment` | 1.5.4 | Apache-2.0 |
| `androidx.glance` | `glance`, `glance-appwidget`, `glance-appwidget-proto`, `glance-material3` | 1.2.0 | Apache-2.0 |
| `androidx.glance` | `glance-appwidget-external-protobuf` | 1.2.0 | BSD-3-Clause |
| `androidx.graphics` | `graphics-path`, `graphics-shapes` | 1.1.0 | Apache-2.0 |
| `androidx.interpolator` | `interpolator` | 1.0.0 | Apache-2.0 |
| `androidx.lifecycle` | 14 libraries | 2.11.1 | Apache-2.0 |
| `androidx.loader` | `loader` | 1.0.0 | Apache-2.0 |
| `androidx.media` | `media` | 1.7.0 | Apache-2.0 |
| `androidx.media3` | 10 libraries | 1.10.1 | Apache-2.0 |
| `androidx.navigation3` | `navigation3-runtime`, `navigation3-ui` | 1.2.2 | Apache-2.0 |
| `androidx.navigationevent` | `navigationevent`, `navigationevent-compose` | 1.1.1 | Apache-2.0 |
| `androidx.paging` | 5 libraries | 3.5.3 | Apache-2.0 |
| `androidx.profileinstaller` | `profileinstaller` | 1.4.1 | Apache-2.0 |
| `androidx.recyclerview` | `recyclerview` | 1.2.1 | Apache-2.0 |
| `androidx.resourceinspection` | `resourceinspection-annotation` | 1.0.1 | Apache-2.0 |
| `androidx.room` | `room-common`, `room-ktx`, `room-runtime` | 2.8.5 | Apache-2.0 |
| `androidx.savedstate` | `savedstate`, `savedstate-compose`, `savedstate-ktx` | 1.5.0 | Apache-2.0 |
| `androidx.sqlite` | `sqlite`, `sqlite-framework` | 2.6.2 | Apache-2.0 |
| `androidx.startup` | `startup-runtime` | 1.2.0 | Apache-2.0 |
| `androidx.tracing` | `tracing`, `tracing-ktx` | 2.0.1 | Apache-2.0 |
| `androidx.vectordrawable` | `vectordrawable`, `vectordrawable-animated` | 1.1.0 | Apache-2.0 |
| `androidx.versionedparcelable` | `versionedparcelable` | 1.1.1 | Apache-2.0 |
| `androidx.viewpager` | `viewpager` | 1.0.0 | Apache-2.0 |
| `androidx.window` | `window`, `window-core` | 1.5.0 | Apache-2.0 |
| `androidx.work` | `work-runtime`, `work-runtime-ktx` | 2.12.0 | Apache-2.0 |
| `com.github.ajalt.colormath` | `colormath` | 3.6.1 | MIT |
| `com.google.accompanist` | `accompanist-drawablepainter` | 0.37.3 | Apache-2.0 |
| `com.google.code.findbugs` | `jsr305` | 3.0.2 | Apache-2.0 |
| `com.google.errorprone` | `error_prone_annotations` | 2.28.0 | Apache-2.0 |
| `com.google.guava` | `failureaccess`, `guava` | 1.0.2, 33.3.1-android | Apache-2.0 |
| `com.google.j2objc` | `j2objc-annotations` | 3.0.0 | Apache-2.0 |
| `com.materialkolor` | `material-color-utilities`, `material-kolor` | 5.0.1 | MIT |
| `com.squareup.okhttp3` | `okhttp`, `okhttp-coroutines` | 5.5.1 | Apache-2.0 |
| `com.squareup.okio` | `okio` | 3.18.2 | Apache-2.0 |
| `com.squareup.retrofit2` | `converter-kotlinx-serialization`, `converter-scalars`, `retrofit` | 3.0.0 | Apache-2.0 |
| `dev.drewhamilton.poko` | `poko-annotations` | 0.23.1 | Apache-2.0 |
| `dev.zacsweers.metro` | `runtime` | 1.6.1 | Apache-2.0 |
| `io.coil-kt.coil3` | 6 libraries | 3.7.0 | Apache-2.0 |
| `org.checkerframework` | `checker-qual` | 3.43.0 | MIT |
| `org.jetbrains` | `annotations` | 23.0.0 | Apache-2.0 |
| `org.jetbrains.androidx.lifecycle` | `lifecycle-common`, `lifecycle-runtime`, `lifecycle-runtime-compose` | 2.9.6 | Apache-2.0 |
| `org.jetbrains.androidx.savedstate` | `savedstate`, `savedstate-compose` | 1.3.6 | Apache-2.0 |
| `org.jetbrains.compose.animation` | `animation`, `animation-core` | 1.13.0 | Apache-2.0 |
| `org.jetbrains.compose.foundation` | `foundation`, `foundation-layout` | 1.13.0 | Apache-2.0 |
| `org.jetbrains.compose.material` | `material-ripple` | 1.12.0-beta01 | Apache-2.0 |
| `org.jetbrains.compose.material3` | `material3` | 1.12.0-alpha03 | Apache-2.0 |
| `org.jetbrains.compose.runtime` | `runtime`, `runtime-saveable` | 1.13.0 | Apache-2.0 |
| `org.jetbrains.compose.ui` | 6 libraries | 1.13.0 | Apache-2.0 |
| `org.jetbrains.kotlin` | `kotlin-bom`, `kotlin-stdlib` | 1.8.0, 2.5.0 | Apache-2.0 |
| `org.jetbrains.kotlinx` | 8 libraries | 0.28.0, 1.11.0, 1.13.0 | Apache-2.0 |
| `org.jitsi` | `jebml` | 2.4.4-6-gb310849 | LGPL-2.0 |
| `org.jspecify` | `jspecify` | 1.0.0 | Apache-2.0 |
| `org.slf4j` | `slf4j-api`, `slf4j-nop` | 2.0.20 | MIT |

`jebml` is under the LGPL: its package names version 2.0, and its source files name version 2.1 or later. Its source is at [github.com/Matroska-Org/jebml](https://github.com/Matroska-Org/jebml).
