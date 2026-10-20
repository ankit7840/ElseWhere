# Elsewhere: Project Progress

_Last updated: 20 Oct 2026_

Elsewhere is an anonymous Android app for talking to the people and places right around you. It has two features:

- **Echoes**: notes and photos tied to a place. They stay sealed until you walk inside the unlock radius.
- **Beacons**: short-lived broadcasts sent phone to phone over Bluetooth LE. They need no internet, and anyone nearby can reply privately.

This document covers what has been built so far, how it fits together, and what is still missing.

---

## 1. Tech stack

| Area | Choice |
|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3. There are no XML layouts. |
| Navigation | Navigation Compose with type-safe `@Serializable` routes |
| Dependency injection | Hilt (KSP) |
| Images | Coil |
| Bluetooth | Android's built-in Bluetooth LE APIs, with no third-party library: advertiser, scanner, GATT server and GATT client |
| Build | AGP 8.13, Kotlin 2.0.21, compileSdk/targetSdk 36, minSdk 27 |
| Theme | Always dark ("campus at dusk"). Amber is for Echoes, teal for Beacons. |

There is a single `:app` module:

```
com.example.elsewhere
├── background/   Foreground service, notifications, which chat is on screen
├── data/         Repository interfaces
│   ├── ble/      Real Bluetooth Beacons: protocol, GATT session, owner-side chats
│   └── fake/     In-memory Echoes and simulated Beacons
├── di/           Hilt module (fake/real switch)
├── domain/model  Beacon.kt, Echo.kt
└── ui/           welcome, map, echo, nearby, create, beacon, footprint, components, permissions, navigation, theme
```

---

## 2. App flow

```
Welcome (phone number) ──► Map ─┬─ tap pin → SpotSheet → "Read them" → Spot Echoes
                                └─ "Beacons nearby" chip → Nearby

Bottom tabs:  Map │ Nearby │ Create │ Footprint

Nearby ── Reply ──► Private chat (replier side)
Create ── Echo  ──► Post → Footprint
       └─ Beacon ─► Go live → Live Beacon ── Replies list ──► Private chat (owner side)

Notification tap ──► the chat it's about, or Live Beacon
```

- Bluetooth screens (the Beacon form, Nearby and the reply chat) are wrapped in **BluetoothGate**. It checks in order that Bluetooth LE is supported, that the Nearby devices permission is granted (location on Android 11 and older), and that Bluetooth is turned on.
- On Android 13 and newer, Live Beacon and the reply chat ask for notification permission once.

---

## 3. What's done

### Milestone 1: MVP foundations and Bluetooth Beacons (commit `e1bc0a2`)
- **Navigation:** the full screen set, a bottom tab bar, and the dark theme with custom fonts.
- **Echoes**, backed by fake in-memory data:
  - Map with sealed and unlocked spots.
  - "Simulate walking there" to unlock a spot.
  - Reading Echoes with Resonate, Save and Report.
  - Posting an Echo: text up to 500 characters, an optional photo, an optional spot name, a radius of 25, 50, 100 or 250 m, and an audience.
  - Footprint, with "Left by you" (deletable) and "Unlocked" tabs.
- **Beacons over real Bluetooth LE:**
  - Go live with text up to 280 characters, a category, a range (Room ~15 m or Venue ~40 m) and a duration of 15 to 240 min.
  - Live countdown, view and wave counters, and stop early.
  - Nearby list sorted by signal strength, showing how close each Beacon is, a category filter, Wave and Report.
- **Fake mode:** set `FAKE_BEACONS = true` to use simulated Beacons, for emulators.

### Milestone 2: private replies (Beacon chat)
- Anyone who receives a Beacon can **reply privately**. Each replier has their own 1:1 chat with the owner, and other people nearby can't see it.
- **The owner sees** a Replies list on Live Beacon: Guest 1, Guest 2…, with the last message and an unread count.
  - The owner can reply in each chat.
  - **Block** removes a person's messages and ignores them from then on.
- **Anonymous both ways:** each replier gets a new random 8-byte guest ID per Beacon, so owners can't link one person across Beacons.
- **Connection:** the replier's phone stays connected, gets a ping when there's a new message, and also re-checks now and then. It reconnects while the Beacon is in range.
- Replies are limited to 150 characters, so that each message fits in a single Bluetooth packet.

### Milestone 3: background mode and notifications
- **Foreground service** (`BeaconService`, type `connectedDevice`):
  - It keeps a live Beacon and open chats running with the screen off or another app in front.
  - It starts on its own when you go live or open a chat, and stops on its own when nothing is active.
- **Ongoing notification:** "Your Beacon is live", a countdown, the unread reply count, and a Stop or End chat button.
- **Message notifications**, such as "Guest 1 replied…" or "The Beacon owner replied".
  - They don't appear for a chat that's already on screen.
  - Tapping one opens that chat.
- **Replier chats stay open in the background** once you've sent a message.
  - Use **Leave** to end one.
  - A chat closes by itself after the Beacon has been out of range for 2 minutes. **Reconnect** reopens it.
- **Scanning is shared:** Nearby and open chats can both use it without one switching it off for the other.

### Milestone 4: reply outbox
- Replies no longer fail when the owner is out of range. They wait on the replier's phone as **Pending** and are sent automatically on the next connection.
- A reply switches to **Delivered** once it comes back from the owner's phone with a message number.
- Pending replies can be **deleted** before they're delivered.
- **No duplicates:** each reply carries a client ID. The owner's phone stores a resent reply only once, and the replier uses the ID to match the delivered copy to its pending one.
- **Reconnecting:** with pending replies, the chat keeps trying for **30 minutes** instead of 2. It also reopens on its own when the Beacon is seen again.

### Milestone 5: radar redesign of Nearby
- **Layout:** Nearby is now an animated radar.
  - You are at the center, and Beacons are placed by signal strength: closer to the center means a stronger signal.
  - **Position around the circle is not direction.** Bluetooth LE gives no bearing, so each Beacon gets a fixed slot. The screen says this plainly.
- **Nodes:** each shows its category icon, a callout with closeness and the first line of the message, and a green dot while a chat is open. Tapping a node shows its card below, with Wave, Reply and Report.
- **Animation:**
  - A rotating sweep and a pulsing center while scanning.
  - New nodes pop in with a spring.
  - Nodes glow as the sweep passes them and glide as the signal changes.
  - The selected node pulses.
  - Animation values are read only while drawing and positioning, so the screen doesn't rebuild every frame. The radar stays still when system animations are turned off.
- **Getting closer / farther:** an ↑ or ↓ cue, based on the signal changing by 5 dB or more over about 10 seconds.
- **List view:** still available. The Radar/List switch sits in the header, and the categories are on one scrolling row.

### Fixes along the way
- The background task that cleans up old Beacons no longer leaks after a scan fails.
- Chat state on the owner's phone is protected against simultaneous Bluetooth callbacks.
- Reopening a chat while the previous one was still shutting down no longer closes the new one.

---

## 4. Bluetooth protocol (summary)

Service UUID `5e1f0b6a-3c2d-4e8f-9a71-0c4be5e1e0a1`. The other characteristics use the same UUID with the last digit changed.

| Characteristic | Ending | Access | Purpose |
|---|---|---|---|
| Message part A / B | `…e0a2` / `…e0a3` | Read | Beacon text. Up to 840 bytes of UTF-8, split in two because each value can hold at most 512 bytes. |
| Wave | `…e0a4` | Write | Write `1` to wave, `0` to take it back |
| Chat | `…e0a5` | Read, write, notify | Private chats (details below) |

- **Advertisement:** 8 bytes of service data: a 6-byte Beacon ID, the category and the range. This fits the 31-byte limit of standard advertising.
- **Chat write:** `[guest ID 8][last message number seen, 2 bytes][client ID 2][text]`. Empty text only updates the last message number. The client ID is the replier's own number for the line, and the owner stores each one only once.
- **Chat read:** `[more flag]` followed by entries `[message number 2][from owner 1][client ID 2][length 2][text]`. It returns only messages after the last number seen, oldest first, as many as fit in 512 bytes.
- **Ping:** the owner's phone sends a 1-byte notification when a chat changes, and the replier reads it again.
- **Signal-strength cutoffs:** Room −80 dBm, Venue −95 dBm. These are **uncalibrated guesses**.

The code lives in `data/ble/BeaconProtocol.kt`, `BleBeaconRepository.kt`, `GattSession.kt` and `HostChats.kt`.

---

## 5. Running and testing

- **Real Bluetooth** needs two physical Android phones. Emulators have no Bluetooth.
- **Emulator or quick UI check:** set `buildConfigField("boolean", "FAKE_BEACONS", "true")` in `app/build.gradle.kts`. Fake mode simulates guests who reply and Beacon owners who answer.
- **Unit tests:** `./gradlew :app:testDebugUnitTest`. All 30 pass:
  - `BeaconProtocolTest` (10)
  - `HostChatsTest` (5)
  - `RadarLayoutTest` (4)
  - `SignalTrendsTest` (4)
  - `FakeEchoRepositoryTest` (3)
  - `DraftRulesTest` (4)
- **Run on a phone:** connect it with USB debugging on, then run `./gradlew :app:installDebug`.
- **Lint:** `./gradlew :app:lintDebug` reports no errors. The warnings are only about newer library versions.

**What to check on real phones:**
1. Go live on phone A. Phone B sees the Beacon on Nearby, waves and replies. A sees the reply and answers.
2. Lock A's screen. B replies, and A gets a notification.
3. Reply on B, then press Home. A answers, and B gets a notification.
4. Walk apart until the chat shows "Out of range", then come back. It reconnects.
5. **Outbox:** turn A's Bluetooth off and send from B. The message stays Pending. Turn Bluetooth back on and open Nearby on B. It switches to Delivered.
6. **Radar:** walk toward A. The node should glide toward the center and show ↑ Getting closer.
7. Test on Android 12 or older **and** Android 13 or newer, since those versions use different Bluetooth calls.

---

## 6. Known gaps and TODOs

| Area | Status |
|---|---|
| Auth | No OTP, saved session or age gate. Welcome shows on every launch (`ElsewhereNavHost` TODO). |
| Echo backend | Fake in-memory data only. No API and no local database. |
| Map / location | A drawn placeholder map with no Google Maps or GPS. New Echoes use a fixed sample location. "Simulate walking there" stands in for the geofence (ECH-7). |
| Photos | Not compressed to 1 MB yet (ECH-1) |
| Reports / moderation | Stored on the phone only. Nothing reaches a backend (SAF-2). This must be fixed before a public launch. |
| Persistence | Beacons and chats are kept in memory, so they're lost if the app is force-stopped or killed |
| Friends audience | The option exists, but there is no friends system |
| Delivery | Bluetooth delivery isn't guaranteed. Not suitable as the only channel for emergencies. |
| Outbox | Pending replies live in memory and are lost if the app is killed. If the Beacon has ended, they stay Pending, because the phone can't tell an ended Beacon from one that moved away. |

---

## 7. Researched next steps

**Range**
- Standard Bluetooth on phones reaches about 10–40 m indoors and 50–100 m outdoors. The current Venue setting is already near that limit.
- To go further, add a **Max** range using Bluetooth 5 Long Range (Coded PHY): about 150–300 m outdoors.
  - Both phones must support it, so it needs a fallback for phones without it.
  - It needs the newer `AdvertisingSet` API.
- Calibrate the signal-strength cutoffs with real phones before tuning anything else.

**Battery**
- Everything currently runs at the fastest, most power-hungry setting. Plan an adaptive power mode:
  - Fast scanning and advertising only while the app is on screen.
  - Low-power or balanced settings in the background.
  - Pause scanning while a chat is connected.
  - Check idle chats every 30–60 s instead of every 5 s, and use a low-power connection priority.
  - Limit how often scan results update the screen.
  - Back off on retries.

**Direction on the radar**
- Today the radar shows distance and a closer/farther trend, but not direction.
- **Compass "find" mode:** you turn slowly in a circle, and the app points toward the heading with the strongest signal. It works on all phones, accurate to about ±45°.
- **Precise direction with UWB:** about ±5°, but only on phones with Ultra-Wideband chips, using Jetpack UWB.
- Both must be **opt-in by the sender**, for example a "Let people find me" switch, to keep the promise that receivers get only rough closeness.

**Reply outbox**
- Send the Beacon's end time along with it, so pending replies to a Beacon that has ended can be marked "Not delivered" instead of staying Pending.

**Who it's for**
- Best fits are crowded events where mobile networks jam (college fests, concerts), anonymous help requests, places with no signal, lost & found, and place-based tips through Echoes.
- **Suggested first market:** college campuses and fests.
