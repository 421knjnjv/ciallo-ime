#!/usr/bin/env python3
"""Generate a compact next-word table from rime-essay and OpenCC t2s."""

import argparse
from collections import defaultdict
from pathlib import Path
import subprocess


def generate(essay: Path, opencc: Path, config: Path):
    entries = [
        (word, int(weight))
        for line in essay.read_text(encoding="utf-8").splitlines()
        for word, weight in [line.split("\t")]
        if 1 <= len(word) <= 8 and int(weight) >= 300
        and all("\u3400" <= character <= "\u9fff" for character in word)
    ]
    converted = subprocess.run(
        [str(opencc), "-c", str(config)],
        input="\n".join(word for word, _ in entries) + "\n",
        encoding="utf-8",
        capture_output=True,
        check=True,
    ).stdout.splitlines()
    weights = {}
    for word, (_, weight) in zip(converted, entries, strict=True):
        weights[word] = max(weights.get(word, 0), weight)

    pairs = defaultdict(list)
    for phrase, weight in weights.items():
        if weight < 1_000:
            continue
        for cut in range(1, len(phrase)):
            previous, following = phrase[:cut], phrase[cut:]
            if previous in weights and following in weights:
                pairs[previous].append((weight, following))

    for previous in sorted(pairs, key=lambda word: (-weights[word], word))[:3_000]:
        for _, following in sorted(pairs[previous], key=lambda pair: (-pair[0], pair[1]))[:5]:
            yield f"{previous}\t{following}\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("essay", "opencc", "config", "output"):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()
    rows = generate(args.essay, args.opencc, args.config)
    args.output.write_text("".join(rows), encoding="utf-8")


if __name__ == "__main__":
    main()
