#!/usr/bin/env python3
"""v7.28: reorder Smart Tech / Hauser tries + carrier variants.

Tester (Honor 400 Pro, Hauser 32 LE 650US) still got no response from
Hauser or Smart Tech sets after the v7.27 built-in-blaster fix, so the
walk order now leads with the most specific Express Luck sets and
interleaves protocol families, then carrier variants of the top sets:

  1 CX-616 Kogan-type (NEC)   -- the actual Android remote model
  2 Nevir-type (NEC)
  3 Vestel RC5                -- Express Luck/Vestel chassis family
  4 OK RC5
  5 Schneider-type (NECx1)
  6 Manta-type (NECext)
  7 Hyundai-type (NEC)
  8-13 carrier variants: tries 1-2 at 36/40 kHz (native 38),
       tries 3-4 RC5 at 38 kHz (native 36). A variant row is a full
       clone with a "carrierHz" field the app honors on every button,
       so if a variant wins the saved remote keeps all its buttons.
Then the remaining Smart Tech sets / Hauser candidates in prior order.

Idempotent: existing carrier-variant rows are dropped and rebuilt;
base rows are matched by their label suffix, renumbered in place.
"""
import copy, gzip, json, os, re

APP = os.path.expanduser("~/workspace/ir-remote-app")
PATH = os.path.join(APP, "assets/irdb.json.gz")

# Label suffixes (text after "try N ") in new walk order, first 7.
LEAD = [
    "(CX-616 Kogan-type)",
    "(Nevir-type)",
    "(Vestel RC5)",
    "(OK RC5)",
    "(Schneider-type)",
    "(Manta-type)",
    "(Hyundai-type)",
]
# (lead index, carrierHz) variants inserted after the lead 7.
VARIANTS = [(0, 36000), (0, 40000), (1, 36000), (1, 40000),
            (2, 38000), (3, 38000)]


def suffix(model):
    m = re.sub(r"^(Hauser|Smart Tech) TV - try \d+ ", "", model)
    m = re.sub(r"^(Hauser|Smart Tech) TV - ", "", m)
    return m


def reorder(rows, brand):
    base = [r for r in rows if "carrierHz" not in r]
    lead, rest = [], list(base)
    for suf in LEAD:
        hit = [r for r in rest
               if suffix(r["model"]).endswith(suf)
               or suf.strip("()") in r["model"]]
        if len(hit) > 1:  # Hauser also has plain OEM clones later on
            hit = [r for r in hit if "Smart Tech" in r["model"]] or hit[:1]
        assert len(hit) == 1, (brand, suf, [r["model"] for r in hit])
        lead.append(hit[0]); rest.remove(hit[0])
    variants = []
    for idx, hz in VARIANTS:
        v = copy.deepcopy(lead[idx])
        v["carrierHz"] = hz
        v["model"] = suffix(lead[idx]["model"]) + f" {hz // 1000}kHz carrier"
        variants.append(v)
    out = lead + variants + rest
    for i, r in enumerate(out, 1):
        r["model"] = f"{brand} TV - try {i} " + suffix(r["model"])
    return out


with gzip.open(PATH, "rt", encoding="utf-8") as f:
    db = json.load(f)
remotes = db["remotes"]
for brand in ("Smart Tech", "Hauser"):
    rows = [r for r in remotes if r["brand"] == brand]
    assert rows, brand
    first = remotes.index(rows[0])
    remotes = [r for r in remotes if r["brand"] != brand]
    new = reorder(rows, brand)
    remotes[first:first] = new
    print(brand, len(new), "sets; lead:", [r["model"] for r in new[:13]])
db["remotes"] = remotes
brands = {r["brand"].lower() for r in remotes}
codes = sum(len(r["buttons"]) for r in remotes)
tv_brands = {r["brand"].lower() for r in remotes if r["type"] == "TV"}
with gzip.open(PATH, "wt", encoding="utf-8", compresslevel=9) as f:
    json.dump(db, f, separators=(",", ":"), ensure_ascii=False)
print(f"total remotes: {len(remotes)} brands: {len(brands)} "
      f"tv brands: {len(tv_brands)} button codes: {codes}")
