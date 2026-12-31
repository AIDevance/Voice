"""Compares ways to tie a recording to the text of a book, on open data with known answers. See README.md."""

import argparse
import json
import random
import re
import resource
import subprocess
import time
from pathlib import Path

import numpy as np
import sherpa_onnx
import soundfile as sf

from align import RATE, Book, Sentence, Word, cut, find, follow, islands, level, normalize

DATA = Path("data")


class Moonshine:
    """The English model of AIDevance Recorder. It writes words, but not when they were said."""

    name = "moonshine-tiny"
    longest = 9.0

    def __init__(self, threads):
        d = DATA / "sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27"
        self.model = sherpa_onnx.OfflineRecognizer.from_moonshine_v2(
            encoder=str(d / "encoder_model.ort"),
            decoder=str(d / "decoder_model_merged.ort"),
            tokens=str(d / "tokens.txt"),
            num_threads=threads,
        )

    def words(self, sound, start, piece):
        stream = self.model.create_stream()
        stream.accept_waveform(RATE, sound)
        self.model.decode_stream(stream)
        texts = normalize(stream.result.text)
        # The best guess without times: the words are spread evenly over the piece.
        each = len(sound) / RATE / max(1, len(texts))
        return [Word(t, start + k * each, start + (k + 1) * each, piece) for k, t in enumerate(texts)]


class Ctc(Moonshine):
    """A CTC model gives a time with every token, so no second model is needed."""

    longest = 20.0

    def __init__(self, threads, name, folder):
        self.name = name
        d = DATA / folder
        model = next(p for p in (d / "model.int8.onnx", d / "model.onnx") if p.exists())
        self.model = sherpa_onnx.OfflineRecognizer.from_nemo_ctc(
            model=str(model), tokens=str(d / "tokens.txt"), num_threads=threads
        )

    def words(self, sound, start, piece):
        stream = self.model.create_stream()
        stream.accept_waveform(RATE, sound)
        self.model.decode_stream(stream)
        out, text, begin, last = [], "", 0.0, 0.0
        for token, at in list(zip(stream.result.tokens, stream.result.timestamps)) + [(" ", None)]:
            if token[:1] in (" ", "\u2581") and text:
                for w in normalize(text):
                    out.append(Word(w, start + begin, start + last + 0.08, piece))
                text = ""
            if at is None:
                break
            token = token.strip(" \u2581")
            if token:
                if not text:
                    begin = at
                text, last = text + token, at
        return out


class Refiner:
    """The forced aligner of sherpa-onnx 2: the times of the words of a known text."""

    def __init__(self):
        d = DATA / "english-mfa-v3.1.0"
        config = sherpa_onnx.ForcedAlignerConfig()
        config.model_dir = str(d)
        config.lexicon = str(d / "lexicon.txt")
        self.model = sherpa_onnx.ForcedAligner(config)
        self.failed = 0

    def times(self, sound, words):
        stream = self.model.create_stream()
        stream.accept_waveform(RATE, sound)
        try:
            result = self.model.compute(stream, " ".join(words))
        except RuntimeError:
            self.failed += 1
            return None
        if len(result.tiers) < 2:
            self.failed += 1
            return None
        found = [(x.start, x.end) for x in result.tiers[1].intervals if x.text]
        if len(found) != len(words):
            self.failed += 1
            return None
        return found


def recognize(model, sound):
    pieces = cut(sound, model.longest)
    words = []
    began = time.perf_counter()
    for k, (a, b) in enumerate(pieces):
        words += model.words(sound[a:b], a / RATE, k)
    return pieces, words, time.perf_counter() - began


def place_words(book, words, pairs):
    """A time for each matched word of the book."""
    return {b: (words[a].start, words[a].end) for a, b in pairs}


def refine(book, sound, pieces, words, pairs, refiner):
    """Runs the forced aligner over every piece with the words of the book that belong to it."""
    spans = {}
    for a, b in pairs:
        k = words[a].piece
        lo, hi = spans.get(k, (b, b))
        spans[k] = (min(lo, b), max(hi, b))
    keys = sorted(spans)
    out = {}
    for n, k in enumerate(keys):
        lo, hi = spans[k]
        # Words between two pieces that the recognizer missed go to the nearer side.
        if n and 0 < lo - spans[keys[n - 1]][1] - 1 <= 6 and keys[n - 1] == k - 1:
            lo = spans[keys[n - 1]][1] + 1
        if hi - lo > 90:
            continue
        a, b = pieces[k]
        found = refiner.times(sound[a:b], book.words[lo : hi + 1])
        if found:
            for w, (s, e) in zip(range(lo, hi + 1), found):
                out[w] = (a / RATE + s, a / RATE + e)
    return out


def sentences_with_times(book, times, matched):
    """(sentence index, start, end) of the sentences that can be trusted; the others stay without a time."""
    out = []
    for k in sorted({book.sentence_of(w) for w in times}):
        s = book.sentences[k]
        have = [w for w in range(s.first, s.last) if w in times]
        sure = sum(w in matched for w in range(s.first, s.last))
        if sure < 0.5 * (s.last - s.first):
            continue
        first, last = have[0], have[-1]
        pace = (times[last][1] - times[first][0]) / max(1, last - first + 1)
        start = times[first][0] - (first - s.first) * pace
        end = times[last][1] + (s.last - 1 - last) * pace
        out.append((k, max(0.0, start), end))
    return out


def shown(found, ends_at):
    """What the screen would show, by tenths of a second: a sentence stays until the next one, at most 3 s after its end."""
    screen = np.full(int(ends_at * 10) + 1, -1)
    found = sorted(found, key=lambda x: x[1])
    for n, (k, start, end) in enumerate(found):
        until = min(found[n + 1][1] if n + 1 < len(found) else end + 3, end + 3)
        screen[int(start * 10) : int(max(until, start + 0.1) * 10)] = k
    return screen


def judge(truth, found, seconds):
    """truth: (sentence index or -1 for sound that is not in the book, start, end)."""
    found_by = {k: (s, e) for k, s, e in found}
    real = [t for t in truth if t[0] >= 0]
    errors = [found_by[k][0] - s if k in found_by else None for k, s, _ in real]
    near = lambda limit: sum(e is not None and abs(e) <= limit for e in errors) / len(real)
    known = np.array([abs(e) for e in errors if e is not None])
    screen = shown(found, seconds)
    right = wrong = blank = 0
    outside = outside_wrong = 0
    for k, s, e in truth:
        for tick in range(int(s * 10) + 1, int(e * 10)):
            if k < 0:
                outside += 1
                outside_wrong += screen[tick] >= 0
            elif screen[tick] == k:
                right += 1
            elif screen[tick] < 0:
                blank += 1
            else:
                wrong += 1
    total = max(1, right + wrong + blank)
    alien = sum(k not in {t[0] for t in real} for k, _, _ in found)
    return {
        "sentences": len(real),
        "given a time": round(sum(e is not None for e in errors) / len(real), 4),
        "start within 0.3 s": round(near(0.3), 4),
        "start within 0.5 s": round(near(0.5), 4),
        "start within 1 s": round(near(1.0), 4),
        "median error, s": round(float(np.median(known)), 3) if len(known) else None,
        "95% error, s": round(float(np.percentile(known, 95)), 3) if len(known) else None,
        "screen right": round(right / total, 4),
        "screen wrong": round(wrong / total, 4),
        "screen blank": round(blank / total, 4),
        "text shown over sound that is not in the book": round(outside_wrong / outside, 4) if outside else None,
        "sentences placed that were not read": alien,
    }


def librispeech(chapters, seed=7):
    """Recordings joined from LibriSpeech dev-clean utterances: the start and end of each are known exactly."""
    rng = random.Random(seed)
    root = DATA / "LibriSpeech" / "dev-clean"
    files = sorted(root.glob("*/*/*.trans.txt"))
    texts = {}
    for f in files:
        rows = [line.split(" ", 1) for line in f.read_text().splitlines()]
        texts[f] = [(f.parent / f"{name}.flac", text.capitalize() + ".") for name, text in rows]
    chosen = sorted(files, key=lambda f: -len(texts[f]))[:chapters]
    sentences, position = [], {}
    dropped, invented = set(), 0
    order = files[:]
    rng.shuffle(order)
    for work, f in enumerate(order):
        for n, (sound, text) in enumerate(texts[f]):
            roll = rng.random()
            if f in chosen and roll < 0.03:
                dropped.add(sound)  # read aloud, but absent from the book
                continue
            position[sound] = len(sentences)
            sentences.append(Sentence(text, work))
            if f in chosen and roll > 0.97:
                extra = rng.choice(texts[rng.choice(files)])[1]
                sentences.append(Sentence(extra, work))  # in the book, but not read aloud
                invented += 1
    recordings = []
    for f in chosen:
        parts, truth, at = [], [], 0.0
        for sound, _ in texts[f]:
            samples, rate = sf.read(sound, dtype="float32")
            assert rate == RATE
            n = len(samples) // 160
            energy = np.array([level(samples[i * 160 : (i + 1) * 160]) for i in range(n)])
            voiced = np.flatnonzero(energy > np.max(energy) - 35)
            truth.append((position.get(sound, -1), at + voiced[0] / 100, at + (voiced[-1] + 1) / 100))
            parts.append(samples)
            at += len(samples) / RATE
        recordings.append((f.parent.name, np.concatenate(parts), truth))
    return Book(sentences), recordings, len(dropped), invented


# In the order of the story, as a one-volume edition has them.
OZ = {
    "The Wonderful Wizard of Oz": (55, "wonderfulwizardoz6_1705_librivox", "wizardoz6_04_baum_64kb.mp3", "The Road Through the Forest"),
    "The Marvelous Land of Oz": (54, "marvelous_land_of_oz_librivox", "marvelous_land_of_oz_04_baum_64kb.mp3", "Tip Makes an Experiment in Magic"),
    "Ozma of Oz": (486, "ozma_of_oz_librivox", "ozma_baum_05_64kb.mp3", "Dorothy Opens the Dinner Pail"),
    "Dorothy and the Wizard in Oz": (420, "dorothy_wizard_oz_librivox", "dorothywiz_06_baum_64kb.mp3", "The Mangaboos Prove Dangerous"),
    "The Road to Oz": (485, "roadtooz_pc_librivox", "roadtooz_05_baum_64kb.mp3", "The Rainbow's Daughter"),
    "The Emerald City of Oz": (517, "emerald_city_librivox", "emeraldcity_06_baum_64kb.mp3", None),
    "The Patchwork Girl of Oz": (955, "patchwork_girl_oz_1006_librivox", "patchworkoz_04_baum_64kb.mp3", "The Glass Cat"),
}


def split_sentences(text):
    text = re.sub(r"\[Illustration[^\]]*\]", " ", text)
    out = []
    for block in re.split(r"\n\s*\n", text):
        block = " ".join(block.split())
        if block:
            out += [s for s in re.split(r"(?<=[.!?])[\"\u201d\u2019']?\s+(?=[\"\u201c\u2018']?[A-Z])", block) if s]
    return out


def oz():
    sentences = []
    for work, (title, (number, *_)) in enumerate(OZ.items()):
        text = (DATA / f"pg{number}.txt").read_text(encoding="utf-8-sig")
        text = re.split(r"\*\*\* ?START OF[^\n]*\n", text)[1]
        text = re.split(r"\*\*\* ?END OF", text)[0]
        sentences += [Sentence(s, work) for s in split_sentences(text) if normalize(s)]
    return Book(sentences)


def decode(path):
    raw = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", str(path), "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"],
        check=True,
        capture_output=True,
    ).stdout
    return np.frombuffer(raw, np.float32)


def peak():
    return round(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss / 1024)


def timing(models, refiner, chapters):
    book, recordings, dropped, invented = librispeech(chapters)
    hours = sum(len(s) for _, s, _ in recordings) / RATE / 3600
    print(f"LibriSpeech: {len(recordings)} recordings, {hours:.2f} h; the book has {len(book.words)} words; "
          f"{dropped} utterances taken out of the book, {invented} added to it", flush=True)
    result = {"recordings": len(recordings), "hours": round(hours, 3), "book words": len(book.words),
              "taken out of the book": dropped, "added to the book": invented, "ways": {}}
    for model in models:
        plain, fine = [], []
        cost = {"recognition": 0.0, "text": 0.0, "forced alignment": 0.0}
        offset = 0.0
        truth_all, plain_all, fine_all = [], [], []
        searches = 0
        for _, sound, truth in recordings:
            pieces, words, spent = recognize(model, sound)
            cost["recognition"] += spent
            began = time.perf_counter()
            pairs, looked = follow(book, words)
            pairs = islands(pairs)
            searches += looked
            matched = {b for _, b in pairs}
            plain = sentences_with_times(book, place_words(book, words, pairs), matched)
            cost["text"] += time.perf_counter() - began
            began = time.perf_counter()
            times = refine(book, sound, pieces, words, pairs, refiner)
            fine = sentences_with_times(book, {**place_words(book, words, pairs), **times}, matched)
            cost["forced alignment"] += time.perf_counter() - began
            # One long time line, so the measures count seconds and not recordings.
            truth_all += [(k, s + offset, e + offset) for k, s, e in truth]
            plain_all += [(k, s + offset, e + offset) for k, s, e in plain]
            fine_all += [(k, s + offset, e + offset) for k, s, e in fine]
            offset += len(sound) / RATE + 5
        audio = hours * 3600
        ratio = {k: round(v / audio, 4) for k, v in cost.items()}
        for title, found in ((model.name, plain_all), (model.name + " + forced aligner", fine_all)):
            result["ways"][title] = {**judge(truth_all, found, offset), "searches of the whole book": searches,
                                     "time per second of sound": ratio, "peak memory so far, MB": peak()}
            print(title, json.dumps(result["ways"][title], indent=1), flush=True)
        print("forced aligner failed on", refiner.failed, "pieces", flush=True)
        refiner.failed = 0
    return result


def collection(models):
    """Seven books in one text, seven separate recordings in another order. Which work and chapter is it?"""
    book = oz()
    titles = list(OZ)
    print(f"Oz: {len(book.sentences)} sentences, {len(book.words)} words", flush=True)
    result = {"words": len(book.words), "ways": {}}
    for model in models:
        rows = []
        for title in [titles[k] for k in (1, 3, 4, 5, 2, 0, 6)]:
            _, _, name, _ = OZ[title]
            sound = decode(DATA / name)
            pieces, words, _ = recognize(model, sound)
            row = {"work": title, "minutes": round(len(sound) / RATE / 60, 1), "short pieces": {}}
            for seconds in (15, 30, 60):
                hits = tries = wrong = 0
                for start in range(0, int(len(sound) / RATE) - seconds, 30):
                    probe = [w for w in words if start <= w.start < start + seconds]
                    where = find(book, probe) if len(probe) > 8 else None
                    tries += 1
                    if where and where[1] >= 0.06 and where[2] >= 2:
                        at = min(max(where[0] + 20, 0), len(book.words) - 1)
                        good = titles[book.sentences[book.sentence_of(at)].work] == title
                        hits += good
                        wrong += not good
                row["short pieces"][f"{seconds} s"] = {"tries": tries, "right work": hits, "wrong work": wrong}
            pairs, searches = follow(book, words)
            pairs = islands(pairs)
            works = [book.sentences[book.sentence_of(b)].work for _, b in pairs]
            row["matched words in the right work"] = round(sum(titles[w] == title for w in works) / max(1, len(works)), 4)
            first, last = min(b for _, b in pairs), max(b for _, b in pairs)
            inner = range(book.sentence_of(first), book.sentence_of(last) + 1)
            matched = {b for _, b in pairs}
            sure = sum(sum(w in matched for w in range(book.sentences[k].first, book.sentences[k].last))
                       >= 0.5 * (book.sentences[k].last - book.sentences[k].first) for k in inner)
            row["sentences of the chapter"] = len(inner)
            row["of them tied"] = round(sure / len(inner), 4)
            row["searches of the whole book"] = searches
            row["starts with"] = book.sentences[inner[0]].text[:60]
            rows.append(row)
            print(model.name, json.dumps(row, indent=1), flush=True)
        result["ways"][model.name] = rows
    return result


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--chapters", type=int, default=12)
    p.add_argument("--threads", type=int, default=1)
    a = p.parse_args()
    models = [
        Moonshine(a.threads),
        Ctc(a.threads, "conformer-ctc-small", "sherpa-onnx-nemo-ctc-en-conformer-small"),
    ]
    refiner = Refiner()
    result = {
        "sherpa-onnx": sherpa_onnx.__version__,
        "threads": a.threads,
        "timing": timing(models, refiner, a.chapters),
        "collection": collection(models),
    }
    Path("result.json").write_text(json.dumps(result, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
