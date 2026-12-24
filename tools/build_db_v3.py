#!/usr/bin/env python3
"""Mega IR database builder (v3) for Justin's IR remote app.

Sources (all local, already cloned under work/):
  1. Flipper-IRDB curated categories          (work/Flipper-IRDB/<Category>/...)
  2. Flipper-IRDB _Converted_/IR_Plus        (parsed NECext/RC5/RC6 + RAW)
  3. Flipper-IRDB _Converted_/Pronto         (mostly RAW, some RC5)
  4. probonopd-irdb CSVs                     (work/probonopd-irdb/codes/<Brand>/<DeviceType>/<dev>,<sub>.csv)
Deliberately NOT used:
  - Flipper _Converted_/CSV  (lossily re-encodes everything as NECext;
                              probonopd originals supersede it)
  - work/lirc-remotes        (failed execution-risk check; skipped entirely)
  - Flipper _Converted_/Other, Power_off.ir (tiny strays, not a category)

Output: assets/irdb.json  {"source":..., "remotes":[{brand,model,type,buttons}]}
  button = [protocol, address, command]  or  ["RAW", freqHz, [timingsUs...]]
  probonopd packing: address = device | (subdevice << 16), subdevice -1 -> 0xFFFF.
  Original button names are kept (MainActivity alias matching is normalized-name based).
Old DB is backed up to assets/irdb-v2-backup.json (once, never overwritten).
The .gz size is reported but no .gz asset is written (loader reads plain JSON).

Type mapping decisions (app TYPES: TV Soundbar AC Fan Cable Box DVD Blu-ray
Projector Receiver Streaming Light Heater Speaker Other):
  Flipper curated: TVs/Universal_TV_Remotes/Monitors/Touchscreen_Displays/
    Digital_Signs -> TV (display remotes are TV-like: Power/Vol/Input, and the
    TV wizard is the useful test); SoundBars->Soundbar; ACs->AC;
    Fans/Air_Purifiers->Fan; Cable_Boxes/DVB-T/TV_Tuner->Cable Box;
    DVD_Players/Laserdisc->DVD; Blu-Ray->Blu-ray; Projectors->Projector;
    Audio_and_Video_Receivers/CD_Players/MiniDisc/Car_Multimedia/Head_Units
    ->Receiver; Streaming_Devices->Streaming; LED_Lighting->Light;
    Heaters/Fireplaces->Heater; Speakers->Speaker; everything else
    (Miscellaneous, VCR, Consoles, Cameras, Toys, ...) -> Other.
  probonopd device-type folders: TV/Plasma/Monitor/LCD/HDTV->TV;
    Receiver/Amplifier/Pre-Amplifier/Tuner/Surround Processor/CD*->Receiver;
    DVD*->DVD (DVD Receiver->Receiver); Blu-Ray->Blu-ray;
    Cable/Satellite/DSS/DVB/Set Top Box/TiVo/DVR->Cable Box;
    Projector->Projector; Air Conditioner->AC; Lighting->Light;
    Subwoofer/iPod Dock->Speaker; Media PC/Center/Server->Streaming;
    VCR->Other; Unknown_<x>: keyword in <x> wins (Unknown_TV->TV etc.),
    else button-signature/brand inference, else Other.
  Converted (IR_Plus/Pronto): type inferred from brand/model/header-comment
    keywords, then button signature (Ch+Vol+Mute/Input => TV, etc.),
    default Other. Note "LED32..." model numbers are TVs, not lights.

Protocol support assumed in IrEncoder.encode(): existing Flipper names
(NEC/NECext/Samsung32/SIRC/SIRC15/SIRC20/RC5/RC5X/RC6/Kaseikyo/RCA/Pioneer/
NEC42/RAW) plus JP1 names from probonopd, kept verbatim (case-canonicalized
only) so no information is lost -- see SUPPORTED below and the printed
protocol histogram for the full list the encoder must handle. Buttons whose
protocol is not in SUPPORTED are dropped and counted.
"""
import collections, copy, csv, gzip, hashlib, io, json, os, re, shutil, sys

APP = os.path.expanduser("~/workspace/ir-remote-app")
FLIP = os.path.join(APP, "work/Flipper-IRDB")
PROB = os.path.join(APP, "work/probonopd-irdb/codes")
ASSETS = os.path.join(APP, "assets")
OUT = os.path.join(ASSETS, "irdb.json")
BACKUP = os.path.join(ASSETS, "irdb-v2-backup.json")

TYPES = ["TV", "Soundbar", "AC", "Fan", "Cable Box", "DVD", "Blu-ray",
         "Projector", "Receiver", "Streaming", "Light", "Heater", "Speaker", "Other"]
TYPE_ORDER = {t: i for i, t in enumerate(TYPES)}

# RAW size controls. RAW_CAP is tried in order until gz <= GZ_TARGET.
RAW_CAPS = [40, 32, 24, 16]
GZ_TARGET = 8 * 1024 * 1024
RAW_MAX_LEN, RAW_MAX_SUM_US = 800, 1_900_000

SUPPORTED = {
    # existing Flipper / encoder names
    "NEC", "NECext", "Samsung32", "SIRC", "SIRC15", "SIRC20", "RC5", "RC5X",
    "RC6", "Kaseikyo", "RCA", "Pioneer", "NEC42", "RAW",
    # JP1 names (probonopd), verbatim incl. variants -- encoder agent: handle these
    "NEC1", "NEC2", "NECx1", "NECx2", "NEC1-y1", "NEC1-y2", "NEC1-y3",
    "NEC1-f16", "NEC2-f16", "NEC1-rnc", "48-NEC1", "48-NEC2",
    "JVC", "JVC{2}", "JVC-48", "Mitsubishi", "Aiwa", "MCE", "Panasonic",
    "Panasonic_Old", "Panasonic2", "Denon", "Denon-K", "Denon{1}", "Denon{2}",
    "RECS80", "G.I.Cable", "G.I.4DTV", "Dish_Network", "Dishplayer", "Proton",
    "DirecTV", "Sharp", "Sharp{1}", "SharpDVD", "Nokia32", "Nokia", "Nokia12",
    "XMP-1", "XMP-2", "XMP", "Sony12", "Sony15", "Sony20", "Fujitsu", "Akai",
    "RCA-38", "RCA-38(Old)", "RCA(Old)", "Emerson", "Blaupunkt", "Zenith",
    "Thomson", "Kathrein", "Barco", "RC5-7F", "RC6-6-20", "Replay", "StreamZap",
    "Apple", "Sejin-1-56", "Sejin-1-38", "CanalSat", "Konka", "ScAtl-6",
    "NRC17", "NRC16", "PaceMSS", "Jerrold", "Logitech", "Samsung36",
    "Samsung20", "Teac-K", "GXB", "Bose", "Lumagen", "Grundig16-30", "Dgtec",
    "Velleman",
} | {f"Tivo unit={i}" for i in range(10)}
PROTO_CANON = {"nec1": "NEC1", "nec2": "NEC2", "nec": "NEC", "denon": "Denon",
               "jvc": "JVC", "rca": "RCA", "rc5": "RC5", "rc6": "RC6"}

CAT_TYPE = {
    "TVs": "TV", "Universal_TV_Remotes": "TV", "Monitors": "TV",
    "Touchscreen_Displays": "TV", "Digital_Signs": "TV",
    "SoundBars": "Soundbar", "ACs": "AC", "Fans": "Fan", "Air_Purifiers": "Fan",
    "Cable_Boxes": "Cable Box", "DVB-T": "Cable Box", "TV_Tuner": "Cable Box",
    "DVD_Players": "DVD", "Laserdisc": "DVD", "Blu-Ray": "Blu-ray",
    "Projectors": "Projector", "Audio_and_Video_Receivers": "Receiver",
    "CD_Players": "Receiver", "MiniDisc": "Receiver", "Car_Multimedia": "Receiver",
    "Head_Units": "Receiver", "Streaming_Devices": "Streaming",
    "LED_Lighting": "Light", "Heaters": "Heater", "Fireplaces": "Heater",
    "Speakers": "Speaker",
    # everything else -> Other: Miscellaneous, VCR, Consoles, Cameras, CCTV,
    # Toys, Vacuum_Cleaners, Humidifiers, Converters, Multimedia, KVM(s),
    # Clocks, Computers, Bidet, Picture_Frames, Whiteboards, SuperSonic, ...
}

BRAND_ALIAS = {  # alnum-lowercase key -> display name
    "amazonbasics": "Amazon", "amazon": "Amazon", "onn": "Onn", "tcl": "TCL",
    "lg": "LG", "jvc": "JVC", "rca": "RCA", "gpx": "GPX", "vizio": "Vizio",
    "hisense": "Hisense", "insignia": "Insignia", "polaroid": "Polaroid",
    "skyworth": "Skyworth", "element": "Element", "elements": "Element",
    "westinghouse": "Westinghouse", "sceptre": "Sceptre", "seiki": "Seiki",
    "changhong": "Changhong", "konka": "Konka", "haier": "Haier",
    "xiaomi": "Xiaomi", "samsung": "Samsung", "sony": "Sony", "sharp": "Sharp",
    "toshiba": "Toshiba", "philips": "Philips", "panasonic": "Panasonic",
    "roku": "Roku", "generic": "Generic", "aoc": "AOC", "hp": "HP",
    "aiwa": "Aiwa", "denon": "Denon", "pioneer": "Pioneer", "yamaha": "Yamaha",
    "onkyo": "Onkyo", "marantz": "Marantz", "maranz": "Marantz",
    "harmankardon": "Harman Kardon", "bangolufsen": "Bang & Olufsen",
    "vcr": "VCR", "dvd": "DVD", "tv": "TV", "tvsamsung": "Samsung",
}
TV_BRANDS = {"insignia", "amazon", "samsung", "polaroid", "skyworth", "hisense",
             "tcl", "lg", "sony", "vizio", "roku", "sharp", "toshiba", "philips",
             "panasonic", "jvc", "rca", "element", "westinghouse", "onn",
             "sceptre", "seiki", "changhong", "konka", "haier", "xiaomi"}
NAMED_TV_CHECK = ["Insignia", "Amazon", "Samsung", "Polaroid", "Skyworth",
                  "Hisense", "TCL", "LG", "Sony", "Vizio", "Roku", "Sharp",
                  "Toshiba", "Philips", "Panasonic", "JVC", "RCA", "Element",
                  "Westinghouse", "Onn", "Sceptre", "Seiki", "Changhong",
                  "Konka", "Haier", "Xiaomi"]

stats = collections.Counter()
dropped_protos = collections.Counter()

def norm(s):
    return re.sub(r"[^a-z0-9]", "", (s or "").lower())

def brand_key(s):
    return norm(s)

# --- button-name alias sets (mirror MainActivity, normalized) ---
def _names(*xs):
    return {norm(x) for x in xs}
POWER = _names("power", "onoff", "poweronoff", "standby", "onstandby", "poweron",
               "poweroff", "pwr", "on/off")
VOLUP = _names("volup", "volumeup", "vol+", "volume+", "volplus")
VOLDN = _names("voldn", "voldown", "volumedown", "vol-", "volume-", "vdown", "volminus")
MUTE = _names("mute", "muting")
INPUT = _names("input", "source", "tvvideo", "inputsource", "tv/av", "av", "input/source")
CHUP = _names("ch+", "chup", "channelup", "chnext", "progup", "prup", "channel+")
CHDN = _names("ch-", "chdn", "chdown", "channeldown", "chprev", "progdown", "prdown")
NAV = _names("up", "down", "left", "right", "ok", "enter", "select", "back",
             "return", "exit", "menu", "home", "guide", "info", "settings")
TRANSPORT = _names("play", "pause", "playpause", "stop", "next", "prev", "previous",
                   "ff", "rew", "fastforward", "rewind", "record", "eject")

def alias_norm(name):
    n = norm(name)
    if n.startswith("key") and len(n) > 3:   # probonopd KEY_POWER etc.
        n = n[3:]
    return n

def has(buttons, aliases):
    for n in buttons:
        an = alias_norm(n)
        if an in aliases:
            return True
        # mirror MainActivity contains-match (INPUT_CYCLE, Power_seiki, ...)
        if any(len(a) >= 4 and a in an for a in aliases):
            return True
    return False

def button_priority(name):
    n = alias_norm(name)
    if n in POWER: return 100
    if n in VOLUP or n in VOLDN: return 95
    if n in MUTE: return 94
    if n in INPUT: return 93
    if n in CHUP or n in CHDN: return 90
    if n in NAV: return 85
    if re.fullmatch(r"\d{1,2}", n): return 80          # number keys
    if n in TRANSPORT: return 75
    if any(k in n for k in ("temp", "mode", "fan", "swing", "timer", "speed",
                            "oscillate", "cool", "heat", "dry", "sleep")): return 70
    if any(k in n for k in ("bass", "treble", "eq", "sound", "brightness",
                            "color", "colour", "aspect", "zoom", "freeze")): return 60
    if n in ("on", "off"): return 65
    return 10

# --- type inference from free text / button signature ---
def infer_type_text(text):
    t = " " + re.sub(r"[^a-z0-9]+", " ", (text or "").lower()) + " "
    raw = (text or "").lower()
    rules = [
        ("Soundbar", r"sound ?bar"),
        ("Projector", r"projector"),
        ("Blu-ray", r"blu ?ray|\bbdp\b|\bbd player\b"),
        ("Receiver", r"dvd receiver|receiver|amplifier|pre ?amp|tuner|surround processor|sound processor"),
        ("DVD", r"\bdvd\b|dvdp|laserdisc|laser disc"),
        ("Cable Box", r"cable|satellite|\bdss\b|\bdvb|set ?top|\bstb\b|tivo|\bpvr\b|\bdvr\b|digital tv box"),
        ("Receiver", r"\bcd\b.*(player|changer|jukebox)|cd player|mini ?system|cassette|tape deck|\bdat\b|mini ?disc|karaoke"),
        ("Speaker", r"speaker|subwoofer|ipod dock"),
        ("Streaming", r"streaming|fire ?tv|roku|chromecast|apple ?tv|media player|media center|media pc|media server|android box|netflix"),
        ("AC", r"air ?condition|\bac\b|mini ?split"),
        ("Heater", r"heater|fireplace"),
        ("Fan", r"\bfan\b|air purifier"),
        ("Light", r"light|lamp|led strip|led bulb|bulb"),
        ("TV", r"\btv\b|\blcd\b|plasma|monitor|hdtv|display|television|led\d{2}"),
    ]
    for typ, pat in rules:
        if re.search(pat, t) or re.search(pat, raw):
            return typ
    if re.search(r"\bvcr\b|vhs", t):
        return "Other"
    return None

def infer_type_buttons(buttons, brand=""):
    names = {alias_norm(n) for n in buttons}
    def any_sub(*subs):
        return sum(1 for sub in subs if any(sub in n for n in names))
    if has(buttons, CHUP | CHDN) and has(buttons, VOLUP | VOLDN) and \
            has(buttons, MUTE | INPUT):
        # TV vs cable/sat share Ch+Vol+Mute; use distinguishing buttons
        cable = any_sub("guide", "epg", "pageup", "pagedown", "fav", "record",
                        "dvr", "pvr", "vod", "ppv", "bypass", "dayup", "daydn",
                        "swap", "list", "live")
        tv = any_sub("aspect", "picture", "picsize", "tvav", "antenna",
                     "caption", "freeze", "pip", "sleep", "zoom", "smart",
                     "input", "source")
        if cable > tv + 1 and brand_key(brand) not in TV_BRANDS:
            return "Cable Box"
        return "TV"
    if any("temp" in n for n in names) and any("mode" in n or "fan" in n for n in names):
        return "AC"
    if any_sub("keystone", "focus", "lens", "blank", "shutter") >= 2 and \
            not has(buttons, VOLUP | VOLDN):
        return "Projector"
    if has(buttons, _names("eject")) and has(buttons, TRANSPORT) and \
            any_sub("subtitle", "title", "angle", "setup", "disc") >= 1 and \
            not has(buttons, CHUP | CHDN):
        return "DVD"
    if brand_key(brand) in TV_BRANDS and has(buttons, POWER) and \
            has(buttons, VOLUP | VOLDN) and has(buttons, MUTE) and \
            has(buttons, INPUT) and not has(buttons, _names("eject")):
        return "TV"
    return None

def probono_type(devtype, buttons, brand):
    dt = devtype.strip()
    if dt.lower().startswith("unknown"):
        suffix = dt[7:].lstrip("_- ")
        t = infer_type_text(suffix)
        if t: return t
        return infer_type_buttons(buttons, brand) or "Other"
    t = infer_type_text(dt)
    if t: return t
    return infer_type_buttons(buttons, brand) or "Other"

# --- RAW cleaning ---
def clean_raw(freq, data):
    if not (15000 <= freq <= 70000):
        stats["raw_bad_freq"] += 1; return None
    if len(data) < 4:
        stats["raw_absurd"] += 1; return None
    # truncate at first long inter-frame gap (repeat frames / absurd trailing
    # gaps like 1e9 us are bulk) BEFORE validating timing range
    for i in range(9, len(data), 2):            # odd index = space
        if data[i] > 20000:
            data = data[:i]; stats["raw_truncated_gap"] += 1; break
    if any(d <= 0 or d > 250000 for d in data):
        stats["raw_absurd"] += 1; return None
    if len(data) % 2 == 0:
        data = data[:-1]                        # end on a mark
    if len(data) < 4 or len(data) > RAW_MAX_LEN or sum(data) >= RAW_MAX_SUM_US:
        stats["raw_absurd"] += 1; return None
    return ["RAW", freq, data]

def add_button(buttons, name, code):
    name = (name or "").strip()
    if not name or norm(name) in ("unknown", "unnamed", "none", "") or \
            re.fullmatch(r"button\d+", norm(name)):
        stats["button_dropped_unnamed"] += 1; return
    if name in buttons:
        if buttons[name] == code:
            stats["button_dup_name"] += 1; return
        if buttons[name][0] == "RAW" and code[0] != "RAW":
            buttons[name] = code; stats["button_dup_replaced_raw"] += 1; return
        if code[0] != "RAW":   # distinct parsed code under same name: keep both
            for i in range(2, 20):
                alt = f"{name} ({i})"
                if alt not in buttons:
                    buttons[alt] = code; stats["button_dup_kept_suffixed"] += 1; return
                if buttons[alt] == code:
                    stats["button_dup_name"] += 1; return
        stats["button_dup_name"] += 1
        return
    buttons[name] = code

# --- Flipper .ir parsing ---
def parse_ir(path):
    buttons, cur, comments = {}, {}, []
    def flush():
        if not cur.get("name"): return
        if cur.get("type") == "parsed" and cur.get("protocol"):
            proto = PROTO_CANON.get(cur["protocol"].lower(), cur["protocol"])
            if proto not in SUPPORTED:
                dropped_protos[proto] += 1; return
            try:
                addr = sum(int(b, 16) << (8 * i) for i, b in enumerate(cur["address"].split()))
                cmd = sum(int(b, 16) << (8 * i) for i, b in enumerate(cur["command"].split()))
            except Exception:
                stats["flipper_parse_error"] += 1; return
            add_button(buttons, cur["name"], [proto, addr, cmd])
        elif cur.get("type") == "raw" and cur.get("data"):
            try:
                code = clean_raw(int(cur.get("frequency", "38000")),
                                 [int(x) for x in cur["data"].split()])
            except Exception:
                code = None
            if code: add_button(buttons, cur["name"], code)
    for line in open(path, errors="ignore"):
        line = line.strip()
        if line.startswith("#"):
            if len(comments) < 6 and len(line) > 2:
                comments.append(line.lstrip("# ").strip())
            flush(); cur = {}; continue
        if ": " in line:
            k, v = line.split(": ", 1); cur[k.strip()] = v.strip()
    flush()
    # dedupe identical RAW timings under different names (keep priority name)
    seen = {}
    for name in sorted(buttons, key=lambda n: -button_priority(n)):
        code = buttons[name]
        if code[0] == "RAW":
            key = (code[1], tuple(code[2]))
            if key in seen:
                del buttons[name]; stats["raw_dup_timing_in_remote"] += 1
            else:
                seen[key] = name
    return buttons, " ".join(comments)

def clean_model(model, brand):
    m = re.sub(r"\s+", " ", model.replace("_", " ")).strip(" -")
    if not m or norm(m) in ("tv", "remote", "codeset", "unknown") or \
            re.fullmatch(r"codeset ?\d+", m.lower()):
        m = f"{brand} {m}".strip()
    return m

def collect_flipper_curated(remotes):
    for cat in sorted(os.listdir(FLIP)):
        base = os.path.join(FLIP, cat)
        if not os.path.isdir(base) or cat.startswith("_"):
            continue
        typ = CAT_TYPE.get(cat, "Other")
        for dirpath, _, files in os.walk(base):
            for f in sorted(files):
                if not f.endswith(".ir"): continue
                rel = os.path.relpath(os.path.join(dirpath, f), base)
                parts = rel.split(os.sep)
                brand = parts[0].replace("_", " ") if len(parts) > 1 \
                    else re.split(r"[_\- ]", f)[0]
                buttons, _ = parse_ir(os.path.join(dirpath, f))
                stats[f"src_flipper_curated_files"] += 1
                remotes.append({"brand": brand, "model": clean_model(f[:-3], brand),
                                "type": typ, "buttons": buttons, "_src": "flipper-curated"})

def collect_flipper_converted(remotes, sub, src):
    base = os.path.join(FLIP, "_Converted_", sub)
    for dirpath, _, files in os.walk(base):
        for f in sorted(files):
            if not f.endswith(".ir"): continue
            rel = os.path.relpath(os.path.join(dirpath, f), base)
            parts = rel.split(os.sep)          # Letter/Brand/model.ir
            brand = parts[-2].replace("_", " ") if len(parts) >= 2 else "Generic"
            buttons, comments = parse_ir(os.path.join(dirpath, f))
            model = clean_model(f[:-3], brand)
            typ = infer_type_text(f"{brand} {f[:-3]} {comments}") \
                or infer_type_buttons(buttons, brand) or "Other"
            stats[f"src_{src}_files"] += 1
            remotes.append({"brand": brand, "model": model, "type": typ,
                            "buttons": buttons, "_src": src})

def collect_probono(remotes):
    for brand in sorted(os.listdir(PROB)):
        bp = os.path.join(PROB, brand)
        if not os.path.isdir(bp): continue
        for dirpath, _, files in os.walk(bp):
            rel = os.path.relpath(dirpath, bp).split(os.sep)
            devtype = rel[0]
            extra = " ".join(rel[1:])          # rare nested model folder
            for f in sorted(files):
                if not f.endswith(".csv"): continue
                dp = dirpath
                buttons = {}
                try:
                    rows = list(csv.DictReader(open(os.path.join(dp, f), errors="ignore")))
                except Exception:
                    stats["probono_read_error"] += 1; continue
                for r in rows:
                    proto_raw = (r.get("protocol") or "").strip()
                    if not proto_raw:
                        stats["probono_no_protocol"] += 1; continue
                    proto = PROTO_CANON.get(proto_raw.lower(), proto_raw)
                    if proto not in SUPPORTED:
                        dropped_protos[proto] += 1; continue
                    try:
                        dev = int(r["device"]); sub = int(r["subdevice"])
                        fn = int(r["function"])
                    except Exception:
                        stats["probono_bad_row"] += 1; continue
                    if fn < 0:
                        stats["probono_bad_row"] += 1; continue
                    # device -1 (seen in the wild) -> 0xFFFF, like subdevice
                    addr = (0xFFFF if dev == -1 else dev & 0xFFFF) | \
                        ((0xFFFF if sub == -1 else sub & 0xFFFF) << 16)
                    add_button(buttons, r.get("functionname") or "", [proto, addr, fn])
                stem = f[:-4]                   # "<device>,<subdevice>"
                if devtype.lower().startswith("unknown_") and \
                        not infer_type_text(devtype[8:]):
                    model = f"{devtype[8:]} ({stem})"
                else:
                    model = f"{extra} {stem}" if extra else f"{devtype} {stem}"
                typ = probono_type(devtype, buttons, brand)
                stats["src_probono_files"] += 1
                remotes.append({"brand": brand, "model": model, "type": typ,
                                "buttons": buttons, "_src": "probonopd"})

# --- brand normalization ---
def normalize_brands(remotes):
    variants = collections.defaultdict(collections.Counter)
    for r in remotes:
        variants[brand_key(r["brand"])][r["brand"].strip()] += 1
    display = {}
    for key, counter in variants.items():
        if key in BRAND_ALIAS:
            display[key] = BRAND_ALIAS[key]; continue
        def score(item):
            name, count = item
            mixed = name != name.upper() and name != name.lower()
            return (mixed, " " in name, count)
        best = max(counter.items(), key=score)[0]
        if best == best.upper() and len(norm(best)) > 5:
            best = " ".join(w.capitalize() for w in best.split())
        elif best == best.lower() and len(norm(best)) > 3:
            best = " ".join(w.capitalize() for w in best.split())
        display[key] = best
    for r in remotes:
        r["brand"] = display[brand_key(r["brand"])]
    return display

# --- merging / dedupe ---
SRC_RANK = {"flipper-curated": 3, "probonopd": 2, "ir-plus": 1, "pronto": 0}
def raw_frac(r):
    if not r["buttons"]: return 0
    return sum(1 for c in r["buttons"].values() if c[0] == "RAW") / len(r["buttons"])
def richness(r):
    parsed = sum(1 for c in r["buttons"].values() if c[0] != "RAW")
    named = 0 if re.search(r"unknown|codeset|generic", r["model"], re.I) else 5
    return len(r["buttons"]) + 0.5 * parsed + named + SRC_RANK.get(r["_src"], 0)

def model_key(r):
    m = norm(r["model"])
    b = brand_key(r["brand"])
    if m.startswith(b): m = m[len(b):]
    return m

def dominant_addr(r):
    c = collections.Counter((code[0], code[1]) for code in r["buttons"].values()
                            if code[0] != "RAW")
    return c.most_common(1)[0][0] if c else None

def merge_same_model(remotes):
    groups = collections.defaultdict(list)
    for r in remotes:
        groups[(brand_key(r["brand"]), model_key(r))].append(r)
    out = []
    for key, group in groups.items():
        if len(group) == 1 or not key[1]:
            out.extend(group); continue
        group.sort(key=richness, reverse=True)
        kept = []
        for r in group:
            merged = False
            for k in kept:
                if k["type"] != r["type"] and "Other" not in (k["type"], r["type"]):
                    continue
                overlap = {norm(n) for n in k["buttons"]} & {norm(n) for n in r["buttons"]}
                kmap = {norm(n): c for n, c in k["buttons"].items()}
                agree = sum(1 for n, c in r["buttons"].items()
                            if norm(n) in kmap and kmap[norm(n)] == c)
                conflict = any(norm(n) in kmap and kmap[norm(n)] != c
                               and c[0] != "RAW" and kmap[norm(n)][0] != "RAW"
                               for n, c in r["buttons"].items())
                same_addr = dominant_addr(k) is not None and \
                    dominant_addr(k) == dominant_addr(r)
                if not conflict and (agree >= 2 or (same_addr and overlap)):
                    for n, c in r["buttons"].items():
                        add_button(k["buttons"], n, c)
                    if k["type"] == "Other": k["type"] = r["type"]
                    stats["merged_same_model"] += 1; merged = True; break
            if not merged:
                kept.append(r)
        out.extend(kept)
    return out

def code_sig(code):
    if code[0] == "RAW":
        q = tuple(round(t / 100) for t in code[2])   # jitter-tolerant
        return ("RAW", code[1], hashlib.md5(repr(q).encode()).hexdigest())
    return tuple(code)

def dedupe_identical(remotes):
    groups = collections.defaultdict(list)
    for r in remotes:
        sig = (brand_key(r["brand"]), r["type"],
               frozenset(code_sig(c) for c in r["buttons"].values()))
        groups[sig].append(r)
    out = []
    for group in groups.values():
        group.sort(key=richness, reverse=True)
        keep = group[0]
        for other in group[1:]:
            for n, c in other["buttons"].items():
                add_button(keep["buttons"], n, c)
            stats["deduped_identical_codeset"] += 1
        out.append(keep)
    return out

def dedupe_subset(remotes):
    """Drop a remote whose normalized name->code map is a subset of a richer
    same brand+type remote (wizard would only ever re-try the same codes)."""
    groups = collections.defaultdict(list)
    for r in remotes:
        groups[(brand_key(r["brand"]), r["type"])].append(r)
    out = []
    for group in groups.values():
        group.sort(key=lambda r: -len(r["buttons"]))
        kept_maps = []
        for r in group:
            m = {(norm(n), code_sig(c)) for n, c in r["buttons"].items()}
            if any(m <= km for km in kept_maps):
                stats["deduped_subset"] += 1; continue
            kept_maps.append(m); out.append(r)
    return out

def drop_raw_dupes_of_parsed(remotes):
    """Drop RAW-heavy converted remotes that duplicate a parsed remote of the
    same brand+type (same model, or >=90% of its button names covered)."""
    parsed = collections.defaultdict(list)
    for r in remotes:
        if raw_frac(r) <= 0.3:
            parsed[(brand_key(r["brand"]), r["type"])].append(r)
    out = []
    for r in remotes:
        drop = False
        if raw_frac(r) >= 0.7 and r["_src"] in ("ir-plus", "pronto"):
            names = {norm(n) for n in r["buttons"]}
            for p in parsed.get((brand_key(r["brand"]), r["type"]), []):
                pnames = {norm(n) for n in p["buttons"]}
                cover = len(names & pnames) / max(1, len(names))
                if (model_key(p) == model_key(r) and cover >= 0.6) or cover >= 0.9:
                    if len(p["buttons"]) >= 0.8 * len(r["buttons"]):
                        drop = True; break
        if drop:
            stats["dropped_raw_dupe_of_parsed"] += 1
        else:
            out.append(r)
    return out

MAX_BUTTONS = 200   # exhaustive code tables (Yamaha 2.3k) are unusable in UI
def cap_raw(remotes, cap):
    out = copy.deepcopy(remotes)
    for r in out:
        raw_names = [n for n, c in r["buttons"].items() if c[0] == "RAW"]
        if len(raw_names) > cap:
            raw_names.sort(key=lambda n: (-button_priority(n), n.lower()))
            for n in raw_names[cap:]:
                del r["buttons"][n]
        if len(r["buttons"]) > MAX_BUTTONS:
            keep = set(sorted(r["buttons"],
                              key=lambda n: -button_priority(n))[:MAX_BUTTONS])
            r["buttons"] = {n: c for n, c in r["buttons"].items() if n in keep}
    return out

def rank_score(r):
    b = r["buttons"]
    s = 0
    if has(b, POWER): s += 40
    if has(b, VOLUP): s += 20
    if has(b, VOLDN): s += 20
    if has(b, MUTE): s += 20
    if has(b, INPUT): s += 20
    if has(b, CHUP | CHDN): s += 8
    if has(b, NAV): s += 8
    s += min(len(b), 45)
    s += 10 * (1 - raw_frac(r))
    s += SRC_RANK.get(r["_src"], 0) * 2
    if re.search(r"unknown|codeset|generic", r["model"], re.I): s -= 6
    if re.search(r"service|factory|hotel", r["model"], re.I): s -= 25
    if re.fullmatch(r"[A-Za-z ]+ -?\d+,-?\d+", r["model"]): s -= 8  # probono generic
    return s

def serialize(remotes):
    clean = [{"brand": r["brand"], "model": r["model"], "type": r["type"],
              "buttons": r["buttons"]} for r in remotes]
    payload = {"source": "Flipper-IRDB curated+IR_Plus+Pronto, probonopd-irdb",
               "remotes": clean}
    return json.dumps(payload, separators=(",", ":"), ensure_ascii=False).encode()

def summarize(label, remotes):
    by_type = collections.Counter(r["type"] for r in remotes)
    brands = {r["brand"] for r in remotes}
    tv_brands = {r["brand"] for r in remotes if r["type"] == "TV"}
    print(f"{label}: {len(remotes)} remotes, {len(brands)} brands, "
          f"{len(tv_brands)} TV brands")
    print(f"  by type: " + ", ".join(f"{t}={by_type.get(t,0)}" for t in TYPES))
    return by_type, brands, tv_brands

def main():
    os.makedirs(ASSETS, exist_ok=True)
    if os.path.exists(OUT) and not os.path.exists(BACKUP):
        shutil.copy2(OUT, BACKUP); print(f"backed up old DB -> {BACKUP}")
    before = []
    if os.path.exists(BACKUP):
        before = json.load(open(BACKUP))["remotes"]
        summarize("BEFORE (v2 backup)", before)

    remotes = []
    collect_flipper_curated(remotes)
    collect_flipper_converted(remotes, "IR_Plus", "ir-plus")
    collect_flipper_converted(remotes, "Pronto", "pronto")
    collect_probono(remotes)
    print(f"collected {len(remotes)} candidate remotes")
    normalize_brands(remotes)

    kept = []
    for r in remotes:
        if brand_key(r["brand"]) in ("example", "test"):
            stats["dropped_test_fixture"] += 1; continue
        if len(r["buttons"]) >= 2 or (len(r["buttons"]) == 1 and has(r["buttons"], POWER)):
            kept.append(r)
        else:
            stats["dropped_too_few_buttons"] += 1
    remotes = kept
    print(f"after >=2 buttons (or Power-only): {len(remotes)}")

    remotes = merge_same_model(remotes);  print(f"after same-model merge: {len(remotes)}")
    remotes = dedupe_identical(remotes);  print(f"after identical-code-set dedupe: {len(remotes)}")
    remotes = dedupe_subset(remotes);     print(f"after subset dedupe: {len(remotes)}")
    remotes = drop_raw_dupes_of_parsed(remotes)
    print(f"after RAW-dupe-of-parsed drop: {len(remotes)}")

    # rank within brand+type; DB order = brand, type, rank (stable in app)
    remotes.sort(key=lambda r: (r["brand"].lower(), TYPE_ORDER[r["type"]],
                                -rank_score(r), -len(r["buttons"]), r["model"].lower()))

    chosen, blob, gz = None, None, None
    for cap in RAW_CAPS:
        cand = cap_raw(remotes, cap)
        blob = serialize(cand)
        gz = len(gzip.compress(blob, 9))
        print(f"RAW cap {cap}/remote: json {len(blob)/1e6:.2f} MB, gz {gz/1e6:.2f} MB")
        chosen = cand
        if gz <= GZ_TARGET:
            break
    remotes = chosen
    raw_buttons = sum(1 for r in remotes for c in r["buttons"].values() if c[0] == "RAW")
    total_buttons = sum(len(r["buttons"]) for r in remotes)
    print(f"buttons: {total_buttons} total, {raw_buttons} RAW, "
          f"{total_buttons - raw_buttons} parsed")

    # --- validation ---
    errors = []
    protos = collections.Counter()
    for r in remotes:
        if r["type"] not in TYPES: errors.append(f"bad type {r['type']}")
        if not r["brand"] or not r["model"]: errors.append("empty brand/model")
        for name, c in r["buttons"].items():
            protos[c[0]] += 1
            if c[0] not in SUPPORTED: errors.append(f"unsupported proto {c[0]}")
            elif c[0] == "RAW":
                if not (15000 <= c[1] <= 70000) or len(c[2]) > RAW_MAX_LEN \
                        or sum(c[2]) >= RAW_MAX_SUM_US or any(t <= 0 for t in c[2]):
                    errors.append(f"bad RAW {r['brand']} {name}")
            elif not (isinstance(c[1], int) and isinstance(c[2], int)
                      and c[1] >= 0 and c[2] >= 0):
                errors.append(f"bad addr/cmd {r['brand']} {name} {c}")
    if errors:
        print("VALIDATION FAILED:", collections.Counter(errors).most_common(10))
        sys.exit(1)
    print("validation: OK (types, protocols, RAW bounds, addr/cmd)")
    print("protocols:", ", ".join(f"{p}={n}" for p, n in protos.most_common()))
    if dropped_protos:
        print("dropped unsupported protocols:", dict(dropped_protos))

    summarize("AFTER (v3)", remotes)
    print("\nnamed TV brand check (TV remotes / best single remote has "
          "Power Vol+ Vol- Mute Input):")
    for name in NAMED_TV_CHECK:
        tvs = [r for r in remotes if r["type"] == "TV"
               and brand_key(r["brand"]) == brand_key(name)]
        any_type = sum(1 for r in remotes if brand_key(r["brand"]) == brand_key(name))
        if not tvs:
            print(f"  {name}: NO TV remote ({any_type} remotes other types)")
            continue
        best = max(tvs, key=rank_score)
        flags = "".join("Y" if has(best["buttons"], a) else "-"
                        for a in (POWER, VOLUP, VOLDN, MUTE, INPUT))
        union = "".join("Y" if any(has(r["buttons"], a) for r in tvs) else "-"
                        for a in (POWER, VOLUP, VOLDN, MUTE, INPUT))
        print(f"  {name}: {len(tvs)} TV remotes, best={flags} union={union} "
              f"best model={best['model']!r} ({len(best['buttons'])} btns)")
    tv_brands = sorted({r["brand"] for r in remotes if r["type"] == "TV"},
                       key=str.lower)
    print(f"\nTV brands ({len(tv_brands)}): {', '.join(tv_brands)}")
    print("\nstats:", dict(sorted(stats.items())))

    tmp = OUT + ".tmp"
    with open(tmp, "wb") as f:
        f.write(blob)
    os.replace(tmp, OUT)
    print(f"\nwrote {OUT}: {len(blob)/1e6:.2f} MB json, {gz/1e6:.2f} MB gz "
          f"(target < {GZ_TARGET/1e6:.0f} MB)")

if __name__ == "__main__":
    main()
