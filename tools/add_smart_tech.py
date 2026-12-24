#!/usr/bin/env python3
"""Add Smart Tech TV code sets to assets/irdb.json.gz (v7.26).

Smart Tech TVs are manufactured by Express Luck (Android/Google/webOS/
VIDAA/Tizen variants, CX-616 remote on Android sets). No Smart Tech entry
exists in Flipper-IRDB, probonopd/irdb, or the Harmony archive. Their
original remote 306045097FHUN006 is shared with Nevir, Schneider,
Selecline, Tokai, Sogo, Sunstech, Vestel, OK, Manta and Hyundai, and
CX-616 replacements cross-reference Kogan RCKGNTV005, so Smart Tech ships
those shared-remote sets first, then generic OEM candidates. A tester
confirmed a Hauser 32 LE 650US answers to Honor Smart Remote's
"Smart Tech" brand, so Hauser try 1 is this same set (add_hauser.py).
Idempotent: existing Smart Tech rows are replaced.
"""
import copy, gzip, json, os
APP = os.path.expanduser("~/workspace/ir-remote-app")
PATH = os.path.join(APP, "assets/irdb.json.gz")
CANDIDATES = [
    ("Nevir", "NEVIR NVR-7409-39HD-N", "Smart Tech TV - try 1 (Nevir-type)"),
    ("Kogan", "Kogan KALED50XU9210STB", "Smart Tech TV - try 2 (CX-616 Kogan-type)"),
    ("OK", "OLC-B-D4", "Smart Tech TV - try 3 (OK RC5)"),
    ("Schneider", "RC202 (11,11)", "Smart Tech TV - try 4 (Schneider-type)"),
    ("Vestel", "Unknown_TV 0,-1", "Smart Tech TV - try 5 (Vestel RC5)"),
    ("Manta", "Manta", "Smart Tech TV - try 6 (Manta-type)"),
    ("Hyundai", "l17t (170,3)", "Smart Tech TV - try 7 (Hyundai-type)"),
    ("Tevion", "Tevion 3221TS", "Smart Tech TV - try 8 (Android TV NEC)"),
    ("Telefunken", "Telefunken D40F294R4CW", "Smart Tech TV - try 9 (Vestel-type)"),
    ("Haier", "Haier L42C1180", "Smart Tech TV - try 10 (Haier-type)"),
    ("Hisense", "Hisense EN3Y39H", "Smart Tech TV - try 11 (Hisense-type)"),
    ("TCL", "TCL 65C635K", "Smart Tech TV - try 12 (TCL-type)"),
]
with gzip.open(PATH, "rt", encoding="utf-8") as f:
    db = json.load(f)
remotes = [r for r in db["remotes"] if r["brand"].lower() != "smart tech"]
added = []
for brand, model, label in CANDIDATES:
    src = [r for r in remotes if r["brand"] == brand and r["model"] == model]
    assert len(src) == 1, (brand, model, len(src))
    row = copy.deepcopy(src[0]); row["brand"] = "Smart Tech"
    row["model"] = label; row["type"] = "TV"
    assert any("power" in b.lower() or b in ("OFF","Standby") for b in row["buttons"]), label
    added.append(row)
idx = next(i for i, r in enumerate(remotes) if r["brand"].lower() > "smart tech")
remotes[idx:idx] = added
db["remotes"] = remotes
with gzip.open(PATH, "wt", encoding="utf-8", compresslevel=9) as f:
    json.dump(db, f, separators=(",", ":"), ensure_ascii=False)
print(f"Smart Tech rows: {len(added)}; total remotes: {len(remotes)}")
