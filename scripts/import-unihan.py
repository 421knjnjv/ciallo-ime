"""Generate the in-app index from a Unicode 15.0 Unihan_Readings.txt.bz2."""
import bz2
from collections import defaultdict
from pathlib import Path
import sys
import unicodedata

entries = defaultdict(list)
with bz2.open(sys.argv[1], "rt", encoding="utf-8") as source:
    for line in source:
        fields = line.strip().split("\t")
        if len(fields) != 3 or fields[1] != "kMandarin":
            continue
        character = chr(int(fields[0][2:], 16))
        for reading in fields[2].split():
            decomposed = unicodedata.normalize("NFD", reading).replace("u\u0308", "v")
            pinyin = "".join(c for c in decomposed if not unicodedata.combining(c))
            if pinyin.isascii() and pinyin.isalpha():
                entries[pinyin].append(character)

output = Path("app/src/main/assets/mandarin.tsv")
with output.open("w", encoding="utf-8") as data:
    data.write("# Modified from Unicode 15.0 Unihan kMandarin. © 2022 Unicode, Inc.\n")
    data.write("# Tones removed, ü encoded as v, grouped by spelling. See unicode-license.txt.\n")
    for spelling, characters in sorted(entries.items()):
        data.write(f"{spelling}\t{''.join(dict.fromkeys(characters))}\n")
