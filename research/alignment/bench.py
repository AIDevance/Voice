"""Compares ways to tie a recording to the text of a book, on open data with known answers. See README.md."""

import argparse
import json
import random
import re
import resource
import subprocess
import sys
import time
from bisect import bisect_left
from pathlib import Path

import numpy as np
import sherpa_onnx
import soundfile as sf

from align import RATE, Book, Sentence, Word, cut, find, follow, islands, level, normalize, spread

DATA = Path("data")
EXPORT = Path("export")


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
        return [Word(t, start + a, start + b, piece) for t, (a, b) in zip(texts, spread(sound, texts))]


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


def strays(words, pairs, least=3):
    """Where the reader says words that are not in the book: the start of each run of them."""
    matched = {a for a, _ in pairs}
    out, run = [], 0
    for i, w in enumerate(words):
        run = 0 if i in matched else run + 1
        if run == least:
            out.append(words[i - least + 1].start)
    return out


def shown(found, stray, ends_at):
    """What the screen would show, by tenths of a second.

    A sentence stays until the next one, until words that are not in the book, or 3 s after its end.
    """
    screen = np.full(int(ends_at * 10) + 1, -1)
    found = sorted(found, key=lambda x: x[1])
    stray = sorted(stray)
    for n, (k, start, end) in enumerate(found):
        until = min(found[n + 1][1] if n + 1 < len(found) else end + 3, end + 3)
        after = bisect_left(stray, end - 0.5)
        if after < len(stray):
            until = min(until, stray[after])
        screen[int(start * 10) : int(max(until, start + 0.1) * 10)] = k
    return screen


def judge(truth, found, stray, seconds):
    """truth: (sentence index or -1 for sound that is not in the book, start, end)."""
    found_by = {k: (s, e) for k, s, e in found}
    real = [t for t in truth if t[0] >= 0]
    errors = [found_by[k][0] - s if k in found_by else None for k, s, _ in real]
    near = lambda limit: sum(e is not None and abs(e) <= limit for e in errors) / len(real)
    signed = np.array([e for e in errors if e is not None])
    known = np.abs(signed)
    screen = shown(found, stray, seconds)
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
        "error with its sign, 5% 25% 50% 75% 95%, s": [round(float(x), 2) for x in np.percentile(signed, [5, 25, 50, 75, 95])],
        "screen right": round(right / total, 4),
        "screen wrong": round(wrong / total, 4),
        "screen blank": round(blank / total, 4),
        "text shown over sound that is not in the book": round(outside_wrong / outside, 4) if outside else None,
        "sentences placed that were not read": alien,
    }


def speech_bounds(samples):
    """Start and end of the speech in an utterance, in seconds, by two rules.

    The first rule took everything above the loudest place minus 35 dB. In a recording with a loud background that is
    the whole file with its silence. The second rule also measures the background.
    """
    n = len(samples) // 160
    energy = np.array([level(samples[i * 160 : (i + 1) * 160]) for i in range(n)])
    top = np.max(energy)
    first = np.flatnonzero(energy > top - 35)
    floor = np.percentile(energy, 5)
    loud = energy > max(top - 35, floor + 0.3 * (top - floor))
    steady = np.flatnonzero(np.convolve(loud, np.ones(5), "valid") >= 5)
    return (first[0] / 100, (first[-1] + 1) / 100), (steady[0] / 100, (steady[-1] + 5) / 100)


def librispeech(chapters, seed=7):
    """Recordings joined from LibriSpeech dev-clean utterances: the start and end of each are known."""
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
        parts, truth, older, at = [], [], [], 0.0
        for sound, _ in texts[f]:
            samples, rate = sf.read(sound, dtype="float32")
            assert rate == RATE
            first, second = speech_bounds(samples)
            older.append((position.get(sound, -1), at + first[0], at + first[1]))
            truth.append((position.get(sound, -1), at + second[0], at + second[1]))
            parts.append(samples)
            at += len(samples) / RATE
        recordings.append((np.concatenate(parts), truth, older))
    return Book(sentences), recordings, len(dropped), invented


# In the order of the story, as a one-volume edition has them: text, recording of one chapter, its heading and the next one.
OZ = {
    "The Wonderful Wizard of Oz": (55, "wizardoz6_04_baum_64kb.mp3", "Chapter IV The Road Through the Forest", "Chapter V"),
    "The Marvelous Land of Oz": (54, "marvelous_land_of_oz_04_baum_64kb.mp3", "Tip Makes an Experiment in Magic", "The Awakening of the Saw-horse"),
    "Ozma of Oz": (486, "ozma_baum_05_64kb.mp3", "5. Dorothy Opens the Dinner Pail", "6. "),
    "Dorothy and the Wizard in Oz": (420, "dorothywiz_06_baum_64kb.mp3", "6. The Mangaboos Prove Dangerous", "7. "),
    "The Road to Oz": (485, "roadtooz_05_baum_64kb.mp3", "5. The Rainbow's Daughter", "6. "),
    "The Emerald City of Oz": (517, "emeraldcity_06_baum_64kb.mp3", "6. How Guph Visited the Whimsies", "7. "),
    "The Patchwork Girl of Oz": (955, "patchworkoz_04_baum_64kb.mp3", "The Glass Cat", "Chapter Five"),
}


def blocks(text):
    text = re.sub(r"\[Illustration[^\]]*\]", " ", text.replace("\r", ""))
    return [" ".join(b.split()) for b in re.split(r"\n\s*\n", text) if b.strip()]


def split_sentences(block):
    parts = re.split(r"(?<=[.!?])[\"\u201d\u2019']?\s+(?=[\"\u201c\u2018']?[A-Z])", block)
    return [p for p in parts if normalize(p)]


def oz():
    """The seven books in one, and the sentences of each chapter that was read."""
    sentences, read = [], {}
    for work, (title, (number, _, heading, following)) in enumerate(OZ.items()):
        text = (DATA / f"pg{number}.txt").read_text(encoding="utf-8-sig")
        text = re.split(r"\*\*\* ?START OF[^\n]*\n", text)[1]
        text = re.split(r"\*\*\* ?END OF", text)[0]
        text = blocks(text)
        # The table of contents has the same words, so the last block with this heading is the chapter.
        begin = max(i for i, b in enumerate(text) if b.lower() == heading.lower())
        end = next(i for i in range(begin + 1, len(text)) if text[i].lower().startswith(following.lower()) and len(text[i]) < 90)
        bounds = []
        for i, block in enumerate(text):
            if i in (begin, end):
                bounds.append(len(sentences))
            sentences += [Sentence(p, work) for p in split_sentences(block)]
        read[title] = range(*bounds)
    return Book(sentences), read


def decode(path):
    raw = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", str(path), "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"],
        check=True,
        capture_output=True,
    ).stdout
    return np.frombuffer(raw, np.float32)


def peak():
    return round(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss / 1024)


def other_edition(book, seed=3):
    """The same book with one word in twelve changed, left out or added."""
    rng = random.Random(seed)
    out = []
    for s in book.sentences:
        words = []
        for w in s.text.split():
            roll = rng.random()
            if roll < 0.03:
                continue
            words.append(rng.choice(book.words) if roll < 0.06 else w)
            if roll > 0.975:
                words.append(rng.choice(book.words))
        out.append(Sentence(" ".join(words) or s.text, s.work))
    return Book(out)


def with_repeats(book, seed=4):
    """One sentence in ten stands in the book twice more, each time in another place."""
    rng = random.Random(seed)
    extra = [s for s in book.sentences if rng.random() < 0.1] * 2
    rng.shuffle(extra)
    mixed = []
    for s in extra:
        mixed += [Sentence(s.text, -1), Sentence(" ".join(rng.choices(book.words, k=12)), -1)]
    return Book([Sentence(s.text, s.work) for s in book.sentences] + mixed)


def noisy(sound, seed=5):
    """Half a minute of chords, then the reading with a hiss 10 dB under the voice."""
    rng = np.random.default_rng(seed)
    t = np.arange(30 * RATE) / RATE
    chords = np.zeros(len(t), np.float32)
    for n in range(15):
        now = (t >= 2 * n) & (t < 2 * n + 2)
        for f in rng.choice([220, 262, 294, 330, 392, 440, 523, 659], 3, replace=False):
            for k in range(1, 5):
                chords[now] += np.sin(2 * np.pi * f * k * t[now]) / k * np.exp(-(t[now] - 2 * n))
    speech = np.sqrt(np.mean(np.square(sound)))
    hiss = rng.normal(0, speech / 10**0.5, len(sound)).astype(np.float32)
    return np.concatenate([chords / np.max(np.abs(chords)) * 0.3, sound + hiss]).astype(np.float32), 30.0


def run(book, recordings, heard, refiner, title, older=False):
    """All recordings on one long time line, so the measures count seconds and not recordings."""
    cost, offset, searches = {"text": 0.0, "forced alignment": 0.0}, 0.0, 0
    all_truth, all_older, all_strays, plain, fine = [], [], [], [], []
    move = lambda rows: [(k, s + offset, e + offset) for k, s, e in rows]
    for (sound, truth, first), (pieces, words) in zip(recordings, heard):
        began = time.perf_counter()
        pairs, looked = follow(book, words)
        pairs = islands(pairs)
        searches += looked
        matched = {b for _, b in pairs}
        rough = place_words(book, words, pairs)
        plain += move(sentences_with_times(book, rough, matched))
        cost["text"] += time.perf_counter() - began
        if refiner:
            began = time.perf_counter()
            times = refine(book, sound, pieces, words, pairs, refiner)
            fine += move(sentences_with_times(book, {**rough, **times}, matched))
            cost["forced alignment"] += time.perf_counter() - began
        all_strays += [x + offset for x in strays(words, pairs)]
        all_truth += move(truth)
        all_older += move(first)
        offset += len(sound) / RATE + 5
    audio = sum(len(sound) for sound, _, _ in recordings) / RATE
    out = {}
    for name, found in ((title, plain), (title + " + forced aligner", fine if refiner else None)):
        if found is None:
            continue
        out[name] = {
            **judge(all_truth, found, all_strays, offset),
            "searches of the whole book": searches,
            "time per second of sound": {k: round(v / audio, 4) for k, v in cost.items()},
        }
        if older:
            old = judge(all_older, found, all_strays, offset)
            out[name]["with the first rule for the known start"] = {
                k: old[k] for k in old if "start" in k or "error" in k or k == "screen right"
            }
        print(name, json.dumps(out[name], indent=1), flush=True)
    return out


def timing(models, refiner, chapters):
    book, recordings, dropped, invented = librispeech(chapters)
    audio = sum(len(r[0]) for r in recordings) / RATE
    print(f"LibriSpeech: {len(recordings)} recordings, {audio / 3600:.2f} h; the book has {len(book.words)} words; "
          f"{dropped} utterances taken out of the book, {invented} added to it", flush=True)
    result = {"recordings": len(recordings), "hours": round(audio / 3600, 3), "book words": len(book.words),
              "taken out of the book": dropped, "added to the book": invented, "ways": {}, "harder": {}}
    loud = []
    for sound, truth, older in recordings:
        changed, shift = noisy(sound)
        move = lambda rows: [(k, s + shift, e + shift) for k, s, e in rows]
        loud.append((changed, move(truth), move(older)))
    for model in models:
        heard, spent = [], 0.0
        for sound, _, _ in recordings:
            pieces, words, took = recognize(model, sound)
            heard.append((pieces, words))
            spent += took
        rows = run(book, recordings, heard, refiner, model.name, older=True)
        for row in rows.values():
            row["time per second of sound"]["recognition"] = round(spent / audio, 4)
        result["ways"].update(rows)
        harder = result["harder"]
        for case, other in (("other edition", other_edition(book)), ("repeated sentences", with_repeats(book))):
            harder.setdefault(case, {}).update(run(other, recordings, heard, None, f"{model.name}, {case}"))
        heard = [recognize(model, sound)[:2] for sound, _, _ in loud]
        harder.setdefault("music and hiss", {}).update(run(book, loud, heard, None, f"{model.name}, music and hiss"))
    print("forced aligner failed on", refiner.failed, "pieces", flush=True)
    result["pieces the forced aligner failed on"] = refiner.failed
    return result


def export(name, words, found):
    """What the Kotlin code of the app gets and what it must give, for the test of `:core:alignment`."""
    ms = lambda seconds: round(seconds * 1000)
    EXPORT.mkdir(exist_ok=True)
    (EXPORT / f"{name}.heard.tsv").write_text("".join(f"{w.text}\t{ms(w.start)}\t{ms(w.end)}\n" for w in words))
    (EXPORT / f"{name}.expected.tsv").write_text("".join(f"{k}\t{ms(s)}\t{ms(e)}\n" for k, s, e in found))


def collection(models, refiner):
    """Seven books in one text, seven separate recordings in another order. Which work and chapter is it?"""
    book, read = oz()
    titles = list(OZ)
    print(f"Oz: {len(book.sentences)} sentences, {len(book.words)} words", flush=True)
    EXPORT.mkdir(exist_ok=True)
    (EXPORT / "sentences.txt").write_text("".join(s.text + "\n" for s in book.sentences), encoding="utf-8")
    result = {"words": len(book.words), "ways": {}, "two ways compared": {}}
    starts = {}
    for model in models:
        rows = []
        for title in [titles[k] for k in (1, 3, 4, 5, 2, 0, 6)]:
            sound = decode(DATA / OZ[title][1])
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
                        # The place must be right, not only the work: near the chapter that is read.
                        k = book.sentence_of(at)
                        good = read[title].start - 5 <= k <= read[title].stop + 5
                        hits += good
                        wrong += not good
                row["short pieces"][f"{seconds} s"] = {"tries": tries, "right place": hits, "wrong place": wrong}
            pairs, searches = follow(book, words)
            pairs = islands(pairs)
            matched = {b for _, b in pairs}
            rough = place_words(book, words, pairs)
            export(f"{model.name}-{titles.index(title) + 1}", words, sentences_with_times(book, rough, matched))
            times = refine(book, sound, pieces, words, pairs, refiner) if model.name.startswith("moonshine") else {}
            found = sentences_with_times(book, {**rough, **times}, matched)
            placed = {k for k, _, _ in found}
            missed = [k for k in read[title] if k not in placed]
            row["sentences of the chapter"] = len(read[title])
            row["of them with a time"] = round(1 - len(missed) / len(read[title]), 4)
            row["sentences of other chapters with a time"] = len(placed - set(read[title]))
            row["searches of the whole book"] = searches
            row["missed"] = [book.sentences[k].text[:70] for k in missed][:12]
            rows.append(row)
            starts.setdefault(title, []).append({k: s for k, s, _ in found})
            print(model.name, json.dumps(row, indent=1, ensure_ascii=False), flush=True)
        result["ways"][model.name] = rows
    for title, (a, b, *_) in starts.items():
        both = np.abs([a[k] - b[k] for k in a if k in b])
        result["two ways compared"][title] = {
            "sentences": len(both),
            "median difference, s": round(float(np.median(both)), 3),
            "within 0.3 s": round(float(np.mean(both <= 0.3)), 4),
            "within 1 s": round(float(np.mean(both <= 1)), 4),
        }
    print(json.dumps(result["two ways compared"], indent=1), flush=True)
    return result


WAYS = {
    "moonshine": lambda threads: Moonshine(threads),
    "ctc": lambda threads: Ctc(threads, "conformer-ctc-small", "sherpa-onnx-nemo-ctc-en-conformer-small"),
}


def memory(way):
    """Peak memory of a process that does nothing but recognize five minutes in pieces."""
    sound = decode(DATA / OZ["Ozma of Oz"][1])[: 300 * RATE]
    before = peak()
    if way == "aligner":
        Refiner().times(sound[: 10 * RATE], ["the", "wind"])
    elif way != "nothing":
        recognize(WAYS[way](1), sound)
    print(json.dumps({"before the model": before, "peak": peak()}))


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--chapters", type=int, default=12)
    p.add_argument("--threads", type=int, default=1)
    p.add_argument("--memory")
    a = p.parse_args()
    if a.memory:
        return memory(a.memory)
    spent = {}
    for way in (*WAYS, "aligner"):
        out = subprocess.run([sys.executable, __file__, "--memory", way], check=True, capture_output=True, text=True).stdout
        spent[way] = json.loads(out.splitlines()[-1])
    print("memory, MB", spent, flush=True)
    models = [make(a.threads) for make in WAYS.values()]
    refiner = Refiner()
    result = {
        "sherpa-onnx": sherpa_onnx.__version__,
        "threads": a.threads,
        "memory of a separate process, MB": spent,
        "timing": timing(models, refiner, a.chapters),
        "collection": collection(models, refiner),
    }
    Path("result.json").write_text(json.dumps(result, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
