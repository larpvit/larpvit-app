# Changelog

Downloads are on the [releases page](https://github.com/larpvit/larpvit-app/releases). larpVIT updates itself after the first install.

## 0.13.0 — 2026-12-18

- **Android Home** prints Ongoing Classes and Upcoming Reminders at one size, however long the name. Classes get a course-colored band, the skippable count as a stamp and a bar that fills while the class is on. Reminders are tear-off tickets with the date on the stub, in red when due today or tomorrow.
- **Notes** let you hold a point, photo or file to select it, then tap to pick more. Share the selection as one PDF, the files as they are or text, straight to WhatsApp or any app. Photos go out as images. Remove the selection at once, or rename a single file from the bar. Hold a class in Study › Notes to start selecting there too.
- **Reliability** fixes from 0.12 follow-ups: exam attendance estimates are bounded and count lab skips conservatively, failed note saves and unreadable PDFs are handled, interrupted restores recover, and cached materials and notifications no longer collide. Timetable, course and event data are checked more strictly.
- **Campus reports** move to [map.larpvit.me](https://map.larpvit.me/) and match the app's look.
- **Desktop** clears account state and the PIN on sign-out, isolates scans, redacts diagnostic form inputs and limits cache growth.

## 0.12.0 — 2026-12-15

- **Android Home** adds Ongoing Classes and Upcoming Reminders below Pinned. Swipe through classes, assignments and note alerts. Move or hide either row in Edit Home.
- **Attendance** shows how many future classes you can miss and still reach 75% by the next CAT 1, CAT 2 or FAT. Labs use Lab FAT. The estimate assumes you attend every other remaining session.
- **Subject colors** appear on Home and in Day and Grid views. Hold a class in Day view or open Course names & colors to choose a color.
- **Notes** let you hold a PDF, photo or scan to rename it. The original file and extension stay intact.

## 0.11.2 — 2026-12-15

- **Sign-in and sync** stop on unclear login responses, check campus paths more strictly and handle alternate attendance layouts. VTOP downloads are limited to 512 MiB each.
- **Android notes** save in order and keep a recovery copy. Restore asks before merging, handles filename conflicts and rolls back failed changes. Long points now continue across PDF pages.
- **Desktop** stops both cameras when you leave the screen and preserves encrypted data when the keychain is unavailable. Sign out before changing accounts or campuses.
- **Both** validate shared weeks and calendar exports more carefully. Android also protects password and code screens and keeps more cached information when a refresh fails.

## 0.11.1 — 2026-12-14

- **Chennai timetables** now recognise CH class IDs. If you saw “No timetable yet” despite seeing attendance, update and tap Sync now once.
- **Android backups** now validate attachment names on restore and when loading existing notes. Restore checks available storage, limits the number of entries and caps each JSON file at 10 MiB. Only restore backups you trust.
- **VTOP** checks redirects against the selected campus and read-only rules on Android and desktop.
- **Release security** pins GitHub Actions to specific commits. Please use [private reporting](https://github.com/larpvit/larpvit-app/security/advisories/new) for security issues.

## 0.11.0 — 2026-12-14

- **Chennai campus map** opens from Campus on Android and Map on desktop. Search 54 places, including Men's Hostel F Block, Amul, Dakshin and North Square food outlets. D1 and D2 still find the renamed D and E blocks. The 29 building models are provisional. Walking directions and indoor plans are still being checked.
- **Report a correction** from any Chennai place, or hold a spot on Android and select a point on desktop. Send a name, room or floor correction, missing place, path, access issue or other feedback with an optional photo. No VTOP sign-in is needed for the [report form](https://map.larpvit.me/). Android can check for signed map updates.
- **Vellore on desktop** now uses the mobile scenery assets and avoids copying the 3D canvas every frame.

## 0.10.1 — 2026-12-14

- **Today on Android** gives Pinned more room. The main class tile stays, the extra upcoming class row is gone, and optional break hints appear below Pinned. Find Latest changes in Settings → Sync.
- **Month and the leave planner on Android** show the subject picker without the extra instructions underneath.

## 0.10.0 — 2026-12-14

- **Friends** shows who shares at least 30 minutes of a break. Compare a saved group over the next seven days, see partial overlaps when everyone is busy at different times, and find a meeting block on the Vellore map. Manage names, updated weeks and groups separately.
- **Week and Today** show when friends have time between classes. Tap a gap in Week or enable Breaks on Today in Look for friends and nearby deadlines.
- **Course overview** brings attendance, faculty, the next class, notes, materials, marks, assignments and exams together. Search for courses, friends, faculty and rooms.
- **Revision** lets you finish, skip or move a session before its exam. Reschedule skipped sessions together into later openings. Your choices stay on this device.
- **Attendance** estimates the earliest date you can get back to 75% when the semester calendar is available. Check your classes and exams on a club event date before registering.
- **Sync** highlights changes to rooms, faculty, slots, exam seats and times, assignment deadlines and calendar day orders.

## 0.9.0 — 2026-12-13

- **Indoor maps on Android** give PRP, SJT and TT more space. Switch between 2D and 2.5D, zoom in or pick a room number from the row below the plan.
- **Campus map** keeps Android labels and pins attached to buildings as you move, highlights individual PRP wings and restores missing ground-floor supports.
- **Revision planner** schedules study time around classes and upcoming exams for the next seven days. Open Study → Exams on Android or desktop.
- **Past papers and library** adds campus-specific paper links to courses and exams, plus Vellore library access from Campus.

## 0.8.0 — 2026-12-13

- **Leave planner** lets you skip just one subject or count it as attended on a day away. Pick theory and labs separately in the planner or calendar to see your projected attendance.
- **Campus map** brings 179 detailed 3D models and 270 searchable places to Android and desktop. Zoom in to see entrances, covered walkways and shops, or switch between Walk and Cycle for directions.
- **Around campus** you can find the fenced SJT Ground, spot the cranes at Ruby Tower and open the Just Bake menu from its map card.
- **Map rendering** adjusts detail as you zoom, with slimmer paths and a warmer dark theme.

## 0.7.2 — 2026-12-13

- **Dark mode** on Android now uses the same background colour for the floating tab bar and the pinned buttons on Today.

## 0.7.1 — 2026-12-13

- **Today** on Android restores the compact layout. Attendance and course percentages come first by default. The current or next class sits beside deadlines and exams again. Tap the room to open the map.

## 0.7.0 — 2026-12-13

- **Today and Week** on Android put the next class, room map, free periods and attendance warnings within reach. Tap a timetable block for details or a gap to check when friends are free.
- **Study** adds shortcuts for your first note or scan, a deadline view for tasks, weighted mark labels, exam seat details and a live CGPA estimate with reset.
- **Attendance** accounts for the classes left this semester on Today. The leave planner keeps a running summary and compares courses before and after leave.
- **Personalisation** brings a floating tab bar, Cut and Inked styles, a live preview in Look, and quicker access to your picture and course names. Find shows pinned shortcuts and recent destinations.
- **Campus** previews messages and upcoming events. The men's hostel Veg and Non-Veg menus for December 2026 are available alongside Special Mess on Android and desktop.

## 0.6.2 — 2026-12-13

- **Campus map** (Android) now skips outdated frames while you move. Dragging stops automatic camera moves, and zooming in flat view keeps the point under your fingers in place.
- **Map details** stay in place as you zoom and rotate on Android. The campus boundary is now a solid line on Android and desktop.
- **Credits** in Settings now includes a link to the original campus map creator.

## 0.6.1 — 2026-12-12

- **Assignments**: question papers and your submissions download again; VTOP was sending empty files.
- **Accent** (Android): changing it no longer closes the app. The icon follows once you leave the app.

## 0.6.0 — 2026-12-12

- **Google Play**: a Play build of the Android app, for the closed test. Play does its updates, and its sign-in screen can show made-up sample data without an account. The APK here still updates itself.
- **AP and Bhopal sign-in** (Android): the screen for VTOP's emailed code no longer closes the app.
- **Reminders on the minute**: when Android hasn't allowed exact alarms, Notifications says so and opens the switch.
- **Privacy**: a privacy policy at app.larpvit.me/privacy, linked from About, which also says larpVIT isn't affiliated with VIT.
- **Android 16**: built for it.

## 0.5.0 — 2026-12-12

- **VIT-AP and Bhopal**: pick them at sign-in. Class times come from your own timetable page, and VTOP's emailed sign-in code is typed into larpVIT.
- **Plan a leave**: each course shows where it stands the evening before CAT 1 and CAT 2.
- **FFCS**: rank timetables by half days, fewest gaps, early finish or late start, paste a course list instead of picking one by one, and line your week up with friends'. Share your FFCS plan as a friends code.
- **Moodle** (Chennai): sign in once and see what's due, with deadline alerts.
- **Laundry** (Chennai): your room's day on the hostel screen, with a reminder the evening before.
- **Emergency numbers**: your campus's health centre and ambulance, and India's helplines, a tap to dial.
- **Free with friends**: says why the QR code couldn't be drawn instead of leaving the box blank.

## 0.4.0 — 2026-12-11

- **iPhone and iPad**: laid out like the Android app, with tabs along the bottom and pull down to sync. An iPad held sideways keeps the sidebar.
- **Warn me below**: 90% and 95% join 75, 80 and 85.
- **Attendance**: a course with no classes yet shows a dash instead of 100%.
- **Desktop sign-in**: builds without the captcha solver show VTOP's captcha to type. Thanks to C S Tarun Kumar.

## 0.3.0 — 2026-12-11

- **Chennai**: pick your campus when you sign in. Chennai gets its own VTOP, slot times and faculty reviews, and a library search that shows which copies are on the shelf.
- **Campus map**: names and pins stay on their buildings while you drag.
- **Updates**: a card and a notification when a new version is out, with what changed on the About page.

## 0.2.2 — 2026-12-11

- **Campus map**: drawn on the GPU now, so turning, tilting and zooming stay smooth on any phone, and a pinch can turn the map at any point.

## 0.2.1 — 2026-12-11

- **Notifications**: one short line each. The course and the number, nothing else, so Programming Basics · 68% / Below 75 · attend next 6.
- **Campus map**: buildings no longer wobble while you turn the map, and a pinch that starts as a zoom stays the right way up.

## 0.2.0 — 2026-12-11

- **Mascot**: your own face in place of the initial, built from heads, hair, hats, outfits, colours and print styles. Shuffle for a new one.
- **Campus map**: it all ships in the app, so it works offline from the first open, with every spot on campus, the subways and the floor plans. Every block now stands in 3D, hostels included, panning is much smoother, buildings look like concrete and paint, and courtyard roofs are solid.
- **Attendance**: a calculator for any course. Add classes you'll attend or miss and watch the percentage move. Skipping a day shows the classes before it that still count.
- **Course codes**: short names are the initials of the main words, so Operating Systems is OS.
- **Feel**: a crisp click under your finger on every tap, new label type and a cleaner camera.
- **iPhone**: an unsigned IPA to sideload.

## 0.1.0 — 2026-12-11

- **larpVIT**: a new look in two inks, with accent colours, day and night, bigger text and higher contrast.
- **Class points**: keep a line, photo or file in any class, with reminders, and share your notes as a PDF.
- **Week**: day, grid and month views. Tap a day for its classes and points, and try skip mode before you miss one.
- **Attendance**: classes you mark as attended or OD count straight away.
- **Campus**: a 2.5D map with lit windows at night, and the mess menu with each meal's hours.
- **Grades**: embedded theory and lab share one grade.
