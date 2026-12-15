// The shell: sign-in, the sidebar, routes and syncing.
"use strict";

const App = { slots: new Map(), snapshot: null, version: "", route: "home", args: null, syncing: false, campus: "vellore" };

/**
 * What each campus has: Chennai has a preview map and library, Vellore has routing and mess sheets.
 * VIT-AP and Bhopal have no bundled slot table: their class times come from the grid on your timetable page.
 */
const CAMPUSES = {
  vellore: { label: "Vellore", map: true, mess: true, library: false },
  chennai: { label: "Chennai", map: true, mess: false, library: true },
  ap: { label: "VIT-AP", map: false, mess: false, library: false },
  bhopal: { label: "Bhopal", map: false, mess: false, library: false },
};

/** The bundled table for your campus, with any slot it lacks from the grid VTOP showed you. */
function slotsFor(text, campus, grid) {
  const map = parseSlots(text, campus);
  if (grid) for (const [k, v] of parseSlots(`[${campus}]\n${grid}`, campus)) if (!map.has(k)) map.set(k, v);
  return map;
}
const here = () => CAMPUSES[App.campus] || CAMPUSES.vellore;

/** The iPhone and iPad build: the same pages, laid out for touch. (iPadOS reports itself as a Mac with a touch screen.) */
App.mobile = /iPhone|iPad|iPod|Android/.test(navigator.userAgent) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
document.documentElement.classList.toggle("touch", App.mobile);
/** What the copy calls the device larpVIT is on. */
App.device = !App.mobile ? "computer" : /iPad/.test(navigator.userAgent) || navigator.platform === "MacIntel" ? "iPad" : "phone";


const api = (cmd, args) => window.__TAURI__.core.invoke(cmd, args || {});

const localStore = {
  get(k, d) {
    try { return localStorage.getItem(k) ?? d; } catch { return d; }
  },
  set(k, v) {
    try { localStorage.setItem(k, v); } catch { /* the choice lasts this session */ }
  },
};

matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => applyTheme());

function toast(message) {
  const el = document.getElementById("progress");
  if (el) {
    el.hidden = false;
    el.textContent = message;
    setTimeout(() => { el.hidden = true; }, 5000);
  }
}

/** The five tabs, as on the phone. Every other screen sits under one of them. */
const NAV = [["home", "Today", "sun"], ["attendance", "Attendance", "check"], ["academics", "Study", "book"], ["week", "Week", "calendar"], ["more", "Campus", "building"]];

/** Which tab a screen lives under, for the rail. */
const UNDER = {
  overview: "academics", examboard: "academics", course: "academics", assignment: "academics", grades: "academics", curriculum: "academics", search: "academics", scanner: "academics", downloads: "academics", otherexams: "academics", paperseeing: "academics", feedback: "academics", notes: "academics",
  corrections: "attendance", leave: "attendance", klass: "attendance",
  ffcs: "week", ffcsresult: "week", friends: "week", allocation: "week",
  map: "map",
};

/** Line icons, drawn on a 24 grid in the current ink. Static strings, nothing from VTOP. */
const ICONS = {
  sun: "<circle cx=\"12\" cy=\"12\" r=\"4\"/><path d=\"M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4\"/>",
  check: "<rect x=\"4\" y=\"4\" width=\"16\" height=\"16\" rx=\"1\"/><path d=\"M8 12.5l2.6 2.6L16 9.5\"/>",
  book: "<path d=\"M3 5.5c3-1.2 6-1.2 9 .5v13c-3-1.7-6-1.7-9-.5zM21 5.5c-3-1.2-6-1.2-9 .5v13c3-1.7 6-1.7 9-.5z\"/>",
  calendar: "<rect x=\"3.5\" y=\"5\" width=\"17\" height=\"15\" rx=\"1\"/><path d=\"M3.5 10h17M8 3v4M16 3v4\"/>",
  building: "<path d=\"M4 21V4h9v17M13 9h7v12M2 21h20M7 8h3M7 12h3M7 16h3M16 13h1.5M16 17h1.5\"/>",
  search: "<circle cx=\"11\" cy=\"11\" r=\"6.5\"/><path d=\"M16 16l4.5 4.5\"/>",
  map: "<path d=\"M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2zM9 4v14M15 6v14\"/>",
  food: "<path d=\"M6 3v8M4 3v5a2 2 0 004 0V3M6 11v10M17 3c-2 1-3 4-3 7h3v11\"/>",
  leave: "<rect x=\"4\" y=\"5\" width=\"16\" height=\"15\" rx=\"1\"/><path d=\"M4 10h16M9.5 13l5 5M14.5 13l-5 5\"/>",
  marks: "<path d=\"M4 20h16M7 20v-6M11 20V9M15 20v-9M19 20V6\"/>",
  pen: "<path d=\"M15 4l5 5L9 20H4v-5z\"/>",
  bell: "<path d=\"M6 16V11a6 6 0 0112 0v5l2 2H4zM10 21h4\"/>",
  plus: "<path d=\"M12 5v14M5 12h14\"/>",
  minus: "<path d=\"M5 12h14\"/>",
  undo: "<path d=\"M9 14L4 9l5-5M4 9h11a5 5 0 0 1 0 10h-3\"/>",
  shuffle: "<path d=\"M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5\"/>",
  back: "<path d=\"M15 5l-7 7 7 7\"/>",
  next: "<path d=\"M9 5l7 7-7 7\"/>",
  close: "<path d=\"M6 6l12 12M18 6L6 18\"/>",
  trash: "<path d=\"M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13\"/>",
  sync: "<path d=\"M20 11a8 8 0 00-14.3-4.9L4 8M4 13a8 8 0 0014.3 4.9L20 16M4 4v4h4M20 20v-4h-4\"/>",
  note: "<path d=\"M5 4h14v12l-4 4H5zM15 20v-4h4M8 9h8M8 13h5\"/>",
};
function icon(name, size) {
  const el = document.createElementNS("http://www.w3.org/2000/svg", "svg");
  el.setAttribute("viewBox", "0 0 24 24");
  el.setAttribute("fill", "none");
  el.setAttribute("stroke", "currentColor");
  el.setAttribute("stroke-width", "1.7");
  el.setAttribute("stroke-linecap", "square");
  el.setAttribute("aria-hidden", "true");
  if (size) { el.style.width = el.style.height = size + "px"; }
  el.innerHTML = ICONS[name] || "";
  return el;
}
const iconButton = (name, title, onclick) => { const t = App.mobile ? title.replace(/ \([^)]*\)$/, "") : title; return h("button.iconbtn", { type: "button", title: t, "aria-label": t, onclick }, icon(name)); };
const SCREENS = {
  home: screenHome, attendance: screenAttendance, academics: screenAcademics, week: screenWeek, map: screenMap, more: screenMore,
  circulars: screenCirculars, windows: screenWindows, projects: screenProjects, messages: screenMessages, spotlight: screenSpotlight,
  events: screenEvents, clubs: screenClubs, sports: screenSports, curriculum: screenCurriculum, certificates: screenCertificates,
  rules: screenRules, money: screenMoney, emergency: screenEmergency, moodle: screenMoodle, gate: screenGate, signins: screenSignIns, ffcsresult: screenRegistered, hostel: screenHostel,
  reviews: screenReviews, review: screenReview, settings: screenSettings, settingsPage: screenSettingsPage, ffcs: screenFfcsModes, leave: screenLeave, mess: screenMess, library: screenLibrary,
  assignment: screenAssignment, scanner: screenScanner, bonafide: screenBonafide, feedback: screenCourseFeedback, paperseeing: screenPaperSeeing,
  examboard: screenExamBoard, otherexams: screenOtherExams, corrections: screenCorrections, friends: screenFriends, overview: screenOverview, course: screenCourse, search: screenSearch,
  downloads: screenDownloads, activities: screenActivities, allocation: screenAllocation, grades: screenSemesterGrades, people: screenPeople,
  notifications: screenNotifications, colours: screenColours, displaycard: screenDisplayCard, coursenames: screenCourseNames, notes: screenNotes, klass: screenClass,
};

/** Screens that need no sync behind them. */
const STANDALONE = new Set(["emergency", "moodle", "map", "library", "more", "reviews", "review", "settings", "settingsPage", "mess", "ffcs", "hostel", "events", "scanner", "bonafide", "feedback", "paperseeing", "downloads", "activities", "allocation", "people", "notifications", "colours", "displaycard", "coursenames"]);

/** Screens that redraw when a sync brings new data; the rest keep your place, your forms above all. */
const LIVE = new Set(["overview", "home", "attendance", "academics", "week", "examboard", "corrections", "course"]);

const navigationSession = crypto.randomUUID();

function go(route, args, keep) {
  if (App.route === "scanner" && route !== "scanner") Scan.reset();
  // Notes live under Study, as on the phone.
  if (route === "notes") { route = "academics"; args = { ...(args || {}), tab: 6 }; }
  // What your campus doesn't have, nothing links to; a stray route lands on Campus.
  if ((route === "map" && !here().map) || (route === "mess" && !here().mess) || (route === "library" && !here().library)) { route = "more"; args = null; }
  if (!keep) history.pushState({ navigationSession, route, args: args || null }, "");
  App.route = route;
  App.args = args || null;
  render();
}

addEventListener("popstate", (e) => {
  if (e.state?.navigationSession === navigationSession && e.state.route) go(e.state.route, e.state.args, true);
});

function syncLine() {
  const at = App.snapshot?.syncedAt;
  if (!at) return "Not synced yet";
  const mins = Math.floor((Date.now() / 1000 - at) / 60);
  return mins < 1 ? "Synced just now" : mins < 60 ? `Synced ${mins} min ago` : mins < 1440 ? `Synced ${Math.floor(mins / 60)} h ago` : `Synced ${Math.floor(mins / 1440)} d ago`;
}

function render() {
  const settings = ["settings", "settingsPage", "notifications", "colours", "displaycard", "coursenames"].includes(App.route);
  const route = NAV.some((n) => n[0] === App.route) ? App.route : settings ? "settings" : UNDER[App.route] || "more";
  const main = h("main.main", { id: "main" });
  const name = App.snapshot?.profile?.name;
  const shell = h("div.shell", null,
    h("nav.side", { "aria-label": "Main" },
      h("div.brand", null, h("img", { src: "logo.png", alt: "" }), h("span", null, wordmark())),
      NAV.map(([id, title, ic], i) => h("button.nav", { type: "button", class: id === route ? "on" : "", "aria-current": id === route ? "page" : null, title: `${title} (${i + 1})`, onclick: () => go(id) }, icon(ic), h("span", null, title), h("kbd", null, String(i + 1)))),
      h("button.nav", { type: "button", title: "Search (Ctrl+K)", onclick: () => Palette.open() }, icon("search"), h("span", null, "Search"), h("kbd", null, "Ctrl K")),
      here().map ? h("button.nav", { type: "button", class: App.route === "map" ? "on" : "", onclick: () => go("map") }, icon("map"), h("span", null, "Map"))
        : null,
      here().library ? h("button.nav", { type: "button", class: App.route === "library" ? "on" : "", onclick: () => go("library") }, icon("book"), h("span", null, "Library")) : null,
      h("div.grow"),
      h("div.synced", { id: "synced" }, syncLine()),
      h("button.nav", { type: "button", id: "syncbtn", onclick: () => sync(true), disabled: App.syncing }, icon("sync"), h("span", null, App.syncing ? "Syncing…" : "Sync now")),
      h("div.sidefoot", null, h("span", { id: "sidemascot" }, avatar(34, () => go("settings"))),
        h("button.linkrow.who", { type: "button", onclick: () => go("settings") }, h("div.strong.clip", null, name ? titleCase(name.split(" ")[0]) : "You"), h("div.label", null, "Settings")))),
    h("div.column", null,
      h("div.progress", { id: "progress", hidden: true, role: "status" }),
      App.mobile ? pullToSync(main) : null,
      main),
    // On a phone the sidebar gives way to the five tabs along the bottom, as on Android.
    App.mobile ? h("nav.tabbar", { "aria-label": "Tabs" },
      NAV.map(([id, title, ic]) => h("button.bartab", { type: "button", class: id === route ? "on" : "", "aria-current": id === route ? "page" : null, onclick: () => go(id) }, icon(ic), h("span", null, title)))) : null);
  document.getElementById("app").replaceChildren(shell);
  const s = App.snapshot;
  // VTOP waiting on its emailed code: the box to type it in, above whatever screen this is.
  if (App.otpWait) main.append(h("div.page", { style: { paddingBottom: 0 } }, codeCard(() => { render(); sync(false); })));
  if (!s && !STANDALONE.has(App.route)) {
    main.append(h("div.page", null, App.error ? h("div.err", null, App.error) : empty("Fetching your data from VTOP. The first sync takes a little while."), App.error ? button("Try again", () => sync(true)) : null));
    return;
  }
  try {
    main.append(SCREENS[App.route](Names.apply(Corrections.apply(s)), App.args || {}));
  } catch (e) {
    main.append(h("div.page", null, h("div.err", null, `This screen hit a problem: ${e.message}`)));
    console.error(e);
  }
}

async function sync(everything) {
  if (App.syncing) return;
  App.syncing = true;
  App.error = null;
  const btn = document.getElementById("syncbtn");
  if (btn) { btn.disabled = true; btn.lastChild.textContent = "Syncing…"; }
  const old = App.snapshot;
  App.stages = [];
  App.stageAt = performance.now();
  try {
    App.snapshot = await api("sync_now", { everything, choices: Choices.get() });
    App.slots = slotsFor(App.slotText, App.campus, App.snapshot?.slotGrid);
    App.otpWait = false;
    Moodle.afterSync(everything).then(() => { if (App.route === "moodle" || App.route === "academics") render(); }).catch(() => {});
    App.syncing = false;
    App.timings = App.stages;
    App.noteChanges(old, App.snapshot);
    Alerts.post(Alerts.after(old, App.snapshot));
    Alerts.post(Corrections.fixed(old, App.snapshot).map((c) => ({ key: `fixed:${c.course}|${c.date}|${c.slot}`, title: "Attendance fixed", text: `${c.course.split("|")[0]} · ${dayLabel(c.date)} · ${c.slot}` })));
    App.tick();
    // Lists and forms keep their place unless the data under them is the point of the screen.
    if (LIVE.has(App.route) || !old) render();
    else document.getElementById("synced").textContent = syncLine();
  } catch (e) {
    App.syncing = false;
    App.error = String(e);
    App.otpWait = App.error.startsWith(CODE_ASKED);
    if (App.otpWait) render();
    else if (App.snapshot) toast(String(e));
    else render();
  }
  document.querySelector(".pull")?.classList.remove("spin");
  const after = document.getElementById("syncbtn");
  if (after) { after.disabled = false; after.lastChild.textContent = "Sync now"; }
  const bar = document.getElementById("progress");
  if (bar && !App.error) bar.hidden = true;
  // The first time there's data to set up around.
  if (App.snapshot && !old && localStore.get("setupDone", "") !== "1") screenSetup(App.snapshot, () => { history.replaceState({ navigationSession, route: "home", args: null }, ""); App.route = "home"; render(); });
}

/** Home's "Since you last looked": new marks, and each course whose count moved. An empty sync keeps the last list. */
App.noteChanges = (old, s) => {
  if (!old) return;
  if (old.semester.id !== s.semester.id) {
    Yours.data.changes = [];
    Yours.save().catch(() => {});
    return;
  }
  const list = scheduleChanges(old, s);
  if (old.marks.length) {
    const seen = new Set(old.marks.flatMap((c) => c.items.filter((m) => m.scored != null).map((m) => `${c.classId}|${m.title}`)));
    for (const c of s.marks) for (const m of c.items) if (m.scored != null && !seen.has(`${c.classId}|${m.title}`)) list.push(`+ Mark: ${c.courseName} · ${m.title} · ${num(m.scored)}/${m.max != null ? num(m.max) : "?"}`);
  }
  const before = new Map(old.attendance.map((r) => [Rules.key(r), r]));
  for (const r of s.attendance) {
    const p = before.get(Rules.key(r));
    if (!p || (p.attended === r.attended && p.total === r.total)) continue;
    const what = r.total > p.total && r.total - p.total === r.attended - p.attended ? "present" : r.total > p.total && r.attended === p.attended ? "absent" : "updated";
    list.push(`${what === "absent" ? "−" : "+"} ${r.courseName}: ${what} · ${r.attended}/${r.total}`);
  }
  if (list.length) {
    Yours.data.changes = list;
    Yours.save().catch(() => {});
  }
};

/** What the tray's tooltip says, and whatever's due this minute. */
App.tick = () => {
  const s = App.snapshot;
  Alerts.post([...Alerts.tick(s ? Names.apply(s) : null), ...(AlertPrefs.get().deadlines ? Points.due() : [])]);
  if (!s) return;
  const now = new Date();
  const plan = planFor(weekOf(Corrections.apply(s), App.slots), now, calendarOf(s.calendar));
  const slot = plan.now || plan.next;
  const when = plan.now ? "Now" : plan.inDays === 0 ? "Next" : plan.inDays === 1 ? "Tomorrow" : plan.inDays ? `In ${plan.inDays} days` : "Next";
  const a = slot?.attendance;
  api("tray_text", { text: slot ? `${when}: ${slot.course.courseName} at ${Dates.clock(slot.meeting.start)}${slot.course.venue ? ` · ${slot.course.venue}` : ""}${a ? `\n${Rules.shown(a)} attendance` : ""}` : "larpVIT" }).catch(() => {});
};

/** Ctrl+K: every screen, course and kept point, by a few letters. */
const Palette = {
  open() {
    if (document.querySelector(".palette")) return;
    const input = h("input", { placeholder: "Courses, rooms, friends, notes…", "aria-label": "Search larpVIT", spellcheck: "false" });
    const hits = h("div.hits", { role: "listbox" });
    let at = 0;
    let found = [];
    const close = () => box.remove();
    const all = () => {
      const s = App.snapshot ? Names.apply(App.snapshot) : null;
      const out = [];
      for (const [id, t] of NAV) out.push([t, "Tab", () => go(id)]);
      for (const [, items] of hubGroups(s)) for (const [r, t, note] of items) out.push([t, note, () => go(r)]);
      if (here().map) out.push(["Map", "The campus", () => go("map")]);
      out.push(["Settings", "Look, alerts, sync", () => go("settings")], ["Notes", "What you kept in class", () => go("notes")], ["Plan a leave", "What days away cost", () => go("leave")]);
      if (s) {
        const courses = new Map([...s.timetable, ...s.attendance, ...s.marks].map((c) => [c.courseCode, c.courseName]));
        for (const [code, name] of courses) out.push([name, code + " · Course", () => go("overview", { code })]);
        for (const f of currentFriends()) out.push([f.name, "Friends", () => go("friends", { friend: f.id })]);
        for (const name of new Set(s.timetable.map((c) => c.faculty).filter(Boolean)))
          out.push([name, "Faculty", () => go("academics", { tab: 5, faculty: name })]);
        const rooms = [...s.timetable, ...s.exams].map((c) => c.venue).concat(s.faculty.map((f) => f.cabin));
        if (here().map) for (const find of new Set(rooms.filter(Boolean)))
          out.push([find, "Room · " + norm(find), () => go("map", { find })]);
      }
      for (const p of Points.all()) out.push([p.text, `Kept · ${Points.courseLabel(p.course)}`, () => go("klass", { code: p.course })]);
      return out;
    };
    const list = all();
    const draw = () => {
      const q = input.value.trim().toLowerCase();
      found = (q ? list.filter(([t, n]) => `${t} ${n}`.toLowerCase().includes(q)) : list.slice(0, 12)).slice(0, 40);
      at = Math.min(at, Math.max(0, found.length - 1));
      hits.replaceChildren(...found.map(([t, n, act], i) => h("button.hit", { type: "button", class: i === at ? "on" : "", onclick: () => { close(); act(); } }, h("div.grow.strong.clip", null, t), h("span.label", null, n || ""))));
      if (!found.length) hits.replaceChildren(h("div.empty", { style: { padding: "12px 18px" } }, "Nothing by that name."));
    };
    input.addEventListener("input", () => { at = 0; draw(); });
    input.addEventListener("keydown", (e) => {
      if (e.key === "ArrowDown") { at = Math.min(found.length - 1, at + 1); draw(); e.preventDefault(); }
      else if (e.key === "ArrowUp") { at = Math.max(0, at - 1); draw(); e.preventDefault(); }
      else if (e.key === "Enter" && found[at]) { close(); found[at][2](); }
      else if (e.key === "Escape") close();
    });
    const box = h("div.palette", { role: "dialog", "aria-label": "Search", onclick: (e) => { if (e.target === box) close(); } }, h("div.box", null, input, hits));
    document.body.append(box);
    draw();
    input.focus();
  },
};

addEventListener("keydown", (e) => {
  const typing = /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName) || e.target.isContentEditable;
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") { e.preventDefault(); Palette.open(); return; }
  if (typing || e.ctrlKey || e.metaKey || e.altKey || !App.signedIn) return;
  const n = Number(e.key);
  if (n >= 1 && n <= NAV.length) go(NAV[n - 1][0]);
  else if (e.key.toLowerCase() === "n") go("notes", { add: true });
  else if (e.key.toLowerCase() === "m" && here().map) go("map");
});

function signIn(canSignIn) {
  let campus = App.campus;
  const chips = h("div.chips", { role: "radiogroup", "aria-label": "Campus" });
  const drawChips = () => chips.replaceChildren(...Object.entries(CAMPUSES).map(([id, c]) => h("button.chip", { type: "button", role: "radio", "aria-checked": String(id === campus), class: id === campus ? "on" : "", onclick: () => { if (id === campus) return; campus = id; drawChips(); newCaptcha(false); } }, c.label)));
  drawChips();
  const message = h("div.err", { role: "alert" });
  const step = h("div.small", { role: "status" });
  const submit = h("button.btn.solid.wide", { type: "submit" }, "Sign in");
  // A build from source has no captcha weights: VTOP's captcha shows here to be typed. Release builds solve it themselves and never show this.
  const picture = h("img.captcha", { alt: "VTOP's captcha" });
  const typed = h("input.field", { name: "captcha", required: true, autocomplete: "off", spellcheck: "false", "aria-label": "The captcha's characters", oninput: (e) => { e.target.value = e.target.value.replace(/\s/g, "").toUpperCase(); } });
  const another = h("button.btn", { type: "button", onclick: () => newCaptcha(true) }, "Another");
  let loading = false;
  async function newCaptcha(again) {
    if (canSignIn || loading) return;
    loading = another.disabled = true;
    try {
      picture.src = await api("typed_captcha", { campusId: campus, again });
    } catch (err) {
      message.textContent = err;
    }
    loading = another.disabled = false;
  }
  const form = h("form", { onsubmit: async (e) => {
    e.preventDefault();
    message.textContent = "";
    submit.disabled = true;
    submit.textContent = "Signing in…";
    step.textContent = canSignIn ? "Solving VTOP's captcha here, then checking your password." : "Checking the captcha and your password with VTOP.";
    try {
      await api("sign_in", { username: form.elements.username.value, password: form.elements.password.value, campusId: campus, captcha: canSignIn ? null : typed.value });
      form.elements.password.value = "";
      boot();
    } catch (err) {
      if (String(err).startsWith(CODE_ASKED)) {
        // VTOP took the password and emailed a code: type it here to finish.
        form.elements.password.value = "";
        form.replaceWith(h("div", null, h("h1.hero", { style: { marginBottom: "14px" } }, "One more step"),
          codeCard(() => boot(), () => api("login_code_cancel").finally(() => signIn(canSignIn)))));
        return;
      }
      message.textContent = err;
      step.textContent = "";
      submit.disabled = false;
      submit.textContent = "Sign in";
      // VTOP spends its form on every try, so another try needs another captcha.
      if (!canSignIn) { typed.value = ""; newCaptcha(false); }
    }
  } },
    h("div.row", { style: { gap: "12px", marginBottom: "22px" } }, h("img", { src: "logo.png", alt: "", style: { width: "44px", height: "44px", margin: 0 } }), h("div.wordmark", null, wordmark())),
    h("h1.hero", { style: { marginBottom: "14px" } }, "Sign in with VTOP"),
    [["01", `Stays on this ${App.device}`, `Your password is sealed in this ${App.device}'s keychain.`], ["02", "Talks only to VTOP", canSignIn ? "No server of ours in between. The captcha is solved here." : "No server of ours in between. You type the captcha."], ["03", "No accounts, no tracking", "Nothing to sign up for. No analytics."]].map(([n, t, b]) => h("div.row", { style: { alignItems: "flex-start", padding: "6px 0" } }, h("span.mono.accent", { style: { width: "30px", paddingTop: "3px" } }, n), h("div.grow", null, h("div.strong", null, t), small(b)))),
    h("div.stack", { style: { marginTop: "18px" } },
      h("div", null, label("Campus"), chips),
      h("label", null, label("VTOP username"), h("input.field", { name: "username", required: true, autocomplete: "username", autofocus: true, spellcheck: "false", oninput: (e) => { e.target.value = e.target.value.replace(/\s/g, "").toUpperCase(); } })),
      h("label", null, label("VTOP password"), h("input.field", { name: "password", type: "password", required: true, autocomplete: "current-password" })),
      canSignIn ? null : h("div", null, label("VTOP captcha"), h("div.row", { style: { gap: "10px", margin: "6px 0 8px" } }, picture, another), typed),
      message, submit, step,
      h("button.btn.wide", { type: "button", onclick: () => screenWelcome(() => signIn(canSignIn)) }, "Change the look"),
      small(canSignIn ? "Wrong passwords aren't retried: VTOP locks accounts after a few failures." : "This build can't read the captcha itself, so type it in. Wrong passwords aren't retried: VTOP locks accounts after a few failures.")));
  document.getElementById("app").replaceChildren(h("div.signin", null, form));
  newCaptcha(false);
}

async function boot() {
  applyTheme();
  await Yours.load();
  const st = await api("status");
  App.campus = CAMPUSES[st.campus] ? st.campus : "vellore";
  App.slotText = st.slots;
  App.slots = slotsFor(st.slots, App.campus, st.snapshot?.slotGrid);
  App.version = st.version;
  App.snapshot = st.snapshot || null;
  App.signedIn = st.signedIn;
  App.otpWait = !!st.otpWait;
  Moodle.load();
  if (localStore.get("welcomed", "") !== "1") {
    await new Promise((resolve) => screenWelcome(resolve));
  }
  if (!st.signedIn) {
    signIn(st.canSignIn);
    return;
  }
  if (localStore.get("lockHash", "")) await Lock.ask();
  history.replaceState({ navigationSession, route: "home", args: null }, "");
  App.route = "home";
  MessBook.load().catch(() => {});
  Background.apply();
  if (localStore.get("savePages", "0") === "1") api("save_pages", { on: true }).catch(() => {});
  render();
  if (App.snapshot && localStore.get("setupDone", "") !== "1") screenSetup(App.snapshot, render);
  if (!App.listening) {
    App.listening = true;
    Updates.start();
    window.__TAURI__.event?.listen("sync-progress", (e) => {
      const at = performance.now();
      if (App.stages) {
        if (App.stages.length) App.stages.at(-1)[1] = Math.round(at - App.stageAt);
        App.stages.push([e.payload, 0]);
      }
      App.stageAt = at;
      const el = document.getElementById("progress");
      if (el && App.syncing) {
        el.hidden = false;
        el.textContent = e.payload;
      }
    });
    window.__TAURI__.event?.listen("tray-sync", () => sync(true));
    setInterval(() => {
      const el = document.getElementById("synced");
      if (el) el.textContent = syncLine();
      App.tick();
      if (Background.due(App.snapshot)) {
        sync(false);
        localStore.set("lastBackground", new Date().toLocaleString("en-GB", { weekday: "short", hour: "2-digit", minute: "2-digit" }));
      }
    }, 60000);
  }
  App.tick();
  const age = App.snapshot ? Date.now() / 1000 - App.snapshot.syncedAt : Infinity;
  if (age > 15 * 60) sync(!App.snapshot);
}

boot().catch((e) => {
  document.getElementById("app").replaceChildren(h("div.page", null, h("div.err", null, String(e)), button("Retry", () => location.reload())));
});

/** Pull Today, or any tab, down from the top to sync, as on Android. Returns the cue that shows the pull. */
function pullToSync(main) {
  const cue = h("div.pull", { "aria-hidden": "true" }, icon("sync"));
  if (App.syncing) cue.classList.add("spin");
  let from = null, pulled = 0;
  const show = (d) => { cue.style.transform = `translate(-50%, ${Math.min(d * .5, 64)}px) rotate(${d * 2}deg)`; cue.style.opacity = String(Math.min(d / 120, 1)); };
  main.addEventListener("touchstart", (e) => { from = main.scrollTop <= 0 && !App.syncing && e.touches.length === 1 ? e.touches[0].clientY : null; pulled = 0; if (from !== null) cue.classList.add("drag"); }, { passive: true });
  main.addEventListener("touchmove", (e) => {
    if (from === null) return;
    pulled = Math.max(0, e.touches[0].clientY - from);
    cue.classList.toggle("ready", pulled > 120);
    show(pulled);
  }, { passive: true });
  main.addEventListener("touchend", () => {
    if (from === null) return;
    from = null;
    cue.classList.remove("ready", "drag");
    cue.style.transform = cue.style.opacity = "";
    if (pulled > 120) { cue.classList.add("spin"); sync(true); }
  });
  return cue;
}
