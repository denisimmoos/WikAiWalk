"""Lists copied code: 6 or more equal lines in a row, without blanks, imports, comments and lone brackets.

    dups.py              all pairs of files, the longest first
    dups.py A.kt B.kt    each block of one pair, with its lines. The end of a path is enough.
"""

import collections
import re
import sys
from pathlib import Path

WINDOW = 6
SKIP = ("//", "*", "/*", "import ", "package ", "@")
FILES = [p for module in ("app", "core") for p in sorted(Path(module, "src/main").rglob("*.kt"))]


def lines_of(path):
    found = []
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        text = re.sub(r"\s+", " ", line.strip())
        if re.search(r"\w", text) and not text.startswith(SKIP):
            found.append((number, text))
    return found


def windows(lines):
    for k in range(len(lines) - WINDOW + 1):
        yield k, tuple(text for _, text in lines[k:k + WINDOW])


def pair(first, second):
    a, b = (lines_of(next(p for p in FILES if p.as_posix().endswith(name))) for name in (first, second))
    starts = {}
    for k, key in windows(b):
        starts.setdefault(key, k)
    done = 0
    for k, key in windows(a):
        j = starts.get(key)
        if k < done or j is None:
            continue
        n = WINDOW
        while k + n < len(a) and j + n < len(b) and a[k + n][1] == b[j + n][1]:
            n += 1
        done = k + n
        print(f"{n} lines: {first}:{a[k][0]}-{a[done - 1][0]} {second}:{b[j][0]}-{b[j + n - 1][0]}")


def everything():
    index = collections.defaultdict(list)
    for path in FILES:
        lines = lines_of(path)
        for k, key in windows(lines):
            index[key].append((path.as_posix(), lines[k][0]))
    count, where = collections.Counter(), {}
    for places in index.values():
        if len(places) > 1:
            files = tuple(sorted({path for path, _ in places}))
            count[files] += 1
            where.setdefault(files, places)
    for files, n in count.most_common(40):
        print(n + WINDOW - 1, "lines", " | ".join(f"{path}:{line}" for path, line in where[files][:4]))


pair(*sys.argv[1:]) if len(sys.argv) == 3 else everything()
