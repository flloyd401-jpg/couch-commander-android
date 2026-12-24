# Vita parity notes — every smart bulb app (Android v7.33)

Justin asked for every smart bulb app, not just EcoSmart, on Android
**and** the Vita. Android v7.33 ships the full catalog
(`BulbProtocol.CATALOG`, 60+ brands/apps). This is the honest Vita
port map for the next Vita build — what ports, what cannot, and why.

## Ports cleanly to Vita (local UDP/TCP/HTTP, no sign-in)
The Vita already speaks UDP/TCP/HTTP + mbedTLS for Roku/LG/Samsung/
Fire/Govee/WiZ/Hue/Yeelight/LIFX/Nanoleaf, so these Android v7.33
engines are straight ports of the same payloads:
- TP-Link Kasa — UDP 9999 XOR-autokey JSON (discovery broadcast +
  sysinfo/control). Trivial in C.
- MagicHome/MagicLight — UDP 48899 discovery, TCP 5577 frames.
- Shelly — HTTP Gen2 `/rpc/Light.Set` + Gen1 `/light/0` fallback.
- WLED — HTTP POST `/json/state`; mDNS `_wled._tcp` discovery.
- Elgato — HTTP PUT `:9123/elgato/lights`; mDNS `_elg._tcp`.
- Tasmota — HTTP `/cm?cmnd=...`.
- Tuya/Smart Life white-labels (Merkury, Geeni, Feit, Globe Suite,
  Treatlife, Gosund, Teckin, Jinvoo, AvatarControls, Nexxt,
  Brilliant, Atomi, Lumary, Moes, Energizer, Tzumi, Sylvania WiFi,
  Cree WiFi) — discovery beacons UDP 6666/6667 listen + local
  control TCP 6668 protocol 3.3 with the local key typed once via
  sceImeDialog (AES-ECB; mbedTLS has it). Key stored in config,
  never exported.
- Zigbee bulbs (IKEA Tradfri, Innr, Sengled Zigbee, Osram/Sylvania
  Smart+, Ledvance, Gledopto, tint, Paulmann) — already work on
  Vita through a paired Hue Bridge; picker rows just route there.

## Cannot port (account/cloud, no Play services on Vita)
- Hubspace/EcoSmart/Hampton Bay/Commercial Electric/Defiant:
  Afero is cloud-only; Android signs in to Hubspace (Keycloak +
  OAuth refresh token in AndroidKeyStore). Vita has no secure
  credential store and typing a password on Vita to hold a
  long-lived cloud token in a plaintext config is a bad trade.
  Route on Vita: bulbs visible via Google Home/Matter discovery
  where they announce; control stays in Google Home/Hubspace.
  (If Justin explicitly wants it, Hubspace HTTPS via mbedTLS is
  technically possible — needs his go-ahead on credential storage.)
- Google Home account sign-in: impossible on Vita (no Play
  services; Home APIs need console project/OAuth/SDK/hub). Local
  Cast/Matter tab already shipped v01.65.
- Cloud-only apps (Sengled WiFi, Wyze, Cync/GE, Tapo, SwitchBot,
  Meross, Sonoff stock, Dirigera, Aqara, Lutron, Hive,
  SmartThings, Thread/Eve/Nanoleaf Essentials, Hue Bluetooth,
  Broadlink): no local protocol on any platform; Android shows
  them in the Google Home tab and controls via Google Home.
  Vita: same visibility via Cast/Matter/HomeKit mDNS where they
  announce, view-only, labelled honestly.

## Suggested Vita build order
1. Kasa + MagicHome discovery/control in Google Home tab
   (broadcast, like WiZ/LIFX) — biggest new local win.
2. Shelly/WLED/Elgato/Tasmota manual-IP + mDNS rows.
3. Tuya beacon listen + local-key entry + control.
4. Brand picker catalog rows routing to the above / Hue / honest
   cloud note. Mind segment-0 size (v01.65 fight): table-driven
   catalog, no float formatting.
