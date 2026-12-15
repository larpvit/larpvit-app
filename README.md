<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/mark-dark.svg">
  <img src="docs/assets/mark-light.svg" alt="larpVIT" width="120">
</picture>

<br>

[![Latest release](https://img.shields.io/github/v/release/larpvit/larpvit-app?label=release&labelColor=26262A&color=D44A3F)](https://github.com/larpvit/larpvit-app/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/larpvit/larpvit-app/total?label=downloads&labelColor=26262A&color=B77167)](https://github.com/larpvit/larpvit-app/releases)
[![License: AGPL-3.0-only](https://img.shields.io/badge/license-AGPL--3.0--only-8A8780?labelColor=26262A)](LICENSE)

**[Get larpVIT →](https://github.com/larpvit/larpvit-app/releases/latest)**
<br>
<sub>Android 8+ · Windows · macOS · Linux · iPhone (sideload) · only from releases</sub>

<br><br>

<img src="docs/screenshots/today.png" alt="Today with attendance and next class" width="23.5%">
<img src="docs/screenshots/attendance.png" alt="Attendance and course overview shortcut" width="23.5%">
<img src="docs/screenshots/week.png" alt="Week with shared break counts" width="23.5%">
<img src="docs/screenshots/month.png" alt="December academic calendar" width="23.5%">
<br>
<img src="docs/screenshots/friends.png" alt="Free time for a selected group of friends" width="23.5%">
<img src="docs/screenshots/campus.png" alt="Campus services and next class" width="23.5%">
<img src="docs/screenshots/map.png" alt="3D campus map focused on Silver Jubilee Tower" width="23.5%">
<img src="docs/screenshots/indoor.png" alt="Indoor directions to SJT 210" width="23.5%">

</div>

<br>

```
01 ─ TODAY ──────────────────────────────────────────────────────────
```

**One screen, read at a glance.** Your attendance, the class at risk, the next room and what's due this week. Pin the tiles you use and set your own picture.

```
02 ─ ATTENDANCE ─────────────────────────────────────────────────────
```

**The 75% maths, done for you.** How many you can skip or must attend, a strip of every day on VTOP, and what a leave would cost. Mark a class you were at, or an OD, and it counts straight away while VTOP catches up.

```
03 ─ STUDY ──────────────────────────────────────────────────────────
```

**Marks, grades, CGPA and notes.** Open a course for its classes, tasks, materials and marks. Plan revision around exams and reschedule missed sessions. Embedded courses get one grade for theory and lab. Keep a one-line point in any class (a reminder, a photo or a file), all gathered in a Notes library you can share as a PDF.

```
04 ─ WEEK ───────────────────────────────────────────────────────────
```

**Day, grid or month.** Tap a day for its classes and the points you kept. Skip mode shows what missing a day does to each course before you miss it. Swap weeks by QR code, save groups and see who’s free during a break. Plan next semester with FFCS.

```
05 ─ CAMPUS ─────────────────────────────────────────────────────────
```

**A map you'd actually look at.** Explore the Vellore campus in 3D, walk or cycle to your next block, then open the indoor plan for PRP, SJT or TT on Android. The mess menu with each meal's hours, hostel requests, circulars, clubs and faculty. Vellore, Chennai, VIT-AP or Bhopal: pick yours at sign-in. Chennai gets its own slot times, laundry days, Moodle deadlines and the library's catalogue; every campus gets its emergency numbers.

```
06 ─ YOURS ──────────────────────────────────────────────────────────
```

**Two inks, your pick.** Accent colours, day on cream paper or night on near-black, bigger text and higher contrast, the same on every screen.

<br>

## Private by design

Your password and data stay on your device, encrypted. No server, no account, no analytics. Nothing changes on VTOP until you've seen it whole and confirmed, and payments and registration are never touched. Signing out erases everything. [The security model →](docs/06-security-and-encryption.md)

<details>
<summary><b>Installing on a phone</b></summary>
<br>

Open the APK and allow installs from your browser when Android asks. After that, larpVIT offers new versions itself.

On OnePlus, Oppo, Realme and Xiaomi phones, let it run in the background (Settings → Sync) so reminders arrive.

</details>

<details>
<summary><b>Installing on a computer</b></summary>
<br>

The installers aren't signed with a paid certificate, so your system warns you the first time.

- **Windows**: run the `-setup.exe`. On SmartScreen, choose More info, then Run anyway.
- **macOS**: drag larpVIT from the `.dmg` to Applications, then right-click it and choose Open.
- **Linux**: install the `.deb`, or make the `.AppImage` executable. It needs a keyring such as GNOME Keyring.

Closing the window leaves larpVIT in the tray, so syncs and reminders carry on. `Ctrl K` searches everything, `1`–`5` switch tabs, `N` keeps a point and `M` opens the map.

</details>

<details>
<summary><b>Installing on an iPhone</b></summary>
<br>

The `.ipa` isn't signed, so install it with a sideloading tool that signs it with your own Apple ID: AltStore, SideStore or Sideloadly. A free Apple ID has to re-sign it every 7 days.

</details>

<details>
<summary><b>Building from source</b></summary>
<br>

Android needs JDK 17 and the Android SDK (API 36):

```bash
cd android && ./gradlew assembleGithubDebug
```

Desktop is [Tauri](https://tauri.app), so it needs Rust and Node:

```bash
cd desktop && npm ci && npx tauri build
```

The captcha model and slot timetable aren't in this repository. Without the model, the desktop app shows VTOP's captcha for you to type, and Android can't sign in. See [the captcha solver](docs/05-captcha-solver.md) and [VTOP's endpoints](docs/04-vtop-api-reference.md).

For releases, link to the exact source revision and include the build scripts and any other required source. Review the separately supplied captcha model and slot timetable before distributing builds that include them. Keep signing keys and credentials private.

</details>

## Report a problem

[Timetable or sync problem](https://github.com/larpvit/larpvit-app/issues/new?template=01-timetable.yml) · [Other app bug](https://github.com/larpvit/larpvit-app/issues/new?template=02-bug.yml) · [Chennai map correction](https://larpvit-map.sirmedrid.workers.dev/)

Read the [contribution rules](CONTRIBUTING.md) before filing an issue or opening a PR. Send one reproducible problem and wait for triage before submitting a series.

GitHub issues are public. Remove personal details from screenshots and keep backups, logs and saved VTOP pages private. [Report security vulnerabilities privately](https://github.com/larpvit/larpvit-app/security/advisories/new).

## Licence

Copyright © 2026 larpVIT contributors. The larpVIT code in this revision is licensed under the [GNU Affero General Public License, version 3 only](LICENSE) (SPDX `AGPL-3.0-only`). It comes without warranty. Third-party code, data, fonts and assets retain their own terms.

Commercial use and private modifications are welcome. When distributing covered builds, provide the corresponding source under the same licence. If you modify the program and users interact with it remotely over a network, prominently offer them the corresponding source for that version at no charge.

<div align="center">
<sub>
Map data © <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors · faculty reviews from <a href="https://no8am.site">No8AM</a> · Syne Mono (OFL)
<br>
<a href="LICENSE">AGPL-3.0-only</a> · not affiliated with VIT · <a href="https://github.com/larpvit/larpvit-app/issues">issues and ideas</a>
</sub>
</div>
