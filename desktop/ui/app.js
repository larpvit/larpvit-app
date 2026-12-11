// The shell: sign-in, the sidebar, routes and syncing.
"use strict";

const App = { slots: new Map(), snapshot: null, version: "", route: "home", args: null, syncing: false };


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
  examboard: "academics", course: "academics", assignment: "academics", grades: "academics", curriculum: "academics", search: "academics", scanner: "academics", downloads: "academics", otherexams: "academics", paperseeing: "academics", feedback: "academics", notes: "academics",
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
const iconButton = (name, title, onclick) => h("button.iconbtn", { type: "button", title, "aria-label": title, onclick }, icon(name));
const SCREENS = {
  home: screenHome, attendance: screenAttendance, academics: screenAcademics, week: screenWeek, map: screenMap, more: screenMore,
  circulars: screenCirculars, windows: screenWindows, projects: screenProjects, messages: screenMessages, spotlight: screenSpotlight,
  events: screenEvents, clubs: screenClubs, sports: screenSports, curriculum: screenCurriculum, certificates: screenCertificates,
  rules: screenRules, money: screenMoney, gate: screenGate, signins: screenSignIns, ffcsresult: screenRegistered, hostel: screenHostel,
  reviews: screenReviews, review: screenReview, settings: screenSettings, settingsPage: screenSettingsPage, ffcs: screenFfcsModes, leave: screenLeave, mess: screenMess,
  assignment: screenAssignment, scanner: screenScanner, bonafide: screenBonafide, feedback: screenCourseFeedback, paperseeing: screenPaperSeeing,
  examboard: screenExamBoard, otherexams: screenOtherExams, corrections: screenCorrections, friends: screenFriends, course: screenCourse, search: screenSearch,
  downloads: screenDownloads, activities: screenActivities, allocation: screenAllocation, grades: screenSemesterGrades, people: screenPeople,
  notifications: screenNotifications, colours: screenColours, displaycard: screenDisplayCard, coursenames: screenCourseNames, notes: screenNotes, klass: screenClass,
};

/** Screens that need no sync behind them. */
const STANDALONE = new Set(["map", "more", "reviews", "review", "settings", "settingsPage", "mess", "ffcs", "hostel", "events", "scanner", "bonafide", "feedback", "paperseeing", "downloads", "activities", "allocation", "people", "notifications", "colours", "displaycard", "coursenames"]);

/** Screens that redraw when a sync brings new data; the rest keep your place, your forms above all. */
const LIVE = new Set(["home", "attendance", "academics", "week", "examboard", "corrections", "course"]);

function go(route, args, keep) {
  // Notes live under Study, as on the phone.
  if (route === "notes") { route = "academics"; args = { ...(args || {}), tab: 6 }; }
  if (!keep) history.pushState({ route, args: args || null }, "");
  App.route = route;
  App.args = args || null;
  render();
}

addEventListener("popstate", (e) => {
  if (e.state?.route) go(e.state.route, e.state.args, true);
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
      h("button.nav", { type: "button", class: App.route === "map" ? "on" : "", onclick: () => go("map") }, icon("map"), h("span", null, "Map")),
      h("div.grow"),
      h("div.synced", { id: "synced" }, syncLine()),
      h("button.nav", { type: "button", id: "syncbtn", onclick: () => sync(true), disabled: App.syncing }, icon("sync"), h("span", null, App.syncing ? "Syncing…" : "Sync now")),
      h("div.sidefoot", null, h("span", { id: "sidemascot" }, avatar(34, () => go("settings"))),
        h("button.linkrow.who", { type: "button", onclick: () => go("settings") }, h("div.strong.clip", null, name ? titleCase(name.split(" ")[0]) : "You"), h("div.label", null, "Settings")))),
    h("div", { style: { display: "flex", flexDirection: "column", minWidth: 0, minHeight: 0 } },
      h("div.progress", { id: "progress", hidden: true, role: "status" }),
      main));
  document.getElementById("app").replaceChildren(shell);
  const s = App.snapshot;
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
    App.syncing = false;
    App.timings = App.stages;
    App.noteChanges(old, App.snapshot);
    Alerts.post(Alerts.after(old, App.snapshot));
    Alerts.post(Corrections.fixed(old, App.snapshot).map((c) => ({ key: `fixed:${c.course}|${c.date}|${c.slot}`, title: "VTOP fixed your attendance", text: `${c.course.split("|")[0]} · ${dayLabel(c.date)} · ${c.slot}` })));
    App.tick();
    // Lists and forms keep their place unless the data under them is the point of the screen.
    if (LIVE.has(App.route) || !old) render();
    else document.getElementById("synced").textContent = syncLine();
  } catch (e) {
    App.syncing = false;
    App.error = String(e);
    if (App.snapshot) toast(String(e));
    else render();
  }
  const after = document.getElementById("syncbtn");
  if (after) { after.disabled = false; after.lastChild.textContent = "Sync now"; }
  const bar = document.getElementById("progress");
  if (bar && !App.error) bar.hidden = true;
  // The first time there's data to set up around.
  if (App.snapshot && !old && localStore.get("setupDone", "") !== "1") screenSetup(App.snapshot, () => { history.replaceState({ route: "home", args: null }, ""); App.route = "home"; render(); });
}

/** Home's "Since you last looked": new marks, and each course whose count moved. An empty sync keeps the last list. */
App.noteChanges = (old, s) => {
  if (!old) return;
  const list = [];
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
  api("tray_text", { text: slot ? `${when}: ${slot.course.courseName} at ${Dates.clock(slot.meeting.start)}${slot.course.venue ? ` · ${slot.course.venue}` : ""}${a ? `\n${Rules.percent(a)}% attendance` : ""}` : "larpVIT" }).catch(() => {});
  App.exportWidget();
};

App.widgetExportEnabled = () => localStore.get("widgetExport", App.widgetExportDefault ? "1" : "0") === "1";

App.exportWidget = () => {
  if (!App.widgetExportEnabled() || !App.snapshot) return;
  const s = Names.apply(Corrections.apply(App.snapshot));
  const now = new Date();
  const week = weekOf(s, App.slots);
  const cal = calendarOf(s.calendar);
  const plan = planFor(week, now, cal);
  const exempt = Rules.exempt(s);
  const serializeClass = (slot) => {
    if (!slot) return null;
    const a = slot.attendance;
    return {
      courseCode: slot.course.courseCode,
      courseName: slot.course.courseName,
      classType: slot.isLab ? "Lab" : "Theory",
      isLab: !!slot.isLab,
      slot: slot.meeting.slot,
      venue: slot.course.venue || "",
      faculty: slot.course.faculty || "",
      start: Dates.clock(slot.meeting.start),
      end: Dates.clock(slot.meeting.end),
      startMin: slot.meeting.start,
      endMin: slot.meeting.end,
      attendance: a ? Rules.percent(a) : null,
      atRisk: a ? Rules.atRisk(a) && !exempt : false,
    };
  };
  const today = Dates.addDays(now, 0);
  const dueSoon = (s.assignments || []).flatMap((c) => (c.items || []).map((a) => ({ c, a, d: Dates.vtop(a.due) })))
    .filter((x) => !x.a.updated && x.d && x.d >= today && Dates.between(today, x.d) <= 7)
    .map((x) => ({ courseCode: x.c.courseCode, courseName: x.c.courseName, title: x.a.title, due: x.a.due, days: Dates.between(today, x.d) }));
  const exam = (s.exams || []).map((e) => ({ e, d: Dates.vtop(e.date) })).filter((x) => x.d && x.d >= today).sort((a, b) => a.d - b.d)[0];
  const calExam = !exam && cal ? cal.days.find((d) => d.exam && d.date >= today) : null;
  const nextExam = exam ? {
    type: exam.e.type || "Exam",
    courseName: exam.e.courseName,
    date: exam.e.date,
    days: Dates.between(today, exam.d),
    time: exam.e.time || "",
    venue: exam.e.venue && exam.e.venue !== "-" ? exam.e.venue : "",
    seat: exam.e.seat || "",
  } : calExam ? {
    type: calExam.type,
    courseName: "",
    date: Dates.iso(calExam.date),
    days: Dates.between(today, calExam.date),
    time: "",
    venue: "",
    seat: "",
  } : null;
  const courses = (s.attendance || []).map((r) => ({
    courseCode: r.courseCode,
    courseName: r.courseName,
    classType: r.classType,
    isLab: Rules.isLab(r.classType),
    attended: r.attended,
    total: r.total,
    percent: Rules.percent(r),
    atRisk: Rules.atRisk(r) && !exempt,
    canSkip: Rules.canSkipNow(r),
    mustAttend: Rules.mustAttend(r),
  })).sort((a, b) => a.percent - b.percent);
  const payload = {
    version: 1,
    updatedAt: Math.floor(Date.now() / 1000),
    syncedAt: s.syncedAt || 0,
    semester: s.semester?.name || "",
    profile: s.profile ? { name: s.profile.name || "", hostel: s.profile.hostel || null } : null,
    overallAttendance: Rules.overall(s.attendance || []),
    cgpa: s.grades?.cgpa ?? null,
    exempt,
    atRiskCount: courses.filter((c) => c.atRisk).length,
    dayNote: plan.day && !plan.day.instructional && plan.day.type !== "None" ? plan.day.type
      : plan.day?.instructional && plan.day.order !== Dates.weekday(now) ? `${Dates.dayName(plan.day.order).slice(0, 3)} order` : null,
    now: serializeClass(plan.now),
    next: serializeClass(plan.next),
    nextInDays: plan.next ? plan.inDays : null,
    todayClasses: plan.today.map(serializeClass),
    courses,
    dueSoon,
    nextExam,
    pointsToday: Points.forDate(Dates.iso(now)).map((p) => ({ text: p.text, course: p.course || "", done: !!p.done, remind: p.remind || null })),
    changes: (Yours.data.changes || []).slice(0, 6),
  };
  api("export_widget", { enabled: true, data: payload }).catch(() => {});
};

/** Ctrl+K: every screen, course and kept point, by a few letters. */
const Palette = {
  open() {
    if (document.querySelector(".palette")) return;
    const input = h("input", { placeholder: "A screen, a course, a note…", "aria-label": "Search larpVIT", spellcheck: "false" });
    const hits = h("div.hits", { role: "listbox" });
    let at = 0;
    let found = [];
    const close = () => box.remove();
    const all = () => {
      const s = App.snapshot ? Names.apply(App.snapshot) : null;
      const out = [];
      for (const [id, t] of NAV) out.push([t, "Tab", () => go(id)]);
      for (const [, items] of hubGroups(s)) for (const [r, t, note] of items) out.push([t, note, () => go(r)]);
      out.push(["Settings", "Look, alerts, sync", () => go("settings")], ["Map", "The campus", () => go("map")], ["Notes", "What you kept in class", () => go("notes")], ["Plan a leave", "What days away cost", () => go("leave")]);
      if (s) for (const r of s.attendance) out.push([r.courseName, `${Rules.isLab(r.classType) ? "Lab" : "Theory"} · ${Rules.percent(r)}%`, () => go("klass", { key: Rules.key(r) })]);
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
  else if (e.key.toLowerCase() === "m") go("map");
});

function signIn(canSignIn) {
  const message = h("div.err", { role: "alert" });
  const step = h("div.small", { role: "status" });
  const submit = h("button.btn.solid.wide", { type: "submit" }, "Sign in");
  const captchaImg = h("img", { alt: "VTOP captcha", style: { width: "200px", height: "40px", border: "1px solid var(--rule)", borderRadius: "var(--r)", background: "var(--surface)", margin: 0, display: "block" } });
  const captchaInput = h("input.field", { name: "captcha", required: !canSignIn, autocomplete: "off", spellcheck: "false", placeholder: "Type the 6 characters", style: { textTransform: "uppercase", letterSpacing: ".12em", fontFamily: "var(--mono)" }, oninput: (e) => { e.target.value = e.target.value.replace(/\s/g, "").toUpperCase(); } });
  const refreshBtn = h("button.btn", { type: "button", onclick: () => loadCaptcha(true) }, "Refresh");
  let loadingCaptcha = false;
  async function loadCaptcha(refresh) {
    if (canSignIn || loadingCaptcha) return;
    loadingCaptcha = true;
    refreshBtn.disabled = true;
    step.textContent = refresh ? "Fetching a fresh captcha…" : "Loading VTOP's captcha…";
    try {
      const uri = await api(refresh ? "refresh_captcha" : "begin_captcha");
      captchaImg.src = uri;
      step.textContent = "";
    } catch (err) {
      message.textContent = err;
      step.textContent = "";
    } finally {
      loadingCaptcha = false;
      refreshBtn.disabled = false;
    }
  }
  const form = h("form", { onsubmit: async (e) => {
    e.preventDefault();
    message.textContent = "";
    submit.disabled = true;
    submit.textContent = "Signing in…";
    step.textContent = canSignIn ? "Solving VTOP's captcha here, then checking your password." : "Checking your captcha and password with VTOP.";
    try {
      await api("sign_in", {
        username: form.elements.username.value,
        password: form.elements.password.value,
        captcha: canSignIn ? null : captchaInput.value,
      });
      form.elements.password.value = "";
      boot();
    } catch (err) {
      message.textContent = err;
      step.textContent = "";
      submit.disabled = false;
      submit.textContent = "Sign in";
      if (!canSignIn) {
        captchaInput.value = "";
        loadCaptcha(true);
      }
    }
  } },
    h("div.row", { style: { gap: "12px", marginBottom: "22px" } }, h("img", { src: "logo.png", alt: "", style: { width: "44px", height: "44px", margin: 0 } }), h("div.wordmark", null, wordmark())),
    h("h1.hero", { style: { marginBottom: "14px" } }, "Sign in with VTOP"),
    [["01", "Stays on this computer", "Your password is sealed in this computer's keychain."], ["02", "Talks only to VTOP", canSignIn ? "No server of ours in between. The captcha is solved here." : "No server of ours in between. You enter the captcha directly."], ["03", "No accounts, no tracking", "Nothing to sign up for. No analytics."]].map(([n, t, b]) => h("div.row", { style: { alignItems: "flex-start", padding: "6px 0" } }, h("span.mono.accent", { style: { width: "30px", paddingTop: "3px" } }, n), h("div.grow", null, h("div.strong", null, t), small(b)))),
    h("div.stack", { style: { marginTop: "18px" } },
      h("label", null, label("VTOP username"), h("input.field", { name: "username", required: true, autocomplete: "username", autofocus: true, spellcheck: "false", oninput: (e) => { e.target.value = e.target.value.replace(/\s/g, "").toUpperCase(); } })),
      h("label", null, label("VTOP password"), h("input.field", { name: "password", type: "password", required: true, autocomplete: "current-password" })),
      !canSignIn ? h("div.stack", null,
        label("VTOP captcha"),
        h("div.row.wrap", { style: { gap: "10px" } }, captchaImg, refreshBtn),
        captchaInput) : null,
      message, submit, step,
      h("button.btn.wide", { type: "button", onclick: () => screenWelcome(() => signIn(canSignIn)) }, "Change the look"),
      small(canSignIn ? "Wrong passwords aren't retried: VTOP locks accounts after a few failures." : "Source build without captcha weights: type the captcha above. Wrong passwords aren't retried.")));
  document.getElementById("app").replaceChildren(h("div.signin", null, form));
  if (!canSignIn) loadCaptcha(false);
}

async function boot() {
  applyTheme();
  await Yours.load();
  const st = await api("status");
  App.slots = parseSlots(st.slots);
  App.version = st.version;
  App.snapshot = st.snapshot || null;
  App.signedIn = st.signedIn;
  App.widgetExportPath = st.widgetExportPath || "";
  App.widgetExportDefault = !!st.widgetExportDefault;
  Look.setCustomTheme(st.customTheme || null, st.customThemePath || "");
  if (!App.themeListening) {
    App.themeListening = true;
    window.__TAURI__.event?.listen("custom-theme", (e) => Look.setCustomTheme(e.payload || null));
    window.addEventListener("focus", () => { api("custom_theme").then((t) => Look.setCustomTheme(t || null)).catch(() => {}); });
  }
  if (localStore.get("welcomed", "") !== "1") {
    await new Promise((resolve) => screenWelcome(resolve));
  }
  if (!st.signedIn) {
    signIn(st.canSignIn);
    return;
  }
  if (localStore.get("lockHash", "")) await Lock.ask();
  history.replaceState({ route: "home", args: null }, "");
  App.route = "home";
  MessBook.load().catch(() => {});
  Background.apply();
  if (localStore.get("savePages", "0") === "1") api("save_pages", { on: true }).catch(() => {});
  render();
  if (App.snapshot && localStore.get("setupDone", "") !== "1") screenSetup(App.snapshot, render);
  if (!App.listening) {
    App.listening = true;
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
      Updates.daily();
    }, 60000);
  }
  App.tick();
  const age = App.snapshot ? Date.now() / 1000 - App.snapshot.syncedAt : Infinity;
  if (age > 15 * 60) sync(!App.snapshot);
}

boot().catch((e) => {
  document.getElementById("app").replaceChildren(h("div.page", null, h("div.err", null, String(e))));
});
