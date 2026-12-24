#!/usr/bin/env python3
"""Add Hauser TV candidate code sets to assets/irdb.json.gz (v7.20).

Hauser is a white-label TV brand (sold e.g. in Azerbaijan as 32" Android
smart TVs, "German brand" marketing). No Hauser entry exists in
Flipper-IRDB, probonopd/irdb, or the Logitech Harmony archive (checked
2026-12-24), and no authoritative Hauser IR codes are published. So the
brand ships with candidate sets cloned from the OEM platforms such sets
are built on; the test wizard walks them in order and the tester keeps
the one his TV answers to. Idempotent: existing Hauser rows are replaced.
"""
import copy, gzip, json, os

APP = os.path.expanduser("~/workspace/ir-remote-app")
PATH = os.path.join(APP, "assets/irdb.json.gz")

# (source brand, source model, Hauser model label) in try order:
# Chinese Android-TV platforms first (Hauser smart sets), then Vestel.
CANDIDATES = [
    ("Tevion", "Tevion 3221TS", "Hauser TV - try 1 (Android TV NEC)"),
    ("Haier", "Haier L42C1180", "Hauser TV - try 2 (Haier-type)"),
    ("Hisense", "Hisense EN3Y39H", "Hauser TV - try 3 (Hisense-type)"),
    ("DYON", "DYON Movie Smart 32 XT", "Hauser TV - try 4 (DYON-type)"),
    ("Strong", "Strong RCU-Z400N", "Hauser TV - try 5 (Strong-type)"),
    ("TCL", "TCL 65C635K", "Hauser TV - try 6 (TCL-type)"),
    ("Orion", "076RONV021", "Hauser TV - try 7 (Orion-type)"),
    ("OK", "OLE-B-D4", "Hauser TV - try 8 (OK-type)"),
    ("Telefunken", "Telefunken D40F294R4CW", "Hauser TV - try 9 (Vestel-type)"),
    ("Vestel", "Unknown_TV 0,-1", "Hauser TV - try 10 (Vestel RC5)"),
    ("SEG", "E6900-X020A (2,-1)", "Hauser TV - try 11 (SEG-type)"),
]

with gzip.open(PATH, "rt", encoding="utf-8") as f:
    db = json.load(f)
remotes = [r for r in db["remotes"] if r["brand"].lower() != "hauser"]
added = []
for brand, model, label in CANDIDATES:
    src = [r for r in remotes if r["brand"] == brand and r["model"] == model]
    assert len(src) == 1, (brand, model, len(src))
    row = copy.deepcopy(src[0])
    row["brand"] = "Hauser"
    row["model"] = label
    row["type"] = "TV"
    assert any("power" in b.lower() or b == "OFF" for b in row["buttons"]), label
    added.append(row)
# Insert alphabetically by brand (DB is brand-sorted; search relies on it
# only for display order, but keep the invariant).
idx = next(i for i, r in enumerate(remotes) if r["brand"].lower() > "hauser")
remotes[idx:idx] = added
db["remotes"] = remotes
with gzip.open(PATH, "wt", encoding="utf-8", compresslevel=9) as f:
    json.dump(db, f, separators=(",", ":"), ensure_ascii=False)
brands = len({r["brand"].lower() for r in remotes})
print(f"Hauser rows: {len(added)}; total remotes: {len(remotes)}; brands: {brands}")
for r in added:
    print(" ", r["model"], len(r["buttons"]), "buttons")
