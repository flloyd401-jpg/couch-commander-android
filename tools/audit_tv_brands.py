#!/usr/bin/env python3
"""Audit TV-brand coverage in assets/irdb.json.gz.

Reports brands with no TV remote, and 'Other' remotes whose button
signature looks like a TV (power+vol+channel+input/menu+digits) --
candidates for reclassification so they appear under Add TV.
"""
import collections, gzip, json, os, re, sys

APP = os.path.expanduser("~/workspace/ir-remote-app")
with gzip.open(os.path.join(APP, "assets/irdb.json.gz"), "rt") as f:
    remotes = json.load(f)["remotes"]

def names(x):
    out = set()
    for b in x["buttons"]:
        n = re.sub(r"[^a-z0-9]", "", b.lower())
        out.add(n[3:] if n.startswith("key") and len(n) > 3 else n)
    return out

def tv_score(x):
    n = names(x)
    return sum([
        any("power" in a or a in ("standby", "onoff") for a in n),
        any("volup" in a or "volumeup" in a for a in n),
        any("chnext" in a or a in ("chup", "channelup", "progup") for a in n),
        any(a in ("input", "source", "tvav", "av") for a in n),
        any(a == "menu" for a in n),
        sum(1 for a in n if a.isdigit()) >= 5,
        any(a == "mute" for a in n),
    ])

tv_brands = {x["brand"].lower() for x in remotes if x["type"] == "TV"}
all_brands = {x["brand"].lower() for x in remotes}
print(f"remotes {len(remotes)} brands {len(all_brands)} tv-brands {len(tv_brands)}")
print(collections.Counter(x["type"] for x in remotes))
cand = [(tv_score(x), x) for x in remotes if x["type"] == "Other"]
cand = [(s, x) for s, x in cand if s >= 5]
print(f"Other with TV signature >=5: {len(cand)} remotes, "
      f"{len({x['brand'].lower() for _, x in cand})} brands, "
      f"{len({x['brand'].lower() for _, x in cand} - tv_brands)} new TV brands")
if "--list" in sys.argv:
    for s, x in sorted(cand, key=lambda t: (-t[0], t[1]["brand"].lower())):
        print(s, x["brand"], "|", x["model"][:60], len(x["buttons"]))
