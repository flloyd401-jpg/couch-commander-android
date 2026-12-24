#!/usr/bin/env python3
"""Expand TV-brand coverage (v7.20, tester Hauser request follow-up).

Audit (tools/tv_brand_coverage.py) vs a 479-brand known-TV list found
hundreds of real TV brands with no TV code set in the built-in DB
(Flipper-IRDB + probonopd/irdb), and none in the Harmony archive for
white-label names like Hauser. For every listed brand with no TV row,
add candidate sets cloned from the OEM platforms such sets are built
on (Android-TV NEC, Vestel RC5, Haier NEC, Hisense NECext, TCL RCA);
the test wizard walks them and the user keeps the one the TV answers
to. Brands that already have real TV sets are untouched. Idempotent.
"""
import copy, gzip, json, os, re

APP = os.path.expanduser("~/workspace/ir-remote-app")
PATH = os.path.join(APP, "assets/irdb.json.gz")

BRANDS = [
    "Skyworth", "Alba", "Curtis", "Initial", "Mitchell", "Murphy", "Nikkai",
    "Noblex", "Silva", "Singer", "Tatung", "Wharfedale", "X2", "Yundai",
    "Zonda", "Aftron", "Albrecht", "Allview", "Andersson", "Arcelik",
    "Arthur Martin", "ASA", "Asano", "Atec", "Avera", "Axdia", "Brontex",
    "Brunswick", "Celcus", "Chimei", "ChiQ", "Chunghwa", "Condor",
    "Continental Edison", "Dansai", "Daytek", "Dick Smith", "Digiline",
    "Digimate", "Digistar", "Digitech", "Digitel", "Digiview", "E-Boda",
    "E-Motion", "Elbe", "Elekta", "Engel", "Ergo", "Euroline", "Evvoli",
    "Exquisit", "F&U", "Foehn & Hirsch", "Formenti", "Fuego", "Gorenje",
    "Graetz", "Gran Prix", "Hallicrafters", "Hanseatic", "Harwa", "Hema",
    "Hifivox", "Hikawa", "Hikari", "Hiker", "Hiline", "Hoher", "Hometech",
    "Horizon", "Horizont", "I-Joy", "iLike", "Infiniton", "Ingelen",
    "Inno Hit", "Innolux", "Interbuy", "Iris", "JTC", "Kalley", "Karcher",
    "Kenstar", "Kiano", "Kivi", "Kosonic", "Krafter", "Kruger&Matz",
    "Kunft", "Kydos", "Lafayette", "Lexibook", "Linetech", "Lloyds",
    "Lumatron", "Magnadyne", "Mastertech", "Maxent", "Megastar", "Meister",
    "Micromax", "Miele", "Mijia", "Mitsai", "Modis", "Monolith", "Mpio",
    "Multitech", "Mustang", "Nabo", "Naiko", "Neovia", "Nexon", "Nikkei",
    "Nordic", "Norwood", "Nostalgia", "Novex", "NPG", "NuTek", "Ocosida",
    "Okano", "Olivetti", "Omax", "Optonica", "Osaki", "Oster", "Pacific",
    "Packard Bell", "Palit", "Paradox", "Peaq", "Phonola", "Polytron",
    "Portland", "Powerpoint", "Prima", "Proline", "Proview", "Qilive",
    "Quelle", "Radiola", "Realme", "Recco", "Rediffusion", "Regal",
    "Ricatech", "Rolson", "Ronin", "Rosita", "Royal Lux", "Saisho",
    "Schaub Lorenz", "Seeltech", "Seora", "Shogun", "Sigmac", "Silsonic",
    "Sogo", "Sola", "Solavox", "Soniko", "Sonitron", "Sonix", "Sonoko",
    "Soundmaster", "Sovereign", "Spectra", "Speler", "SSS", "Starlite",
    "StarTech", "Sumerain", "Supertech", "Synco", "Technica", "Techwood",
    "Tecno", "Teleavia", "Thorn", "Topsound", "Tristar", "Triumph", "TVS",
    "Uher", "Unicoba", "Urban", "Valor", "Vantico", "Vector Research",
    "Vestfrost", "Victor", "Viewpia", "Vinverth", "Vortex", "Vuescape",
    "Walker", "Walton", "Wards", "Wega", "Weibu", "Wellington",
    "White Westinghouse", "Wilson", "Windsor", "Wintal", "Woxter",
    "X-Vision", "Xenius", "Xtreme", "Yokohama", "Yoshiro", "Zanussi",
    "Zephyr", "Zox",
    # present in DB but with no TV-type set:
    "Polaroid", "Luxor", "Clatronic", "Craig", "iLive", "Logik", "Sansui",
    "Supersonic", "Aconatic", "Aspire", "Auna", "Barco", "Elta", "Epson",
    "Ferguson", "Firstline", "Gateway", "HP", "Imperial", "Innova", "ITT",
    "Kyocera", "Lenovo", "Lifetec", "M-Vision", "Mintek", "Mistral",
    "Myryad", "Nakamichi", "Nokia", "Optoma", "Orbegozo", "Pandigital",
    "Princeton", "Pyle", "Roadstar", "Roberts", "Rowa", "Salora", "Scott",
    "Shinco", "Shivaki", "Smart Tech", "Tandberg", "Telemann", "Televes",
    "Telex", "Telsky", "Tensai", "Tivoli", "Tokai", "Tomate", "Trevi",
    "Umax", "Videologic", "Voxson", "Bang & Olufsen", "TP Vision",
    "VuPlus", "Traxdata", "Hemmerson", "Teinuro", "Skyword", "Qumi",
    "Rainsong", "Shen Ying", "Sheng Chia", "Hua Yang", "Dik", "Vu",
]

CANDIDATES = [
    ("Tevion", "Tevion 3221TS", "Android TV NEC"),
    ("Telefunken", "Telefunken D40F294R4CW", "Vestel-type"),
    ("Haier", "Haier L42C1180", "Haier-type"),
    ("Hisense", "Hisense EN3Y39H", "Hisense-type"),
    ("TCL", "TCL 65C635K", "TCL-type"),
]

def norm(s):
    return re.sub(r"[^a-z0-9]", "", s.lower())

with gzip.open(PATH, "rt", encoding="utf-8") as f:
    db = json.load(f)
listed = {norm(b) for b in BRANDS}
# drop prior expansion rows for idempotency
remotes = [r for r in db["remotes"]
           if not (norm(r["brand"]) in listed and " TV - try " in r["model"])]
tv_brands = {norm(r["brand"]) for r in remotes if r["type"] == "TV"}
sources = []
for brand, model, label in CANDIDATES:
    src = [r for r in remotes if r["brand"] == brand and r["model"] == model]
    assert len(src) == 1, (brand, model)
    sources.append((label, src[0]))
added_brands = []
for brand in BRANDS:
    if norm(brand) in tv_brands:
        continue
    rows = []
    for i, (label, src) in enumerate(sources, 1):
        row = copy.deepcopy(src)
        row["brand"] = brand
        row["model"] = f"{brand} TV - try {i} ({label})"
        row["type"] = "TV"
        rows.append(row)
    idx = next((i for i, r in enumerate(remotes)
                if r["brand"].lower() > brand.lower()), len(remotes))
    remotes[idx:idx] = rows
    added_brands.append(brand)
db["remotes"] = remotes
with gzip.open(PATH, "wt", encoding="utf-8", compresslevel=9) as f:
    json.dump(db, f, separators=(",", ":"), ensure_ascii=False)
print(f"added {len(added_brands)} TV brands x {len(sources)} sets; "
      f"total remotes {len(remotes)}; brands {len({norm(r['brand']) for r in remotes})}; "
      f"tv brands {len({norm(r['brand']) for r in remotes if r['type'] == 'TV'})}")
print(", ".join(added_brands))
