"""Finds the place of a recording in a book and gives each sentence a time.

The same steps are meant for the app:
1. cut the sound at pauses, 2. recognize rough words, 3. find the place in the whole book by word n-grams,
4. align the words with a small window of the book, 5. optionally refine with a forced aligner.
"""

import re
from bisect import bisect_right
from collections import Counter, defaultdict
from dataclasses import dataclass, field

import numpy as np

RATE = 16000
STEP = RATE * 30 // 1000

ONES = (
    "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen "
    "seventeen eighteen nineteen"
).split()
TENS = "_ _ twenty thirty forty fifty sixty seventy eighty ninety".split()
SHORT = {"mr": "mister", "mrs": "missus", "dr": "doctor", "st": "saint"}


def number_words(n):
    if n < 20:
        return [ONES[n]]
    if n < 100:
        return [TENS[n // 10]] + ([ONES[n % 10]] if n % 10 else [])
    if n < 1000:
        return [ONES[n // 100], "hundred"] + (number_words(n % 100) if n % 100 else [])
    if n < 1_000_000:
        return number_words(n // 1000) + ["thousand"] + (number_words(n % 1000) if n % 1000 else [])
    return [str(n)]


def normalize(text):
    """The words of a text the way they are spoken. The original text is kept apart."""
    out = []
    text = text.lower().replace("\u2019", "'").replace("\u2018", "'")
    for raw in re.findall(r"[a-z']+|\d+", text):
        word = raw.replace("'", "")
        if not word:
            continue
        if word.isdigit():
            out += number_words(int(word))
        else:
            out.append(SHORT.get(word, word))
    return out


@dataclass
class Sentence:
    text: str
    work: int
    first: int = 0  # index of its first word in Book.words
    last: int = 0  # one past its last word


@dataclass
class Book:
    sentences: list
    words: list = field(default_factory=list)
    starts: list = field(default_factory=list)
    grams: dict = field(default_factory=dict)

    N = 4

    def __post_init__(self):
        for sentence in self.sentences:
            sentence.first = len(self.words)
            self.words += normalize(sentence.text)
            sentence.last = len(self.words)
            self.starts.append(sentence.first)
        index = defaultdict(list)
        for i in range(len(self.words) - self.N + 1):
            index[tuple(self.words[i : i + self.N])].append(i)
        self.grams = index

    def sentence_of(self, word):
        return bisect_right(self.starts, word) - 1


@dataclass
class Word:
    text: str
    start: float  # seconds; of the whole piece when the model gives no times
    end: float
    piece: int


def find(book, words):
    """Where the words are in the whole book: (word index, share of votes, lead over the second place)."""
    votes = Counter()
    n = book.N
    bucket = 40
    for i in range(len(words) - n + 1):
        places = book.grams.get(tuple(w.text for w in words[i : i + n]), ())
        # A phrase that is all over the book says little about the place.
        if 0 < len(places) <= 20:
            for place in places:
                votes[(place - i) // bucket] += 1 / len(places)
    if not votes:
        return None
    joined = {b: votes[b] + votes.get(b + 1, 0) + votes.get(b - 1, 0) for b in votes}
    best = max(joined, key=joined.get)
    second = max((v for b, v in joined.items() if abs(b - best) > 10), default=0)
    share = joined[best] / max(1, len(words) - n + 1)
    return best * bucket, share, joined[best] / (second + 0.5)


def close(a, b):
    """How alike two words are, in percent."""
    if a == b:
        return 100
    if len(a) < 4 or len(b) < 4 or abs(len(a) - len(b)) > 2:
        return 0
    pairs = Counter(zip(a, a[1:])) & Counter(zip(b, b[1:]))
    return 200 * sum(pairs.values()) // (len(a) + len(b) - 2)


def match(book, words, lo, hi):
    """Global alignment of the words with book.words[lo:hi]; the ends of the window are free.

    Gives pairs (index in words, index in the book). The scores are whole numbers: with fractions, rounding decides
    between two places of the same score.
    """
    lo, hi = max(0, lo), min(len(book.words), hi)
    window = book.words[lo:hi]
    n, m = len(words), len(window)
    if not n or not m:
        return []
    vocabulary = {}
    for j, w in enumerate(window):
        vocabulary.setdefault(w, []).append(j)
    score = np.zeros(m + 1, np.int32)
    back = np.zeros((n + 1, m + 1), np.int8)
    ramp = np.arange(m + 1, dtype=np.int32) * 60
    cache = {}
    for i in range(1, n + 1):
        text = words[i - 1].text
        if text not in cache:
            row = np.full(m, -100, np.int32)
            for w, places in vocabulary.items():
                likeness = close(text, w)
                if likeness >= 60:
                    row[places] = 2 * likeness
            cache[text] = row
        diagonal = score[:-1] + cache[text]
        up = score - 60
        new = up.copy()
        new[1:] = np.maximum(new[1:], diagonal)
        step = np.where(new[1:] == diagonal, 1, 2).astype(np.int8)
        # Skipping book words: a running maximum instead of a loop over the window.
        run = np.maximum.accumulate(new + ramp) - ramp
        back[i, 1:] = np.where(run[1:] > new[1:], 3, step)
        back[i, 0] = 2
        score = run
    j = int(np.argmax(score))
    i, pairs = n, []
    while i > 0 and j > 0:
        move = back[i, j]
        if move == 1:
            if cache[words[i - 1].text][j - 1] > 0:
                pairs.append((i - 1, lo + j - 1))
            i, j = i - 1, j - 1
        elif move == 2:
            i -= 1
        else:
            j -= 1
    return pairs[::-1]


def follow(book, words, block=150):
    """Pairs for a whole recording. A bad block is searched again in the whole book, so an error never adds up."""
    pairs, searches, place = [], 0, None
    i = 0
    while i < len(words):
        part = words[i : i + block]
        found = []
        if place is not None:
            found = match(book, part, place - 60, place + 2 * block + 120)
        if len(found) < 0.45 * len(part):
            searches += 1
            probe = words[i : i + max(block, 200)]
            where = find(book, probe)
            if where and where[1] >= 0.06 and where[2] >= 2:
                other = match(book, part, where[0] - 80, where[0] + 2 * block + 160)
                if len(other) > len(found):
                    found = other
        if len(found) >= 0.3 * len(part):
            pairs += [(i + a, b) for a, b in found]
            place = found[-1][1] + 1
            # The rest of the block can belong to another place, so it is searched again.
            i += found[-1][0] + 1
        else:
            place = None
            i += block
    return pairs, searches


def islands(pairs, least=3, gap=6):
    """Drops single matches far from any other: a common word is not a proof of a place."""
    out, run = [], []
    for p in pairs:
        if run and (p[0] - run[-1][0] > gap or not 0 < p[1] - run[-1][1] <= gap):
            if len(run) >= least:
                out += run
            run = []
        run.append(p)
    return out + (run if len(run) >= least else [])


def level(sound):
    return 10 * np.log10(np.mean(np.square(sound, dtype=np.float64)) + 1e-12)


def levels_of(sound):
    """The loudness of each 30 ms, in decibels."""
    n = len(sound) // STEP
    return 10 * np.log10(np.mean(np.square(sound[: n * STEP].reshape(n, STEP), dtype=np.float64), axis=1) + 1e-12)


def spread(sound, texts):
    """A time for each word of a piece when the model gives none: by letters, over the loud places only."""
    levels = levels_of(sound)
    if not texts or not len(levels):
        return []
    floor, top = np.percentile(levels, 5), np.max(levels)
    spoken = np.concatenate([[0], np.cumsum(levels >= floor + 0.3 * (top - floor))])
    letters = np.concatenate([[0], np.cumsum([len(t) + 1 for t in texts])]) / sum(len(t) + 1 for t in texts)
    goal = letters * spoken[-1]
    starts = np.searchsorted(spoken, goal[:-1] + 1e-6, "right") - 1
    ends = np.searchsorted(spoken, goal[1:] - 1e-6, "left")
    return [(float(a) * STEP / RATE, float(b) * STEP / RATE) for a, b in zip(starts, ends)]


def cut(sound, longest=9.0, pause=0.45, least=1.0):
    """Pieces (start, end) in samples. Cut at pauses; a long speech at its quietest place, as AIDevance Recorder does."""
    n = len(sound) // STEP
    levels = levels_of(sound)
    floor, loud = np.percentile(levels, [10, 95])
    quiet = levels < max(min(floor + 8, loud - 3), -58)
    most, few = int(longest * 1000 / 30), int(least * 1000 / 30)
    hold = int(pause * 1000 / 30)
    out, start, silence = [], 0, 0
    for i in range(n):
        silence = silence + 1 if quiet[i] else 0
        length = i + 1 - start
        if silence >= hold and length >= few:
            end = i + 1 - silence // 2
            out.append((start, end))
            start = end
        elif length >= most:
            back = max(start + few, i + 1 - most // 2)
            end = back + int(np.argmin(np.convolve(levels[back : i + 1], np.ones(3) / 3, "same")))
            out.append((start, end))
            start = end
    if n > start:
        out.append((start, n))
    return [(a * STEP, b * STEP) for a, b in out if np.any(~quiet[a:b])]
