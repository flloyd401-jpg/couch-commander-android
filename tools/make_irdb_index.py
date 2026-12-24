#!/usr/bin/env python3
"""Generate assets/irdb-index.tsv.gz from assets/irdb.json.gz.

The app must never parse the whole 61 MB database at startup
(v7.48 fresh-install OOM). This index lets it search
type/brand/model from ~316 KB and seek-read a single remote's
JSON only when the test wizard needs it. Regenerate whenever
irdb.json.gz changes; offsets are into the uncompressed JSON.
"""
import gzip
import json
import os

ROOT = os.path.join(os.path.dirname(__file__), "..")
SRC = os.path.join(ROOT, "assets", "irdb.json.gz")
DST = os.path.join(ROOT, "assets", "irdb-index.tsv.gz")


def main():
    raw = gzip.open(SRC, "rb").read()
    i = raw.index(b'"remotes":[') + len(b'"remotes":[')
    entries = []
    n = len(raw)
    while i < n:
        while i < n and raw[i:i + 1] in b" \t\r\n,":
            i += 1
        if i >= n or raw[i:i + 1] == b"]":
            break
        assert raw[i:i + 1] == b"{", (i, raw[i:i + 20])
        start, depth, in_str, esc = i, 0, False, False
        while i < n:
            c = raw[i]
            if in_str:
                if esc:
                    esc = False
                elif c == 92:
                    esc = True
                elif c == 34:
                    in_str = False
            elif c == 34:
                in_str = True
            elif c == 123:
                depth += 1
            elif c == 125:
                depth -= 1
                if depth == 0:
                    i += 1
                    break
            i += 1
        obj = json.loads(raw[start:i])
        clean = lambda s: str(s or "").replace("\t", " ").replace("\n", " ")
        entries.append((clean(obj.get("type")), clean(obj.get("brand")),
                        clean(obj.get("model")),
                        len(obj.get("buttons") or {}), start, i - start))
    with gzip.open(DST, "wt", encoding="utf-8", newline="\n") as f:
        f.write("CCIRDB1\t%d\t%d\n" % (len(entries), len(raw)))
        for e in entries:
            f.write("\t".join([e[0], e[1], e[2], str(e[3]),
                               str(e[4]), str(e[5])]) + "\n")
    print("remotes=%d buttons=%d raw=%d index=%d" % (
        len(entries), sum(e[3] for e in entries), len(raw),
        os.path.getsize(DST)))


if __name__ == "__main__":
    main()
