#!/usr/bin/env bash
# Everything here is open data: LibriSpeech (CC BY 4.0), LibriVox and Project Gutenberg (public domain).
set -euo pipefail
mkdir -p data
cd data

get() { curl -fsSL --retry 4 --retry-delay 5 -A "alignment-benchmark" -o "$2" "$1"; }

asr=https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models
for name in sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27 sherpa-onnx-nemo-ctc-en-conformer-small; do
  get "$asr/$name.tar.bz2" model.tar.bz2
  tar xf model.tar.bz2
done
get https://github.com/k2-fsa/sherpa-onnx/releases/download/fa-models/english-mfa-v3.1.0.tar.bz2 model.tar.bz2
tar xf model.tar.bz2
rm model.tar.bz2

get https://www.openslr.org/resources/12/dev-clean.tar.gz dev-clean.tar.gz
tar xzf dev-clean.tar.gz
rm dev-clean.tar.gz

for n in 55 54 486 420 485 517 955; do
  get "https://www.gutenberg.org/cache/epub/$n/pg$n.txt" "pg$n.txt"
done

archive=https://archive.org/download
get "$archive/wonderfulwizardoz6_1705_librivox/wizardoz6_04_baum_64kb.mp3" wizardoz6_04_baum_64kb.mp3
get "$archive/marvelous_land_of_oz_librivox/marvelous_land_of_oz_04_baum_64kb.mp3" marvelous_land_of_oz_04_baum_64kb.mp3
get "$archive/ozma_of_oz_librivox/ozma_baum_05_64kb.mp3" ozma_baum_05_64kb.mp3
get "$archive/dorothy_wizard_oz_librivox/dorothywiz_06_baum_64kb.mp3" dorothywiz_06_baum_64kb.mp3
get "$archive/roadtooz_pc_librivox/roadtooz_05_baum_64kb.mp3" roadtooz_05_baum_64kb.mp3
get "$archive/emerald_city_librivox/emeraldcity_06_baum_64kb.mp3" emeraldcity_06_baum_64kb.mp3
get "$archive/patchwork_girl_oz_1006_librivox/patchworkoz_04_baum_64kb.mp3" patchworkoz_04_baum_64kb.mp3

ls -la
ls sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27 sherpa-onnx-nemo-ctc-en-conformer-small english-mfa-v3.1.0
