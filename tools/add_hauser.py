#!/usr/bin/env python3
"""Add Hauser TV candidate code sets to assets/irdb.json.gz (v7.22).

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
    # v7.22: tester (Honor 400 Pro, Hauser Android 13 TV) tried the v7.20
    # sets with no response. New likely Android-TV OEM platforms first.
    ("Xiaomi", "TV 4S", "Hauser TV - try 1 (Xiaomi-type)"),
    ("Grundig", "Grundig AndroidTV", "Hauser TV - try 2 (Grundig Android)"),
    ("Philips", "Philips 50PUT6103 79", "Hauser TV - try 3 (Philips Android)"),
    ("Thomson", "Thomson 40FS3003", "Hauser TV - try 4 (Thomson-type)"),
    ("Changhong", "CHANGHONG Codeset1", "Hauser TV - try 5 (Changhong 1)"),
    ("Changhong", "CHANGHONG Codeset2", "Hauser TV - try 6 (Changhong 2)"),
    ("Konka", "KK-Y250A (25,1)", "Hauser TV - try 7 (Konka-type)"),
    ("Medion", "Medion", "Hauser TV - try 8 (Medion-type)"),
    ("Blaupunkt", "BLAUPUNKT TV", "Hauser TV - try 9 (Blaupunkt-type)"),
    ("AOC", "TV 0,189", "Hauser TV - try 10 (AOC-type)"),
    ("Element", "Element FullRemote", "Hauser TV - try 11 (Element-type)"),
    ("Insignia", "Insignia NS 40D510NA17", "Hauser TV - try 12 (Insignia-type)"),
    ("Westinghouse", "Westinghouse RMT-13", "Hauser TV - try 13 (Westinghouse)"),
    ("Sceptre", "Sceptre H24", "Hauser TV - try 14 (Sceptre-type)"),
    ("Seiki", "Seiki SE40FYP1T TV", "Hauser TV - try 15 (Seiki-type)"),
    ("Proscan", "Proscan TV", "Hauser TV - try 16 (Proscan-type)"),
    ("Funai", "Funai", "Hauser TV - try 17 (Funai-type)"),
    ("TCL", "TCL 40S615", "Hauser TV - try 18 (TCL Android)"),
    ("Hisense", "Hisense 32A4HAU", "Hauser TV - try 19 (Hisense Android)"),
    ("Haier", "HTR-A18M", "Hauser TV - try 20 (Haier Android)"),
    ("Sharp", "Sharp LC-RC1-16", "Hauser TV - try 21 (Sharp-type)"),
    ("Toshiba", "Toshiba CT-32F2", "Hauser TV - try 22 (Toshiba-type)"),
    ("Sony", "Sony Bravia KD-55XF80xx-49XF80xx-43XF80xx", "Hauser TV - try 23 (Sony-type)"),
    # v7.20 sets, kept after the new ones.
    ("Tevion", "Tevion 3221TS", "Hauser TV - try 24 (Android TV NEC)"),
    ("Haier", "Haier L42C1180", "Hauser TV - try 25 (Haier-type)"),
    ("Hisense", "Hisense EN3Y39H", "Hauser TV - try 26 (Hisense-type)"),
    ("DYON", "DYON Movie Smart 32 XT", "Hauser TV - try 27 (DYON-type)"),
    ("Strong", "Strong RCU-Z400N", "Hauser TV - try 28 (Strong-type)"),
    ("TCL", "TCL 65C635K", "Hauser TV - try 29 (TCL-type)"),
    ("Orion", "076RONV021", "Hauser TV - try 30 (Orion-type)"),
    ("OK", "OLE-B-D4", "Hauser TV - try 31 (OK-type)"),
    ("Telefunken", "Telefunken D40F294R4CW", "Hauser TV - try 32 (Vestel-type)"),
    ("Vestel", "Unknown_TV 0,-1", "Hauser TV - try 33 (Vestel RC5)"),
    ("SEG", "E6900-X020A (2,-1)", "Hauser TV - try 34 (SEG-type)"),
]


# Synthesized CVTE/MStar chassis sets (v7.22, IR priority). White-label
# Android TVs are very often CVTE/MStar boards whose ir_config.ini listens
# on one of these NEC headers. Keymaps from a published CVTE ir_config.ini
# (KIR_IR1 header 0x00bf, KIR_IRFAC factory header 0x8890, KIR_IR2 header
# 0x0707) and MStar stock/Nikai-Akai wake headers (0x00f7 power 0x0c,
# 0x08f7 power 0xd7). Header bytes are address byte then second byte;
# NECext address = byte0 | byte1<<8, command inverted in 4th byte.
IR1 = {"Power":0x00,"Mute":0x01,"1":0x02,"2":0x03,"3":0x04,"4":0x05,
 "5":0x06,"6":0x07,"7":0x08,"8":0x09,"9":0x0a,"0":0x0c,"Menu":0x40,
 "Info":0x41,"Back":0x15,"Up":0x13,"Down":0x14,"Left":0x11,"Right":0x12,
 "Ok":0x10,"Vol_up":0x48,"Vol_dn":0x49,"Home":0x64,"Guide":0x5b,
 "Red":0x4c,"Green":0x4d,"Yellow":0x4e,"Blue":0x4f,"Ch_up":0x4a,
 "Ch_dn":0x4b,"Subtitle":0x42,"Sleep":0x66,"Play_pause":0x55,
 "Stop":0x47,"Rewind":0x62,"Fast_forward":0x63,"Prev":0x58,"Next":0x60,
 "Input":0x0d,"Audio":0x61}
IRFAC = {"Power":0x01,"Mute":0x11,"1":0x02,"2":0x12,"3":0x06,"4":0x16,
 "5":0x03,"6":0x13,"7":0x07,"8":0x17,"9":0x00,"0":0x10,"Info":0x05,
 "Menu":0x46,"Back":0x4a,"Up":0x56,"Down":0x50,"Left":0x47,"Right":0x4b,
 "Ok":0x57,"Vol_up":0x44,"Vol_dn":0x45,"Home":0x59,"Guide":0x4d,
 "Red":0x1d,"Green":0x1e,"Yellow":0x1f,"Blue":0x1c,"Ch_up":0x48,
 "Ch_dn":0x49,"Audio":0x0d}
IR2 = {"Power":0x02,"Home":0x58,"Mute":0x0f,"1":0x04,"2":0x05,"3":0x06,
 "4":0x08,"5":0x09,"6":0x0a,"7":0x0c,"8":0x0d,"9":0x0e,"0":0x11,
 "Menu":0x1a,"Input":0x41,"Back":0x2d,"Up":0x60,"Down":0x61,
 "Left":0x65,"Right":0x62,"Ok":0x68,"Vol_dn":0x0b,"Vol_up":0x07,
 "Ch_dn":0x10,"Ch_up":0x12,"Red":0x6c,"Green":0x14,"Yellow":0x15,
 "Blue":0x16,"Sleep":0x25,"Info":0x79,"Audio":0x01,"Play_pause":0x47,
 "Stop":0x46,"Rewind":0x45,"Fast_forward":0x48,"Prev":0x26,"Next":0x3d,
 "Subtitle":0x1f,"Guide":0x73}
def synth(label, header_bytes, keymap):
    addr = header_bytes[0] | (header_bytes[1] << 8)
    return {"brand": "Hauser", "model": label, "type": "TV",
            "buttons": {k: ["NECext", addr, v] for k, v in keymap.items()}}
SYNTH = [
    synth("Hauser TV - CVTE/MStar 00BF", (0x00, 0xbf), IR1),
    synth("Hauser TV - MStar stock 00F7", (0x00, 0xf7),
          dict(IR1, Power=0x0c)),
    synth("Hauser TV - Akai/Nikai 08F7", (0x08, 0xf7),
          dict(IR1, Power=0xd7)),
    synth("Hauser TV - CVTE factory 8890", (0x88, 0x90), IRFAC),
    synth("Hauser TV - CVTE IR2 0707", (0x07, 0x07), IR2),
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
added = SYNTH + added
for i, row in enumerate(added, 1):
    suffix = row["model"].split("(", 1)[-1].rstrip(")") if "(" in row["model"] else row["model"].split("- ", 1)[-1]
    row["model"] = f"Hauser TV - try {i} ({suffix})"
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
