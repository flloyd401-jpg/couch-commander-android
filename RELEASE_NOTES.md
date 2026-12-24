# Couch Commander Android v7.8

Universal remote for Android: 8,230 built-in IR remotes (1,669 brands) plus online Harmony archive search, Smart TVs over Wi-Fi (Roku, LG webOS, Samsung, Fire TV, Android/Google TV - no IR blaster needed), 7 smart-light brands with segment painting and 14 animated themes, streaming launch/search, rooms with inline controls, home-screen widgets (zero polling), OLED/light/dark themes with RGB accent wheel, USB-C/audio IR dongles. Runs on Android 4.4+.

New in 7.8: aggressive TV wake. v7.7's single Wake-on-LAN burst + one PowerOn keypress still didn't wake a Hisense Roku from another room even with Fast TV start ON. Wake is now a full sequence: probe the saved IP, SSDP-rediscover to refresh a stale IP/MAC (matched by serial, MAC, then TV name), repeated Wake-on-LAN bursts (global + subnet broadcast + unicast, ports 9 and 7), Roku ECP keypress/PowerOn, keypress/Home and launch/tvinput.hdmi1, then a 15-second probe loop that only claims success when the network confirms the TV is on - otherwise the IR fallback fires. Every stage is logged in Settings > Power state check, which now has a per-TV "Wake test" button showing exactly what answered and what didn't. Widgets run the same sequence. Tip: on Roku TVs also set Settings > System > Advanced system settings > Control by mobile apps to Permissive.

New in 7.7: linked TVs power on over the network first (Roku PowerOn + WoL, Fire/Android ADB wake + WoL, LG WoL, Samsung WoL/key), IR only as fallback.

Install: download the APK asset below and open it (allow install from your browser/file manager). Updates must be signed with the same key as your installed copy.
