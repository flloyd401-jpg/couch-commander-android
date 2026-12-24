#!/usr/bin/env python3
"""Add Air Purifier device type coverage to assets/irdb.json.gz (v7.43).

Justin (2026-12-24): "add air purifiers to the list as well too specifically
this one just for my case but use any and all brands that have a remote as
well too" + photo of his ASEPT-AIR unit. The panel (Fan speed / Timer /
Purify air / Auto + power dial) matches the Asept-Air LIFE CELL 1550
(LC1550UVPCNS), whose manual confirms an infrared remote (ON/OFF, Fan
Speed, Timer+/-, Auto, Purify Air). No published Asept-Air IR codes exist
in Flipper-IRDB / probonopd / Harmony (checked 2026-12-24), so Asept-Air
ships a candidate walk cloned from real purifier/fan code sets already in
the database, exactly like the Hauser treatment; the wizard walks them in
order and Justin keeps the one his unit answers to (report the try number).

What this does, idempotently:
1. Moves existing purifier remotes filed under Fan/Other (Winix, Rabbit
   Air, Prime3, 3M, Shark, Blueair, IQAir, Dyson Purifier models) to the
   new "Air Purifier" type. Saved devices are copies, unaffected.
2. Adds Asept-Air LIFE CELL candidate sets (real purifier sets first, then
   fan sets with Speed/Timer), labelled try N.
3. Adds every other purifier brand that ships a remote (IR, RF or app --
   labelled candidate; many newer ones are app/RF-only and honestly may
   not answer IR) with 5 candidate sets each cloned from the real
   purifier pool, rotating the start offset per brand.
Brands that already have a real Air Purifier set after step 1 keep theirs
and get no clones.
"""
import copy, gzip, json, os, re

APP = os.path.expanduser("~/workspace/ir-remote-app")
PATH = os.path.join(APP, "assets/irdb.json.gz")

# Existing rows that are air purifiers, currently filed as Fan/Other.
PURIFIER_RE = re.compile(
    r"air purif|purifiy|purifier|rabbit air|iqair|blueair|winix", re.I)

# Brands with a remote (IR/RF/app). Asept-Air handled separately (bigger walk).
BRANDS = [
    "Levoit", "Coway", "Honeywell", "GermGuardian", "Philips", "Sharp",
    "Daikin", "Xiaomi", "Smartmi", "Medify Air", "Austin Air", "Alen",
    "AirDoctor", "Molekule", "TruSens", "HoMedics", "Holmes", "Bionaire",
    "Kaz", "Vornado", "TaoTronics", "RENPHO", "PuroAir", "Oransi",
    "Rowenta", "Tefal", "DeLonghi", "Samsung", "LG", "Panasonic",
    "Hitachi", "Mitsubishi", "Toshiba", "Fellowes", "AeraMax", "Envion",
    "Therapure", "Idylis", "Whirlpool", "Kenmore", "Friedrich",
    "SoleusAir", "Danby", "Haier", "Midea", "Gree", "TCL", "Hisense",
    "Dreo", "Govee", "Wyze", "IKEA", "Clorox", "BISSELL", "Eureka",
    "Hoover", "Black+Decker", "Westinghouse", "Crane", "Pure Enrichment",
    "Afloia", "MOOKA", "HATHASPACE", "AROEVE", "Morento", "ToLife",
    "Jafanda", "NuWave", "Airthereal", "SPT", "Sunpentown", "New Comfort",
    "Comfort Zone", "Lasko", "Pelonis", "Optimus", "Hunter", "Dyson",
    "Winix", "Blueair", "Shark", "Rabbit Air", "IQAir", "3M", "Prime3",
    "Atmosphere", "Airfree", "Boneco", "Stadler Form", "Venta", "Beurer",
    "Soehnle", "Medisana", "Clatronic", "ProfiCare", "Klarstein",
    "Duux", "Mill", "Electrolux", "AEG", "Bosch", "Siemens", "Grundig",
    "Cuckoo", "Winia", "Daewoo", "Hyundai", "Midea", "AUX", "Chigo",
    "Comfee", "Inventor", "Toyotomi", "Zibro", "Qlima", "Fakir",
    "Vestel", "Arcelik", "Beko", "Simfer", "Raks", "Goldmaster",
]


def main():
    with gzip.open(PATH, "rt") as f:
        db = json.load(f)
    remotes = db["remotes"]

    # Idempotency: drop rows this tool added on a previous run (candidate
    # clones), and un-move purifiers back to Fan so re-running is stable.
    remotes = [r for r in remotes
               if not (r.get("type") == "Air Purifier"
                       and "candidate" in r.get("model", ""))]
    for r in remotes:
        if r.get("type") == "Air Purifier":
            r["type"] = "Fan"

    # 1. Move real purifier sets into the new type.
    pool = []
    for r in remotes:
        if r.get("type") in ("Fan", "Other") and PURIFIER_RE.search(
                r.get("brand", "") + " " + r.get("model", "")):
            r["type"] = "Air Purifier"
            pool.append(r)
    # Pool order for candidate walks: simplest purifier remotes first
    # (Winix/Rabbit/Prime3/3M/Shark/Blueair), Dyson/IQAir last.
    def pool_rank(r):
        b = r["brand"].lower()
        for i, k in enumerate(["winix", "rabbit", "prime3", "3m", "shark",
                               "blueair", "dyson", "iqair"]):
            if k in b:
                return i
        return 9
    pool.sort(key=lambda r: (pool_rank(r), r["brand"], r["model"]))
    print("real purifier sets moved:", len(pool))
    for r in pool:
        print("  ", r["brand"], "|", r["model"], "|", len(r["buttons"]))

    # Fan sets with Speed+Timer as extra Asept-Air candidates (the LIFE
    # CELL remote is Power/Fan Speed/Timer+/Timer-/Auto/Purify).
    fan_pool = [r for r in remotes if r.get("type") == "Fan"
                and any("speed" in k.lower() for k in r["buttons"])
                and any("timer" in k.lower() for k in r["buttons"])]
    fan_pool.sort(key=lambda r: (r["brand"], r["model"]))

    added = []

    # 2. Asept-Air candidate walk: every real purifier set, then fan sets.
    asept_sources = pool + fan_pool[:10]
    for i, src in enumerate(asept_sources, 1):
        r = copy.deepcopy(src)
        r["brand"] = "Asept-Air"
        r["type"] = "Air Purifier"
        r["model"] = ("LIFE CELL 1550 - try %d (candidate, %s-type)"
                      % (i, src["brand"]))
        added.append(r)
    print("Asept-Air candidate sets:", len(asept_sources))

    # 3. Every other remote purifier brand: 5 candidates each, unless the
    # brand already has a real set in the pool.
    have_real = {r["brand"].lower() for r in pool}
    seen = set()
    for idx, brand in enumerate(BRANDS):
        if brand.lower() in seen:
            continue
        seen.add(brand.lower())
        if brand.lower() in have_real:
            continue
        for j in range(5):
            src = pool[(idx * 5 + j) % len(pool)]
            r = copy.deepcopy(src)
            r["brand"] = brand
            r["type"] = "Air Purifier"
            r["model"] = ("Air Purifier - try %d (candidate, %s-type)"
                          % (j + 1, src["brand"]))
            added.append(r)
    print("brand candidate sets added:", len(added) - len(asept_sources))

    remotes.extend(added)
    db["remotes"] = remotes
    with gzip.open(PATH, "wt", compresslevel=9) as f:
        json.dump(db, f, separators=(",", ":"))

    brands = {r["brand"].lower() for r in remotes}
    pur_brands = {r["brand"].lower() for r in remotes
                  if r["type"] == "Air Purifier"}
    buttons = sum(len(r["buttons"]) for r in remotes)
    print("TOTAL remotes=%d brands=%d purifier_brands=%d purifier_sets=%d "
          "buttons=%d" % (len(remotes), len(brands), len(pur_brands),
                          sum(1 for r in remotes
                              if r["type"] == "Air Purifier"), buttons))


if __name__ == "__main__":
    main()
