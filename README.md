# Couch Commander - Universal Remote

Latest: v7.51 -- MSmartHome linking survives the one-sign-in-at-a-time clash: if the SmartHome app signs itself back in mid-link and Midea answers 40002 ("user token not exist"), Couch Commander now re-signs in automatically and retries the appliance list / token fetch (up to 3 attempts), instead of failing with a misleading check-your-password message -- the sign-in had actually succeeded. Leave the SmartHome app closed while linking. Regional masUrl query parts are now preserved like the reference client. Includes v7.50 Midea humidifier/dehumidifier local control, v7.49 humidifier-card fix, v7.48 lazy code-database index, v7.47 PackageInstaller-session update installs, v7.45 smart humidifiers/dehumidifiers and v7.44 every remote category. 22,501 built-in IR remotes / 3,009 brands / 489,463 button codes. Runs on Android 4.4+.

Universal IR remote for HONOR Magic8 Pro (any Android phone with an IR blaster).
UI modeled on HONOR Smart Remote / MagicOS (light theme, #256FFF accent, device
grid, brand search, test-key wizard) with original code and artwork.

## Install
1. Copy `tookus-ir-remote.apk` to the phone and tap it.
2. Allow "install unknown apps" for your file manager/browser when prompted.
3. Open **Smart Remote**. Home screen shows whether the IR blaster is detected.

## Use
- **Add device** → pick type (TV, Soundbar, Air conditioner, Fan, Cable box,
  DVD/Blu-ray, Projector, Receiver, Streaming, Light, Heater, Speaker, Other)
  → search brand → **Test**.
- **Test wizard**: nothing is transmitted until you press **Send Power**
  (then Send Vol+/Vol−, Mute, Input; Temp+/− for AC, Speed for fans).
  After sending, tap **YES** if it responded or **NO** to move to the next
  candidate code set for that same function (again, nothing sends until you
  press Send). **Send again** re-blasts. Nothing is saved until you confirm
  the device name at the end.
- **Online search**: "Harmony archive" searches ~278,000 devices / 7,908
  manufacturers (Logitech Harmony IR archive, CC0) by brand + model and loads
  that exact model's codes. "Search online database" also pulls Flipper-IRDB.
- Remote pads adapt per type: volume up/down rocker (channel rocker on TV),
  D-pad/OK, numbers on TV/cable, AC temp/mode/fan/swing, fan speed/oscillate.
  Soundbars/receivers get an **EQ** submenu for Bass & Treble + presets.
- **All buttons** shows every button in the code set. Long-press a device on
  the home screen to rename/delete. Red power button on each home card blasts Power without opening the remote. Gear (top right) opens Settings: Light/Dark/OLED (true black, battery-saving on OLED screens)/System theme, full RGB accent color wheel (drag anywhere with live preview + clear selection marker; color commits app-wide when you lift your finger, brightness slider likewise, hex/RGB readout, preset quick picks, reset to default blue; auto contrast text), button size (Compact/Comfortable/Large), haptic feedback and button sound toggles — all saved and applied instantly.

## Hauser Android TV (v7.22-v7.24)
Hauser walks 88 candidate IR sets (v7.23), synthesized CVTE/MStar chassis
sets first (00BF / 00F7 / 08F7 / 8890 / 0707 headers), then OEM
clones. None confirmed yet on the tester's set; v7.24 adds Android TV
code pairing as the network path. Smart TV discovery probes the Android TV Remote service
(6466/6467) as well as ADB/Cast/mDNS/SSDP, and pairing errors
distinguish "TV found, debugging off" from "nothing answered".

## Circular D-pad (v7.21)
Every pad (IR and Smart TV) uses a circular Roku-style D-pad: one disc
with four quadrant direction zones around an accent OK center, replacing
the tall stacked arrows. Compact height, big thumb targets, pressed-zone
highlight, drawn triangles (no font glyphs). VOL/CH rockers are wider and
shorter to match.

## Roku power state (v7.19)
Roku power is read from device-info power-mode plus active-app,
matching the Vita edition: PowerOn with a real app/Home/input or a
visible screensaver = On (green, controllable; power tap turns it
off); Ready/DisplayOff/Headless/Suspend = Off (red) even though
ECP still replies, so a screen-off Roku never shows false On;
PowerOn with a blank/power-saver active-app = Off/wakeable.
Power-off verification treats a visible screensaver as still on;
wake confirmation still requires a real app/Home after Home +
PowerOn. Settings > Updates shows the current version and a
What's new in 7.22 line.

## LAN first for known Smart TVs (v7.16)
Linked IR remotes (and embedded smart links) send every command
with a LAN equivalent over the network first -- volume, mute,
channel, D-pad, OK, back, home, menu, input, info, guide,
play/pause/stop, next/prev as ff/rew, digits (number pad and
All buttons included via canonical button names) -- with IR only
as fallback when LAN doesn't answer. Capability is checked
against each platform's real key map (SmartTvProtocol.lanAction);
no-LAN-equivalent functions (Bass/Treble, presets, fan/AC) stay
IR-only. Power was LAN-first since v7.7. A throttled toast names
the carrying path in-app and from widgets; LAN keys run serially
so rapid taps keep order. Wizard testing still blasts IR.
Roku Input over LAN jumps to HDMI 1 (no ECP input-cycle key).

## TV screen grab (v7.15, moved to bottom v7.17)
Smart TV pads (and IR pads linked to a Smart TV) show a TV screen card
at the bottom of the pad, below the controls and streaming section:
Fire TV / Android TV get a real ADB screenshot, LG webOS uses SSAP
executeOneShot where the set allows it, Roku shows open app + playback
state + app icon (retail Roku has no screenshot API), and Samsung shows
an honest no-capture note (Tizen remote API has no capture call).
Protected video may capture black.

## Database & protocols
- Built-in (v3): 22,501 remotes / 3,009 brands / 751 TV brands / 122 air-purifier brands / 489,463 button codes from Flipper-IRDB (curated + IR_Plus + Pronto conversions) and probonopd/irdb (JP1). 50 types: TV 3,367, Other 2,831, Receiver 1,121, Cable Box 775, DVD 722, Air Purifier 607, Light 546, AC 459, Fan 443, Projector 424, Speaker 425, Soundbar 419, Blu-ray 416, HDMI Switch 402, Streaming 389, Heater 370, Satellite Box 356, Exercise 349, VCR 340, Humidifier 323, Camera 325, Fireplace 308, Radio 313, Ceiling Fan 302, Toy 304, Kitchen 288, Car Stereo 288, Massage Chair 288, Air Cooler 285, Diffuser 284, Robot Vacuum 278, Range Hood 279, Amplifier 256, Dehumidifier 256, Projector Screen 256, Bidet 252, Pool & Spa 241, Turntable 242, Game Console 234, Aquarium 226, CD Player 223, Laundry 201, Electric Blanket 201, Clock 200, Refrigerator 189, Cassette 187, Garage & Gate 171, Pet 126, Blinds & Curtains 124. v7.44 (tools/add_everything_else.py) reclassified 448 real sets out of Other/Heater/Fan into 26 of the new types and added 3 labelled candidate tries for every listed remote brand with no real set in all 35 new types plus AC/Fan/Heater/Light/Speaker/Soundbar/Receiver/Projector/Streaming/Cable Box/DVD/Blu-ray (TV and Air Purifier already done); many newer devices are RF/app/Bluetooth-only and may not answer IR. Gzipped asset ~5.6 MB. v7.43 (tools/add_air_purifiers.py) moved 16 real purifier sets (Winix/Rabbit Air/Prime3/3M/Shark/Blueair/Dyson Purifier/IQAir) from Fan/Other into the new Air Purifier type, added Asept-Air LIFE CELL 1550 with 26 candidate tries (no published Asept-Air codes exist; clones of real purifier/fan sets, wizard walks them), and 5 candidate sets each for 113 more purifier brands that ship a remote (many newer models are app/RF-only and may not answer IR -- labelled candidate). Gzipped asset ~2.9 MB. v7.20 added Hauser (11 candidate sets; v7.22 expanded to 39, v7.23 to 88; v7.26 leads with Smart Tech shared-remote sets and adds Smart Tech brand, v7.28 reorders tries + carrier variants for 98 Hauser / 18 Smart Tech sets, tools/add_smart_tech.py + tools/reorder_smart_tech.py) plus 282 more TV brands x 5 candidate OEM sets (tools/add_hauser.py, tools/expand_tv_brands.py) for white-label brands absent from all source DBs.
  AC 161, Fan 161, Projector 126, Receiver 103, Cable Box 48, DVD 30,
  Blu-ray 53, Streaming 26, Light 168, Heater 36, Speaker 78).
  Includes Hisense HS215 soundbar (NEC addr 0x04: Power 0x20, Mute 0x21,
  Vol+ 0x22, Vol− 0x23, Input 0x24).
- Encoders: NEC, NECext, Samsung32, Sony SIRC 12/15/20, RC5/RC5X, RC6,
  Kaseikyo (Panasonic), plus raw timings (many AC/fan codes).
- IR driven via Android `ConsumerIrManager` (`TRANSMIT_IR` permission) — the
  same public API HONOR's app declares, plus their private
  `SELFBUILD_IR_SERVICE` which third-party apps can't use.

## Limitations (honest)
- Phones can **send** IR but have no IR receiver, so the phone cannot learn
  codes by pointing an old remote at it. Database search + test wizard is the
  substitute. (HONOR's app has a learn screen, but it relies on their private
  IR service/hardware path.)
- AC remotes send long state frames (temp+mode+fan in one blast); exact model
  match matters. Temp buttons try exact-temp codes, else Temp+/−.
- Not tested on Justin's actual Magic8 Pro / soundbar yet — first real test is
  the wizard against the Hisense soundbar.
- Debug-signed APK (fine for personal install; not Play Store).

## Build
`bash build.sh` — aapt2 + javac + d8 + zipalign + apksigner, no Gradle.
Needs JDK 17 + Android build-tools 34 / platform 34 under `~/workspace/tools`.
Encoder tests: `tools/TestEncoder.java`. DB rebuild: `tools/build_db.py`
(from a Flipper-IRDB checkout at /tmp/Flipper-IRDB).

## What was mirrored from HONOR Smart Remote APK (v17.0.0.206) vs rewritten
Inspected (not copied): manifest, resource/layout names + layout structure,
theme colors, assets listing, code-database schema/coverage stats.
Mirrored (behavior/design reference, original implementation):
- Screen flow: main device list → device-type grid → brand list/search →
  test-key wizard → save device → per-type control panel → expand/all keys.
- Layout structure: TV pad = top row of 3 round buttons, VOL + CH rockers,
  D-pad, scrollable extras; AC panel = big temp readout + mode/fan rows;
  test screen = toolbar, big key button, guide text, YES/NO-style buttons.
- MagicOS look: light grey background, white rounded cards, accent #256FFF,
  red power, clean sans, "Smart Remote" naming.
- IR approach: `TRANSMIT_IR` + `ConsumerIrManager.transmit(carrier, pattern)`,
  ~38kHz default carriers, per-remote frequency (their DB: mostly 38000,
  some 36000/40000 — same distribution in ours).
- Database shape: device type → brand → remote code sets → named function
  keys, ranked candidates tested in order (their RcTestKey idea = our wizard).
Rewritten / not reused, and why:
- No dex/code, no KooKong SDK (`libkksdk.so`), no artwork/layout XML copied —
  proprietary; our Java + drawn icons are original.
- Their 33MB `data.db` (10,963 remotes / 325,492 keys, KooKong-licensed) not
  bundled; ours uses open Flipper-IRDB (1,489 remotes) + online Flipper-IRDB
  search, which adds soundbars/receivers/streaming they lack and the Hisense
  HS215 soundbar set Justin needs.
- Their private `SELFBUILD_IR_SERVICE` + learn-key flow can't be used by a
  third-party app; we use the public IR API + database test wizard instead.
- Added per Justin: online search, EQ (Bass/Treble) submenu, volume rocker
  without Bass beside it, Comcast-style icon, no manual code-entry UI.

## Smart lights (v4.2)
Add device → Smart light → brand picker. Unified home cards + control screen
(power/brightness/RGB wheel/white temp, rename/delete, state polling).
v7.33 every-bulb catalog: BulbProtocol.CATALOG (60+ brands/apps) routes direct-local, Tuya white-label, Hubspace, Zigbee-via-Hue and cloud-only (Google Home) brands honestly; new local engines Kasa/Shelly/WLED/MagicHome/Elgato/Tasmota in BulbProtocol.java, tests tools/TestBulbs.java; Vita parity docs/vita-bulb-parity.md.
Providers: Govee LAN UDP 4001/4002/4003 (LAN Control per light) + Govee cloud
API key (encrypted at rest); Philips Hue Bridge v1 REST link-button pairing;
WiZ UDP 38899; LIFX binary UDP 56700; Yeelight TCP 55443 (LAN Control);
Nanoleaf HTTP 16021 hold-power token pairing; Razer Chroma via PC Synapse
Chroma SDK REST :54235 (no direct phone/cloud API exists; firewall/portproxy
may be needed). Protocols in GoveeProtocol.java / SmartLightProtocol.java,
tests in tools/TestSmartLights.java.

Segmented sections (v4.2): Govee H619A 20 sections via LAN razer/DreamView streaming (enable+frame, no cloud key), other Govee via LAN ptReal or cloud segmentedColorRgb+gradientToggle; LIFX multizone 501/502/511; Nanoleaf per-panel static effect; Hue gradient points via CLIP v2; WiZ dual-zone center/ring; Razer ChromaLink 5-zone CHROMA_CUSTOM; Yeelight single-zone (noted in-app). Segment bar + wheel/presets + Rainbow/Sunset/Ocean/Fire gradients, persisted.

## Scenes & themes (v4.3)
Govee Share Space (user-shared DIY effects) has NO public API/feed — it can
only be browsed inside Govee Home, and favorited shared scenes reportedly
often don't appear in the developer API at all. Implemented instead:
14 built-in animated themes (Christmas, Halloween, July 4th, Valentine,
Rainbow Flow, Ocean Waves, Sunset Glow, Aurora, Party, Game Room, Fireplace,
Movie Night, Candy, Ice) rendered as segment frames (flow/chase/pulse/
twinkle/alternate/static; LAN razer streaming ~7fps on H619A, cloud throttled),
custom theme save/apply/delete (section colors + animation), shareable
CC-THEME1: theme codes (long-press copy, Import code paste), and real Govee
cloud scenes when an API key is saved: POST /device/scenes (dynamic
lightScene {id,paramId}) + /device/diy-scenes (DIY diyScene numeric id),
applied via /device/control dynamic_scene. DIY = scenes created/saved in
Govee Home; Share Space favorites appear only if Govee exposes them as DIY.

## USB dongle + audio IR, streaming launch/search (v4.6)
IR output (Settings): Auto (built-in -> USB dongle), Built-in, USB,
Audio 1-LED, Audio 2-LED anti-phase (48kHz PCM, carrier/2 sine rectified
by the LED pair; max media volume). Supported USB dongles are the two
families with a documented/reverse-engineered bulk protocol: Tiqiaa /
ZaZaRemote / Tview (VID 10C4 or 045E, PID 8468, "ST...EN" frames) and
ElkSmart / Ocrustar D552/D226 (VID 045C, identify + dictionary/Huffman
compression). Other dongles are vendor-app-locked. USB permission flow +
USB_DEVICE_ATTACHED filter; phone needs USB host/OTG.
Streaming: TV/Streaming pads get a Streaming card. Link the TV over Wi-Fi
(SSDP discovery + manual IP; platform guess from brand): Roku ECP :8060
(launch by installed-app match, global /search/browse, Lit_ typing),
Samsung Tizen (REST :8001 launch, WS :8002 token pairing, KEY_SEARCH;
no typed search API), LG webOS SSAP WS :3001/:3000 (register prompt,
launcher/launch, ime/insertText), Android TV/Google TV + Fire TV via ADB
:5555 (RSA auth, monkey launch, VIEW deep-link search URLs; needs ADB
debugging on + Allow prompt). Services: Netflix, Disney+, Hulu, Max,
Prime Video, YouTube, Discovery+, Paramount+, Peacock, Apple TV+.
Search bar -> "Search on TV (all apps)" or "Play on <service>".
Tokens stored encrypted (AndroidKeyStore AES-GCM). Protocols in
DongleProtocol.java / StreamingProtocol.java, tests
tools/TestDongleStreaming.java (51 checks).

ADB AUTH fix (v4.8): adbd verifies with RSA_verify(NID_sha1, token, 20) --
the 20-byte token IS the SHA-1 digest in the PKCS#1 v1.5 DigestInfo, it is
not hashed again. v4.6/v4.7 used Java SHA1withRSA (hashes the token a second
time), so signature auth could never succeed against a trusted key and Fire
TV showed "Allow USB debugging?" on every launch despite "always allow"
(v4.7's stable-key fix was necessary but not sufficient). v4.8 builds the
encoded message manually (00 01 FF.. 00 DigestInfo token) + raw RSA private
exponentiation (StreamingProtocol.adbSignToken). Settings -> Android TV /
Fire TV (ADB) shows the key fingerprint (SHA-256 short, must stay stable),
last-connection auth result, and a Reset ADB identity button.
TestDongleStreaming now 72 checks incl. old-signature-rejected regression.
TV discovery (v4.8): "Find TVs on my Wi-Fi" runs three methods in parallel
under a multicast lock with progress text: SSDP M-SEARCH (roku:ecp, DIAL,
MediaRenderer, ssdp:all), mDNS PTR queries (_amzn-wplay._tcp Fire TV,
_androidtvremote2._tcp Android/Google TV, _googlecast._tcp, _roku._tcp),
and a /24 subnet port scan (64 threads, 250ms probes: ADB 5555, Roku ECP
8060 + /query/device-info name, Samsung 8001 + /api/v2/ name, LG 3000).
Merged by IP, specific platform beats generic ADB; manual IP remains.

ADB AUTH fix (v4.9): v4.8's manual DigestInfo prefix ended 04 10 -- the
OCTET STRING length must be 04 14 (20-byte SHA-1 digest). adbd's strict
RSA_verify rejected every signature, so the Allow prompt kept returning
even for an always-allowed key; self-consistent unit tests passed because
adbVerifyToken compared against the same wrong prefix. Verified externally
with OpenSSL: 04 14 signature verifies, 04 10 fails. Tests now assert the
exact prefix bytes. Settings fingerprint is now the MD5 of the decoded
524-byte binary key struct -- identical value/format to the TV prompt --
plus a timestamped handshake step log. Keypair stored as one combined
secret (synchronized, legacy migrated), and the authenticated ADB
connection is kept alive per TV and reused, reconnecting once on failure.
TestDongleStreaming now 92 checks.

## Polish pass (v5.0)
Large-font-scale fixes: all buttons auto-shrink labels (API 26+ autosize,
9sp floor; pre-26 scaled fallback), titles shrink-to-fit instead of
ellipsizing, segmented controls wrap to two rows (theme 2+2, IR output
3+2), streaming grid drops to 2 columns above fontScale 1.15, search
field autosizes. Diagnostics (dongle VID/PID, ADB fingerprint/handshake
log, reset identity) hidden behind Settings → Advanced diagnostics
(hidden by default). EQ screen distinguishes steppers vs presets and
dims missing +/- codes. Fan pad vertically centered with fan icon and
extra functions surfaced (Light/Breeze/Sleep/Natural/Rotate/Swing/
Direction/Ion when present). Hold-and-drag device/light cards to reorder (lift + shadow/accent edge,
neighbours animate aside, edge auto-scroll, drop persists; v5.4).
v5.5: lifted card outline/shadow no longer clipped at the sides —
root/ScrollView/list containers unclip children (clipChildren +
clipToPadding false) and side padding has a 20dp floor, so the full
accent outline stays visible while dragging.
Hold-and-release (or TalkBack long-press): Rename, Move up, Move down,
Delete. Tests: tools/TestReorder.java. Settings → Backup: export/import
JSON via system file picker (devices, lights, custom themes, settings;
Replace or Merge with dedupe; tokens/API keys/ADB identity never
exported — re-pair after import). Tests: tools/TestPolish.java.

## Hero header (v5.1)
Home header Variant A (Justin-approved): big buddy icon (rounded, accent
ring, slight tilt) + stacked "Couch" (ink) / "Commander" (accent gradient
+ glow) in sans-serif-black bold italic, "UNIVERSAL REMOTE" tagline pill,
gear top-right. Follows accent color and Light/Dark/OLED theme; title
auto-shrinks (FitTextView seeds max size before autosize so wrap-content
titles don't stay at the 14sp default). Screenshots:
ir-remote-screenshots-v2/26-home-header-{oled,light}.png
(make_screenshots_v14.py, mock renders).

## Universal text fit (v5.2)
v5.1 hero header clipped on Justin's HONOR at large font ("Commander" ->
"Comman", tagline pill and "Living room sound bar" card name clipped):
Android autosize stops shrinking at its configured minimum, which can
still be too wide. FitTextView no longer uses autosize — it measures the
text with Paint at max size (scaledDensity, so fontScale included),
reserves letter-spacing + italic/shadow overhang + fixed padding, and
scales size by exactly avail/measured (TextFit.java, pure math).
Refits on every size change. Hero buddy/gear/title-max derive from
screen width (buddy 60-80dp, gear 48dp, title max 26-38sp); "Couch"
matches the fitted "Commander" size. Card names, light names, pad/light
header titles use the same deterministic fit with full-width bounds.
Tests: tools/TestTextFit.java simulates 320-480dp x fontScale 1.0-1.5 x
button-size scales for hero/tagline/card/pad — all fit. Screenshot:
ir-remote-screenshots-v2/27-home-header-fit-oled.png
(make_screenshots_v15.py, mock render).

## Smart TVs as first-class devices (v5.3, no IR blaster needed)
Add device → **Smart TVs** (first tile, "no blaster needed" badge; IR path
unchanged and coexists). Platform picker ordered Roku / LG webOS / Fire TV /
Android TV-Google TV / Samsung, existing Wi-Fi discovery (SSDP + mDNS +
subnet scan), pairing, manual IP. Saved as a home device (rename/reorder/
delete/backup like IR remotes) with red network-power button.
Full network pad: Power/Input/Mute, VOL+CH rockers, D-pad/OK,
Back/Home/Menu/Info/Guide, Rew/Play/Pause/FF/Stop, number pad, phone
keyboard text entry (Roku Lit_, LG insertText, ADB input text; Samsung has
no typing API), streaming launch + title search card, connection status
probe, "Find TV again" IP rediscovery, re-pair.
Key mappings in SmartTvProtocol.java (Roku ECP keypress, Samsung KEY_*,
ADB keyevents, LG SSAP audio/tv/media/system + pointer-input socket for
navigation), tests tools/TestSmartTv.java (137 checks).
Power: off via platform command (Roku PowerOff, Samsung KEY_POWEROFF,
LG turnOff, ADB SLEEP); on via Wake-on-LAN magic packet (MAC learned at
pairing: Roku device-info, Samsung /api/v2, LG getSystemInfo, ADB ip link)
+ platform power-on (Roku PowerOn, Samsung KEY_POWERON, ADB WAKEUP).
LG power-on is WoL-only. WoL caveats: enable Wake on LAN / network
standby in TV settings; wired Ethernet wakes most reliably; deep-sleep
Fire/Android TVs may kill ADB until woken. No-IR onboarding: home
no-blaster card + empty state promote Smart TV / smart lights / dongle.

## Rooms (v5.6)
Google Home-style rooms, fully user-created and renameable — nothing is
preset. Home shows a room selector row under the hero (All + your rooms
+ Add room, horizontal scroll). Tap a room to see only that
room's devices/lights (v6.8: no All-devices section underneath), each
device/light card expanded by default with its own controls underneath
(v6.9: IR vol/mute/input/channel/play/nav, Smart TV keys + streaming
chips, light on/off + brightness + color presets; chevron collapses;
v7.0: room direction buttons are drawn triangles like the pads, never
text glyphs — left/right triangle glyphs render as orange emoji in
HONOR's emoji font;
session-remembered; tap name/icon for the full pad; All view compact);
the All chip shows the full list. Add/edit a room:
custom name (generic suggestions like Living Room/Kitchen/Bedroom/Game
Room are optional starting points only), icon picker (sofa/kitchen/bed/
game/kids/bath/office/home drawn vectors), device+light checklist. A
device/light can be in several rooms. Hold a room chip to edit, move
left/right, power, or delete (devices stay saved); hold a device/light
and choose Rooms… to assign it. Drag-reorder inside a room permutes the
visible cards among their global slots, so the All order of everything
else is preserved (RoomsProtocol.reorderVisibleSlots). Room Power… asks
first (nothing sends until you choose Turn all on/off), then sends
sequentially: lights/Smart TVs move toward the chosen state, IR devices
get a Power toggle. Rooms persist (prefs "rooms", stable ccId per
device/light) and ride backup export/import (merge remaps members to
deduped devices, same-name rooms merge). Tests: tools/TestRooms.java.

## Home-screen widgets (v5.7)
Three resizable, reconfigurable AppWidgets (long-press a widget to
reconfigure; multiple instances can point at different devices):
- **Device widget** (2x1–4x3): pick any saved device (IR, Smart TV or
  smart light), a custom label, theme (follow app/light/dark/OLED) and
  up to 4 quick buttons (Vol +/-, Mute, Play/Pause, Ch +/-, Input,
  Home, Back, OK, light brightness 25/50/100%, Open remote). Red hero
  power button; tap the name to open that device's pad. Smart TV
  widgets get Netflix/Disney+/YouTube launch chips when tall enough.
  Size tiers: true 2x1 (narrow+short) is name-only; wide-but-short
  (~4x1) renders name + Vol-/Vol+ + power inline in one row; 4x2
  default shows the full quick-button row.
- **Room widget** (2x2+): All on / All off plus a mini device list
  (tap name = open pad, tap power = toggle that device).
- **Favorites widget** (4x2+): up to 8 one-tap power tiles.
Actions run headless via CcEngine (same IR/USB/audio, light and
Smart-TV senders as the app) without opening the app; power taps flip
the shown state optimistically and revert with a toast on failure.
Deleted devices/rooms degrade to a "tap to reconfigure" prompt.
**Battery-friendly by design: updatePeriodMillis=0 — no polling, no
alarms, no WorkManager, no wakelocks, no foreground service, and no
network in the render path.** Widgets render from cached local state
only and refresh solely on explicit events (config saved, device
renamed/deleted/reordered, room/theme changed, widget resized, tap
completed). Config model in WidgetProtocol.java, tests
tools/TestWidgets.java.

## UI animations (v6.7)
Push-over screen transitions (new screen slides in over a parallax-
drifting old screen; back reverses), home-to-home room switches
fade/rise, capped staggered card entrances, hero entrance on first
launch, press scale feedback on buttons/cards/pad keys, and dialog
fade/scale. All 200-300ms decelerate, no infinite animations (zero
idle battery cost). Toggle: Settings -> Feedback -> Animations
(default on); the system animator duration scale is always respected
(0 = reduced motion = instant). Same-screen rebuilds (theme, rename,
reorder) never slide. Policy in AnimProtocol.java, tests
tools/TestAnim.java.

## Updates (v7.1)
In-app update checking against GitHub releases: Settings → Updates
shows the current version, last-checked time, an auto-check toggle
(default on) and a **Check for updates** button. Auto-check runs once
per launch, ~40s after opening, on a background thread; it stays
quiet when up to date or offline. A newer release (tag compared
numerically, `v` prefix optional) prompts with the release notes and
**Download & install / Later / View release**; the release's `.apk`
asset downloads with progress to the app cache and installs via the
system installer (content:// URI from UpdateFileProvider — a minimal
framework-only FileProvider, since there's no AndroidX — with the
API 26+ unknown-sources permission flow handled in-app). No APK asset
= the release page opens in the browser. The repo is one constant,
`UpdateProtocol.REPO_SLUG` (`flloyd401-jpg/couch-commander-android`);
until that repo has a published release the API 404s and the check
fails gracefully (manual check says so, auto stays silent). Policy +
version compare in UpdateProtocol.java, tests tools/TestUpdate.java.

## Compatibility (v6.7)
minSdk 19 (Android 4.4 KitKat — the first release with
ConsumerIrManager), targetSdk 34 sideload / 35 Play. Framework-only
(no AndroidX); java.util.function / Map.getOrDefault / List.sort etc.
(API 24) replaced with Compat.java equivalents, lambdas desugared by
d8 --min-api 19. Guarded degradations on old Android:
- API 19-20: no ripple/elevation/outline-clip/letter-spacing/seekbar
  tints/status-bar colors (pressed-state tint + stock look instead),
  DeviceDefault theme + dialogs, legacy AudioTrack for audio IR,
  PNG widget power icon (vector is API 21+), TLS 1.2 force-enabled
  for online search/Govee cloud/Hue (root-CA age can still break some
  HTTPS on 4.4 — fails gracefully).
- API 19-22: secrets (Govee key, TV tokens, ADB identity) stored in
  app-private prefs unencrypted (AndroidKeyStore AES-GCM is API 23+);
  pairing still persists.
- API 19-25: no in-app widget pinning (long-press home screen →
  Widgets instead), vibration via legacy vibrate(), no autosize text.
- Widgets, rooms, drag reorder, Smart TVs, smart lights, USB dongle
  and backup export/import (document intents are API 19) all work.
Tablet: content width capped at 680dp and centered (home + widget
config), so Galaxy Tab-class screens don't stretch cards edge to edge.
Verified: lint NewApi clean at minSdk 19, dex contains no
java.util.function/invokedynamic, all 14 unit suites pass.

## Update prompt shows two releases (v7.2)
The update check now fetches the latest **two** GitHub releases in one
call (`GET /repos/flloyd401-jpg/couch-commander-android/releases?per_page=2`;
drafts/prereleases are skipped, as the old `/releases/latest` call did).
When an update is available the prompt is scrollable and shows
**What's new in vX** (the newest release's notes, Markdown formatted to
readable plain text — headings/bold/links stripped to text, list items
as bullets) with the **Previous release — vY** and its notes underneath,
then asks: **Download & install / Later / View release**. A manual
**Check for updates** when already up to date shows the same scrollable
dialog with the current/latest release's notes on top and the previous
release underneath (**OK / View release**). The automatic ~40s-after-
launch check still stays quiet when up to date or offline. Formatting +
latest/previous selection live in UpdateProtocol.java
(`formatReleaseNotes`, `selectReleaseIndexes`), tests
tools/TestUpdate.java.

## Home power-state display (v7.3, fixed v7.4)
Home cards show power state, like the Vita port: power button
green = on, red = off, with On/Off in the card subtitle. Smart
devices probe immediately on app open (no delay), in parallel with
fast timeouts (~1.5s connect), and each card updates as its device
answers. Smart/network devices only ever show what the network
just answered - Checking (grey) until it replies, then On/Off, or
No reply (amber) after retries; never a stored/guessed state. Probes also run on home return/resume, every 30s while on
home, and via "Refresh power states" (manual refresh toasts an
on/off/no-reply summary): Roku /query/device-info power-mode,
Samsung /api/v2/ PowerState, LG getPowerState over the paired
session (never triggers pairing), Fire/Android dumpsys
mWakefulness over a live ADB session only (never triggers an Allow
prompt), and Govee (LAN, cloud fallback when LAN is silent)/WiZ/
LIFX/Yeelight/Hue/Nanoleaf status. IR devices have no readback, so they show plain "● On" / "○ Off",
green/red, from the last toggle -
that flips on every successful Power blast (home, pad, room, or
widget; shared widget_state_ pref). Settings > Power state check
shows the last probe result per device for diagnosis.

## Network link (v7.6)
An IR TV that is also a smart TV can link to its network
counterpart: hold the device > Link network device, use the pad
banner, or accept the home suggestion card. Saved Smart TVs/lights
are scored best-match first (name/room/brand-platform, LinkProtocol,
tests tools/TestLink.java); the link screen auto-scans Wi-Fi on open
and ranks discovered TVs, with manual IP/platform as fallback.
Linked cards fetch power state from the network only (controls stay
IR), the pad offers Open network pad, and streaming uses the link.

## Network power for linked TVs (v7.7)
Linked power (home, pad, room, widget) goes over the network
first - Roku PowerOn + WoL (MAC learned from device-info),
Fire/Android ADB wake + WoL, LG WoL, Samsung WoL/key - with IR
only as fallback and a verify re-probe after waking. Fire/Android
state probes connect signature-only and never trigger Allow.

## Aggressive wake (v7.8)
A single WoL burst + one PowerOn still didn't wake a Hisense Roku
with Fast TV start ON, so wake is now a sequence: probe the saved
IP, SSDP-rediscover to refresh a stale IP/MAC (matched by serial,
MAC, then TV name), repeated Wake-on-LAN bursts (global + subnet
broadcast + unicast, ports 9 and 7), Roku ECP keypress/PowerOn,
keypress/Home (v7.13: no launch/input switch), with a 15-second probe loop
that only claims success when the network confirms PowerOn --
otherwise IR fallback fires. Every stage is logged in Settings >
Power state check, which also has a per-TV "Wake test" button.
Widgets run the same sequence. If wake still fails, the log says
why; on Roku also set Control by mobile apps to Permissive.

## Strict Roku state + fresh-probe toggle (v7.9)
Roku `power-mode` mapping is strict: only `PowerOn` is on;
`Ready`/`DisplayOff` are off even though ECP still answers, and a
missing power-mode is unknown, never assumed on. Smart cards go to
Checking on every recheck (no stale definite state retained), and a
power tap probes fresh first -- confirmed on turns off, off or
no-reply wakes -- so a stale "On" can never send PowerOff to a TV
that is already off. WoL goes to both Wi-Fi and ethernet MACs; wake
adds ECP Power toggle for Hisense sets that ignore PowerOn in Ready.
Settings > Power state check can share the full diagnostics log.

## Real device names in discovery (v7.10)

"Found on your Wi-Fi" now names devices the way they name themselves:
Chromecast / Google TV shows its Cast friendly name and model
("Bedroom TV (Chromecast with Google TV)") from the mDNS TXT record
(fn=/md=, parsed properly with DNS compression, plus a TXT follow-up
query and Cast setup info on :8008 as backup). Android TV, Fire TV and
Roku instance names, SSDP friendlyName + brand/model (LG/Samsung), and
model-name fallbacks cover the rest -- generic platform labels only
when a device truly won't identify itself.

## Roku screensaver/blank wake (v7.11)

A Roku can report `power-mode=PowerOn` while its panel is dark
(screensaver/blank). State now also queries `/query/active-app`:
PowerOn + screensaver/blank is off/wakeable, only PowerOn + a real
app is on. Wake never early-returns on PowerOn -- it always sends
Wake-on-LAN + Home + PowerOn and confirms by
active-app reporting a real app (the launch HDMI1 step added here
was removed in v7.13 -- it switched inputs on every wake); the Power toggle is only sent
when confirmed not PowerOn. Diagnostics include active-app, and
the wake log persists across launches for sharing.

## Roku verified power off (v7.12)

Power off is no longer one unverified `keypress/PowerOff`. The off
path fresh-probes (`power-mode` + `/query/active-app`, SSDP
rediscovery on no-reply), sends ECP `keypress/PowerOff`, and polls
for confirmation: power-mode leaving PowerOn (Ready/DisplayOff) or
active-app going screensaver/blank. PowerOff retries once; the
`keypress/Power` toggle fires only if still confirmed on (PowerOn +
real app), then verifies again. Unconfirmed network off falls back
to IR (linked TVs) only after every attempt is in the persisted
power diagnostics log. Same path on home, pad, rooms and widgets
(CcEngine); room/widget "all off" is an explicit target, never a
toggle that could wake a screensaver set.

## Roku wake keeps your input (v7.13)

Network power-on used to end with ECP `launch/tvinput.hdmi1`, so
Roku TVs jumped to HDMI 1 every time they were woken from the app
or a widget. Wake is now Wake-on-LAN + `keypress/Home` +
`keypress/PowerOn` only -- no launch, no input switch -- confirmed
by `power-mode=PowerOn` plus `/query/active-app` reporting a real
non-screensaver app (no active-app change required).

## IR <-> network fallback (v7.14)

Commands fall back across transports both ways on linked TVs:
IR pad send fails (missing code, no blaster/dongle, transmit
error) -> sent over the network to the linked Smart TV; Smart TV
pad/room network key or power fails -> IR equivalent blasted via
the IR remote linked to that TV. Widgets (CcEngine) mirror this.
IR has no readback, so only detectable send failures fall back --
a blast that fired into a cushion still counts as sent.
