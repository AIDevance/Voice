"""Prints what a Moonshine package hears in LibriSpeech utterances. Two versions of the engine are compared by it."""

import sys
from pathlib import Path

import sherpa_onnx
import soundfile as sf

package, count = Path(sys.argv[1]), int(sys.argv[2])
model = sherpa_onnx.OfflineRecognizer.from_moonshine_v2(
    encoder=str(package / "encoder_model.ort"),
    decoder=str(package / "decoder_model_merged.ort"),
    tokens=str(package / "tokens.txt"),
    num_threads=1,
)
print("sherpa-onnx", sherpa_onnx.__version__, file=sys.stderr)
files = sorted(Path("data/LibriSpeech/dev-clean").glob("*/*/*.flac"))
for f in files[:: max(1, len(files) // count)]:
    samples, rate = sf.read(f, dtype="float32")
    if len(samples) > 9 * rate:
        continue
    stream = model.create_stream()
    stream.accept_waveform(rate, samples)
    model.decode_stream(stream)
    print(f.stem, stream.result.text)
