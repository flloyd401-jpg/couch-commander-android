# Couch Commander Android v7.7

Universal remote for Android: 8,230 built-in IR remotes (1,669 brands) plus online Harmony archive search, Smart TVs over Wi-Fi (Roku, LG webOS, Samsung, Fire TV, Android/Google TV - no IR blaster needed), 7 smart-light brands with segment painting and 14 animated themes, streaming launch/search, rooms with inline controls, home-screen widgets (zero polling), OLED/light/dark themes with RGB accent wheel, USB-C/audio IR dongles. Runs on Android 4.4+.

New in 7.7: linked TVs now power on OVER THE NETWORK. Before, a linked IR TV's Power button only blasted IR - fine in the same room, useless from the couch for the Bedroom TV (it would turn off in range but never back on). Now home card, pad, room power and widgets all send network power first: Roku PowerOn + Wake-on-LAN (MAC learned automatically), Fire/Android ADB wake + WoL, LG WoL, Samsung WoL/key, linked lights on/off. IR is only the fallback if the network doesn't answer, plus a verify re-probe after waking (one backup IR blast if the TV still isn't on). Fire/Android power-state checks now connect signature-only, so they show real On/Off without ever popping the Allow prompt. Polish: room Power button shows its full label, room chips no longer overlap while scrolling, toasts moved to the top so they don't cover + Add device, IP addresses hidden from card subtitles (still in Settings diagnostics), and Checking no longer flickers over a known state.

New in 7.6: link an IR TV to its network counterpart for real power state (auto-suggest, discovery scan, network-only Checking/On/Off/No reply).

Install: download the APK asset below and open it (allow install from your browser/file manager). Updates must be signed with the same key as your installed copy.
