#!/usr/bin/env python3
"""Check coverage of known TV brands in assets/irdb.json.gz."""
import gzip, json, os, re

KNOWN_TV_BRANDS = """Samsung LG Sony TCL Hisense Toshiba Philips Panasonic Sharp JVC Hitachi
Vizio Insignia Roku Amazon Element Westinghouse Onn Sceptre Seiki Changhong Konka Haier
Xiaomi Skyworth Polaroid RCA Aiwa Akai Alba Bush Goodmans Grundig Medion Tevion
Telefunken Vestel Beko Finlux Luxor SEG Orion DYON Strong Sencor Tesla OK Loewe
Metz TechniSat Thomson Brandt Saba Nordmende Dual Blaupunkt AEG Clatronic
Daewoo Funai Emerson Magnavox Sylvania Zenith GoldStar Apex Dynex Insignia
Coby Craig Curtis Haier Hiteker iLive Initial Jensen Kogan Logik Luxor
Mitchell Murphy Nikkai Noblex Philco Pioneer Proscan Sansui Sanyo Schneider
Silva Singer Supersonic Tatung Technika Venturer Viore Vu Westinghouse
Wharfedale X2 Yundai Zonda Aconatic Adler Aftron Akira Albrecht Allview
Andersson Anitech AOC Arcelik Arthur Martin ASA Asano Aspire Atec Ati
Audiovox Auna Avera AWA Axdia Bang & Olufsen Barco BenQ Blaupunkt Bose
Brandt Brontex Brunswick Bush Celcus Changhong Chimei ChiQ Chunghwa Coby
Condor Continental Edison Crown Cyberhome Daewoo Dansai Daytek Denver
Dick Smith Digihome Digiline Digimate Digistar Digitech Digitel Digiview
Dik Dyon E-Boda E-Motion Echostar Elbe Elekta Elenberg Elta Engel Enox
Epson Ergo Essentielb Euroline Evvoli Exquisit F&U Ferguson Finlux Firstline
Fisher Fluid Foehn & Hirsch Formenti Fuego Fujitsu Funai Furrion Galaxis
Gateway Gogen Goldstar Goodmans Gorenje Graetz Gran Prix Grandin Grundig
Haier Haivision Hallicrafters Hannspree Hanseatic Hantarex Harwa Hauser
Hema Hemmerson Hifivox Hikawa Hikari Hiker Hiline Hine Hisense Hitachi
Hiteker Hoher Hometech Horizon Horizont Hotel TV HP Hua Yang Hyundai
I-Joy Iiyama iLike Imperial Infiniton InFocus Ingelen Inno Hit Innolux
Innova Insignia Interbuy Iris ITT JTC JVC Kalley Karcher Kendo Kenstar
Kiano Kivi Kogan Konka Kosonic Krafter Kruger&Matz Kunft Kydos Kyocera
Lafayette Lenco Lenovo Lexibook LG Lifetec Linetech Lloyds Loewe Logik
Logitech Loncevon Lumatron Luxor LXI M-Vision Magnadyne Magnavox Manta
Marantz Mark Mastertech Matsui Maxent Medion Megasat Megastar Meister
Memorex Metz Micromax Miele Mijia Mintek Mirai Mistral Mitsubishi Mitsai
Mivar Mobiado Modis Monolith Mpio Multitech Murphy Mustang Myryad Nabo
NAD Naiko Nakamichi NEC Neovia Netgem Nevir Nexon Nikkei Noblex Nokia
Nordic Nordmende Norwood Nostalgia Novex NPG NuTek Ocosida Okano Olevia
Olivetti Omax Onida Onkyo Onn Optoma Optonica Orbegozo Orion Osaki
Oster Pacific Packard Bell Palit Panasonic Pandigital Paradox Peaq
Philco Philips Phonola Pioneer Pixma Planar Polaroid Polytron Portland
Powerpoint Prima Princeton Proline Proscan Proton Proview Pyle Q.Bell
Qilive Quasar Quelle Qumi Radiola Rainsong RCA Realme Recco Rediffusion
Reflexion Regal Revox Ricatech Roadstar Roberts Rolson Ronin Rosita
Rowa Royal Lux Saba Saisho Salora Samsung Sanyo Sceptre Schaub Lorenz
Schneider Scott Seeltech Seg Seiki Seleco Sencor Seora Sharp Shen Ying
Sheng Chia Shinco Shivaki Shogun Siemens Sigmac Silsonic Silva Singer
Sinudyne Sky Skymaster Skyworth Skyword Smart Tech Sogo Sola Solavox
Soniko Sonitron Sonix Sonoko Sony Soundmaster Sovereign Soyo Spectra
Speler SSS Starlite StarTech Strong Sumerain SunBrite Supersonic Supertech
Sylvania Symphonic Synco T+A Tandberg Tatung TCL Teac Technica Technics
Technika Technisat Techno Techwood Tecno Teinuro Teleavia Telefunken
Telemann Telesystem Telewire Televes Telex Telsky Tensai Tesla Tevion
Thomson Thorn Tivoli Tokai Tomate Topsound Toshiba Total Control Touch
Totevision TP Vision Traxdata Trevi Tristar Triumph TruTech TVS Uher
Ultimate Ultra Umax Unbranded Unicoba United Universal Urban Valor
Vantico Vector Research Vestel Vestfrost Victor Videocon Videologic
Viewpia ViewSonic Vimeo Vinverth Viore Vizio Vortex Voxson Vuescape
VuPlus Walker Walton Waltham Wards Watson Wega Weibu Wellington
Westinghouse Wharfedale White Westinghouse Wilson Windsor WinTV Wintal
Woxter X-Vision X2 Xenius Xiaomi Xoro Xtreme Yakumo Yamaha Yamakawa
Yokohama Yoshiro Yundai Zanussi Zehnder Zenith Zephyr Zonda Zox
""".split()

APP = os.path.expanduser("~/workspace/ir-remote-app")
with gzip.open(os.path.join(APP, "assets/irdb.json.gz"), "rt") as f:
    remotes = json.load(f)["remotes"]
def norm(s): return re.sub(r"[^a-z0-9]", "", s.lower())
tv = {norm(x["brand"]) for x in remotes if x["type"] == "TV"}
anyb = {norm(x["brand"]) for x in remotes}
missing_tv, missing_all = [], []
for b in dict.fromkeys(KNOWN_TV_BRANDS):
    if norm(b) not in tv:
        missing_tv.append(b)
        if norm(b) not in anyb:
            missing_all.append(b)
print(f"known list {len(set(KNOWN_TV_BRANDS))} missing-TV {len(missing_tv)} missing-entirely {len(missing_all)}")
print("MISSING ENTIRELY:", ", ".join(missing_all))
print("PRESENT BUT NO TV:", ", ".join(b for b in missing_tv if b not in missing_all))
