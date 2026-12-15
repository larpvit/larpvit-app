// The everyday screens: Home, Attendance, Academics and Week. Everything from VTOP goes in as
// text nodes, never as HTML.
"use strict";

function h(tag, attrs, ...kids) {
  const el = document.createElement(tag.split(".")[0]);
  const classes = tag.split(".").slice(1);
  if (classes.length) el.className = classes.join(" ");
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) continue;
    if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
    else if (k === "class") el.className += (el.className ? " " : "") + v;
    else if (k === "style" && typeof v === "object") for (const [p, x] of Object.entries(v)) { if (p.startsWith("--")) el.style.setProperty(p, x); else el.style[p] = x; }
    else if (k === "value") el.value = v;
    else el.setAttribute(k, v === true ? "" : v);
  }
  for (const kid of kids.flat(Infinity)) {
    if (kid == null || kid === false) continue;
    el.append(kid.nodeType ? kid : String(kid));
  }
  return el;
}

const button = (label, onclick, cls = "") => h("button.btn", { class: cls, type: "button", onclick }, label);
const empty = (text) => h("div.empty", null, text);
const label = (text) => h("div.label", null, text);
const small = (...text) => h("div.small", null, ...text);

function attendanceBar(row) {
  const f = row.total === 0 ? 0 : (row.attended / row.total) * 100;
  return h("div.bar", { class: Rules.atRisk(row) ? "bad" : "", role: "img", "aria-label": row.total ? `${Rules.percent(row)}% attendance` : "No classes yet" },
    h("i", { style: { width: `${f}%` } }), h("b"));
}

function pageTitle(title, sub, ...actions) {
  return [h("div.title", null, h("h1.grow", null, title), actions), sub ? h("div.sub", null, sub) : null];
}

/** A titled section: the heading with its rule, then what's in it. */
const section = (title, ...kids) => [h("h2", null, title), ...kids];

// ---- files ----------------------------------------------------------------------------------------

/** A file VTOP serves. View reads it inside the app; Save keeps a copy in Downloads/larpVIT. */
function fileRow(title, subtitle, kind, args, key) {
  const name = [title].flat(Infinity).map((x) => x.textContent ?? x).join("");
  const note = h("div.small.err");
  const fetch = async (save) => {
    note.textContent = "";
    view.disabled = keep.disabled = true;
    const was = view.textContent;
    view.textContent = "…";
    try {
      const f = await api("fetch_file", { kind, args, key, save });
      if (save) note.textContent = "";
      if (save) keep.textContent = "Saved";
      else showFile(f, name);
    } catch (e) {
      note.textContent = e;
    }
    view.textContent = was;
    view.disabled = keep.disabled = false;
  };
  const view = button("View", () => fetch(false), "solid");
  const keep = button("Save", () => fetch(true));
  return h("div", null,
    h("div.row", { style: { padding: "5px 0" } },
      h("div.grow", null, h("div.strong", null, title), subtitle ? small(subtitle) : null),
      keep, view),
    note);
}

function showFile(file, title) {
  const linux = /Linux/i.test(navigator.userAgent);
  if (!file.pdf || linux) {
    api("open_file", { path: file.path }).catch((e) => toast(e));
    return;
  }
  const close = () => box.remove();
  const box = h("div.viewer", { role: "dialog", "aria-label": title },
    h("header", null,
      button("Back", close),
      h("div.grow.strong.clip", null, title),
      button("Other app", () => api("open_file", { path: file.path }).catch((e) => toast(e)))),
    h("iframe", { src: window.__TAURI__.core.convertFileSrc(file.path), title }));
  box.addEventListener("keydown", (e) => { if (e.key === "Escape") close(); });
  document.body.append(box);
  box.querySelector("button").focus();
}

// ---- today ----------------------------------------------------------------------------------------

/** The picture tile: your print or photo, your overall attendance printed over it. */
function todayPicture(s, opts = {}) {
  const overall = Rules.overall(s.attendance);
  return h("button.tile.picture", { type: "button", onclick: opts.onclick || (() => go("attendance")), "aria-label": `Attendance ${overall ?? "not known"} percent overall` },
    bannerBackground(Banner.get()),
    h("div.caption", null,
      h("div.display", { style: opts.size ? { fontSize: opts.size } : null }, overall == null ? "–" : String(overall), h("sup", { style: { fontSize: ".38em", verticalAlign: "top", marginLeft: "2px" } }, "%")),
      h("div.label", { style: { marginTop: "4px" } }, "Attendance")),
    opts.edit === false ? null : h("span.iconbtn.edit", { role: "button", tabindex: "0", title: "Change the picture", "aria-label": "Change the picture", onclick: (e) => { e.stopPropagation(); go("displaycard"); } }, icon("pen")));
}

function mapButton(venue) {
  return here().map ? button(venue, () => go("map", { find: venue })) : h("span.mono", null, venue);
}

const courseName = (n) => n;
const openClass = (r) => go("klass", { key: Rules.key(r) });

function screenHome(s) {
  const now = new Date();
  const week = weekOf(s, App.slots);
  const cal = calendarOf(s.calendar);
  const plan = planFor(week, now, cal);
  const exempt = Rules.exempt(s);
  const rows = [...s.attendance].sort((a, b) => Rules.percent(a) - Rules.percent(b));
  const worst = exempt ? null : rows.find(Rules.atRisk);
  const today = Dates.addDays(now, 0);
  const first = titleCase((s.profile?.name || "").split(" ")[0]);

  const dayNote = plan.day && !plan.day.instructional && plan.day.type !== "None" ? plan.day.type
    : plan.day?.instructional && plan.day.order !== Dates.weekday(now) ? `${Dates.dayName(plan.day.order).slice(0, 3)} order` : null;

  // The class now or next, and the one after it today.
  const slot = plan.now || plan.next;
  const after = slot && plan.inDays === 0 ? plan.today[plan.today.indexOf(slot) + 1] : null;
  const when = !slot ? "" : plan.now ? "Now" : plan.inDays === 0 ? "Next" : plan.inDays === 1 ? "Tomorrow" : Dates.dayName(Dates.weekday(plan.nextDate)).slice(0, 3);
  const keptNext = slot ? Points.forCourse(slot.course.courseCode).filter((p) => !p.done).length : 0;

  const due = s.assignments.flatMap((c) => c.items.map((a) => ({ c, a, d: Dates.vtop(a.due) })))
    .filter((x) => !x.a.updated && x.d && x.d >= today && Dates.between(today, x.d) <= 7);
  const exam = s.exams.map((e) => ({ e, d: Dates.vtop(e.date) })).filter((x) => x.d && x.d >= today).sort((a, b) => a.d - b.d)[0];
  const calExam = !exam && cal ? cal.days.find((d) => d.exam && d.date >= today) : null;
  const examIn = exam ? Dates.between(today, exam.d) : calExam ? Dates.between(today, calExam.date) : null;
  const examName = exam ? exam.e.type || "exam" : calExam?.type;

  // A chip for each course that has held a class, as Android shows them.
  const chips = rows.filter((r) => r.total > 0);
  const closest = rows.filter((r) => !Rules.atRisk(r)).sort((a, b) => Rules.canSkipNow(a) - Rules.canSkipNow(b))[0];
  const keptToday = Points.forDate(Dates.iso(now));
  const reminders = Points.live().filter((p) => p.remind && !p.done && new Date(p.remind) >= now && Dates.between(now, new Date(p.remind)) <= 2);

  const serious = s.feeds.remarks.filter((r) => /debar|revok/i.test(r.remark));
  const pending = s.feeds.feedback.filter((f) => !f.done);
  const open = s.feeds.windows.filter((w) => w.open);
  const changes = Yours.data.changes || [];
  const gap = Yours.data.breakHints && plan.done > 0 && !plan.now && !plan.inDays && plan.next?.meeting.start - plan.minute >= 30;
  const hints = () => {
    const end = plan.next.meeting.start;
    const count = new Set(freeInGap(currentFriends(), plan.next.meeting.day, plan.minute, end).map((w) => w.id)).size;
    const soon = due.filter(({ d }) => Dates.between(today, d) <= 1);
    return h("div.row.wrap", null, button("Free until " + Dates.clock(end) + " · " + count + " friends free",
      () => go("friends", { date: Dates.iso(today), start: plan.minute, end })),
      soon.length ? button(soon.length + " due by tomorrow", () => go("academics", { tab: 1 })) : null);
  };

  const page = h("div.page");
  const kept = h("div");
  const drawKept = () => {
    const list = Points.forDate(Dates.iso(now)).concat(reminders.filter((p) => p.date !== Dates.iso(now)));
    kept.replaceChildren(...[
      addPointBox(s, { date: Dates.iso(now), preferred: slot?.course.courseCode, onadd: drawKept }),
      list.length ? h("div.points", { style: { marginTop: "4px" } }, list.map((p) => pointRow(p, drawKept, { date: p.date !== Dates.iso(now) }))) : null,
    ].filter(Boolean));
  };
  drawKept();

  const keptBlock = [
    h("div.hubhead", null, h("h2", null, "Kept today"), h("button.linkish", { type: "button", onclick: () => go("notes") }, "All notes")),
    kept,
  ];
  page.append(...[
    h("div.todayhead", null,
      App.mobile ? h("div.wordmark.phoneonly.grow", null, wordmark()) : null,
      h("div.mono.grow.todaydate", null, [now.toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" }), shortSemester(s.semester.name), dayNote, App.syncing ? "Syncing" : null].filter(Boolean).join(" · ")),
      iconButton("search", "Search (Ctrl+K)", () => Palette.open()),
      iconButton("note", "Notes (N)", () => go("notes")),
      App.mobile ? h("span.phoneonly", null, avatar(44, () => go("settings"))) : null),
    h("h1.greeting", { style: { margin: "6px 0 18px" } }, first ? `${greeting(now.getHours())}, ${first}.` : greeting(now.getHours())),

    gap ? hints() : null,
    h("div.todaygrid", null,
      todayPicture(s),
      worst
        ? tile(".accent.dots", () => openClass(worst), `${worst.courseName} at risk`, h("div.tilebody", null,
          h("div.label", null, "At risk"),
          h("div.display.riskfig", null, `${Rules.shown(worst)}`),
          h("div.strong.riskname", null, worst.courseName),
          h("div.grow"),
          h("div.label", null, App.mobile ? `Go to next ${Rules.mustAttend(worst)}` : `${Rules.isLab(worst.classType) ? "Lab · " : ""}Go to the next ${Rules.mustAttend(worst)}`)))
        : tile("", () => go("attendance"), "Attendance", h("div.tilebody", null,
          h("div.label", null, exempt ? "CGPA 9+ · exempt" : "All above 75"),
          h("div.display.riskfig", null, String(rows.length)),
          h("div.strong", null, rows.length === 1 ? "course" : "courses"),
          h("div.grow"),
          closest ? h("div.label", null, `Closest · ${codeFor(closest)} · skip ${Rules.canSkipNow(closest)}`) : null))),

    chips.length ? h("div.chipsrow", { style: { "--across": String(evenAcross(chips.length, 6)) } }, chips.map((r) => tile(Rules.atRisk(r) && !exempt ? ".coursechip.accent" : ".coursechip", () => openClass(r), `${r.courseName}, ${Rules.percent(r)} percent`,
      h("div", { style: { width: "100%" } }, h("div.display", null, Rules.figure(r)), h("div.label", { style: { marginTop: "4px" } }, codeFor(r)))))) : null,

    h("div.quad", null,
      slot
        ? tile("", () => (slot.attendance ? openClass(slot.attendance) : null), `${when} ${slot.course.courseName}`, h("div.tilebody", null,
          h("div.label.accent", null, [when, slot.course.venue].filter(Boolean).join(" · ")),
          h("div.display.classfig", null, Dates.clock(slot.meeting.start)),
          h("div.strong.classname", null, slot.course.courseName),
          small([slot.isLab ? "Lab" : "Theory", `ends ${Dates.clock(slot.meeting.end)}`, keptNext ? `${keptNext} kept` : null].filter(Boolean).join(" · ")),
          h("div.grow"),
          slot.course.venue && here().map && !App.mobile ? h("div", { style: { marginTop: "10px" } }, h("span.linkish", { role: "button", tabindex: "0", onclick: (e) => { e.stopPropagation(); go("map", { find: slot.course.venue }); } }, `Find ${slot.course.venue} →`)) : null))
        : h("div.tile", null, h("div.tilebody", null, h("div.label", null, "Classes"), h("div.display", { style: { fontSize: "2.4rem", marginTop: "10px" } }, "None ahead"), small(s.timetable.length ? "Nothing in the next three weeks." : `No timetable for ${s.semester.name} yet.`))),
      h("div.side2", null,
        tile("", () => go("academics", { tab: 1 }), `${due.length} due this week`, h("div.tilebody", null, h("div.display.sidefig", null, String(due.length)), h("div.grow"), h("div.label", null, "Due this week"))),
        tile(examIn != null && examIn <= 7 ? ".dots" : ".dots", () => go(exam ? "examboard" : "week", exam ? null : { mode: 2 }), examIn != null ? `${examIn} days to ${examName}` : "No exam ahead",
          h("div.tilebody", null, h("div.display.sidefig", null, examIn == null ? "–" : examIn === 0 ? "Today" : `${examIn}d`), h("div.grow"), h("div.label", null, examIn == null ? "No exam ahead" : `To ${examName}`))))),

    after ? tile(".nextrow", () => (after.attendance ? openClass(after.attendance) : null), `Then ${after.course.courseName}`,
      h("span.label.accent", null, "Then"), h("span.strong.grow", { style: { fontSize: "1.05rem" } }, `${Dates.clock(after.meeting.start)} ${after.course.courseName}`), h("span.label", null, after.course.venue || "")) : null,

    // Android puts Pinned straight after the tiles; a phone keeps today's points under it.
    App.mobile ? null : keptBlock,

    h("div.hubhead", null, h("h2", null, "Pinned")),
    h("div.hub", null, (App.mobile
      ? [here().mess ? ["Mess", "food", "mess"] : ["Library", "book", "library"], ["Leave", "leave", "leave"], ["Marks", "marks", "academics", { tab: 0 }], ["Notes", "note", "notes"]]
      : [here().mess ? ["Mess", "food", "mess"] : ["Library", "book", "library"], ["Leave", "leave", "leave"], ["Marks", "marks", "academics", { tab: 0 }], here().map ? ["Map", "map", "map"] : null, ["Notes", "note", "notes"], ["Exam board", "calendar", "examboard"]])
      .filter(Boolean).map(([t, ic, r, a]) => tile(".small", () => go(r, a), t, icon(ic), h("span", null, t)))),
    App.mobile ? keptBlock : null,

    serious.length || pending.length || open.length || s.feeds.proctorNote ? [h("h2", null, "From VTOP"), h("div.index", null,
      serious.map((r) => h("div.indexrow", null, h("div.indexhead", { style: { cursor: "default" } }, h("span.label.accent", { style: { width: "110px" } }, "Remark"), h("div.grow.strong", null, `${r.name}: ${r.remark}`)))),
      open.length ? h("div.indexrow", null, h("button.indexhead", { type: "button", onclick: () => go("windows") }, h("span.label", { style: { width: "110px" } }, "Open"), h("div.grow.strong", null, open.map((w) => w.title).join(", ")))) : null,
      pending.length ? h("div.indexrow", null, h("div.indexhead", { style: { cursor: "default" } }, h("span.label", { style: { width: "110px" } }, "Feedback"), h("div.grow", null, h("div.strong", null, `${pending.length} form${pending.length > 1 ? "s" : ""} pending`), small("A pending mandatory one can lock VTOP's menus.")))) : null,
      s.feeds.proctorNote ? h("div.indexrow", null, h("div.indexhead", { style: { cursor: "default" } }, h("span.label", { style: { width: "110px" } }, "Proctor"), h("div.grow", null, s.feeds.proctorNote))) : null)] : null,

    changes.length ? [h("h2", null, "Latest changes"), h("div.index", null, changes.map((c) => h("div.indexrow", null, h("div.indexhead", { style: { cursor: "default", padding: "10px 0" } }, h("span.mono", { class: c.startsWith("−") ? "accent" : "", style: { width: "20px" } }, c[0]), h("div.grow", null, c.slice(2))))))] : null,
  ].flat(Infinity).filter(Boolean));
  return page;
}

/** How many to a row so rows come out even: five make one row of five, eight two of four. */
const evenAcross = (n, most) => { const lines = Math.ceil(n / most) || 1; return Math.ceil(n / lines); };

const dayWord = (n) => (n === 0 ? "Today" : n === 1 ? "Tomorrow" : `${n} days`);

function pastPapers(code) {
  const [name, directory] = {
    vellore: ["ExamCooker", "https://examcooker.acmvit.in/past_papers"],
    chennai: ["V Help", "https://www.vhelpcc.com/"],
    ap: ["PaperVault", "https://kunal4060.github.io/papervault/"],
    bhopal: ["VIT Bhopal PYQ", "https://vitbhopal-pyq.vercel.app/vit-bhopal-pyq"],
  }[App.campus];
  const key = (code || "").trim().toUpperCase();
  const direct = App.campus === "vellore" && /^[A-Z]{3,5}[0-9]{3,4}[A-Z]?$/.test(key);
  const open = (url) => () => api("open_link", { url }).catch(toast);
  return h("div.row.wrap", { style: { margin: "8px 0" } },
    direct ? button(`${key} papers ↗`, open(directory + "/" + key)) : null,
    button(direct ? "All papers · ExamCooker ↗" : `Past papers · ${name} ↗`, open(directory)));
}

function examCard(e, d, today) {
  const n = d ? Dates.between(today, d) : null;
  const room = e.venue === "-" ? "" : e.venue;
  return h("div.card", null,
    h("div.row", { style: { alignItems: "flex-start" } },
      h("div", { style: { width: "70px" } }, h("div.display", { style: { fontSize: "2.4rem" } }, d ? d.getDate() : "?"), h("div.label", null, d ? d.toLocaleDateString("en-GB", { month: "short", weekday: "short" }) : "")),
      h("div.grow", null,
        h("div.strong", null, e.courseName),
        small([e.time, e.session].filter(Boolean).join(" · ")),
        small(room || e.seat ? [room, e.seat && `Seat ${e.seat}`].filter(Boolean).join(" · ") : "Room and seat not out yet")),
      n != null && n >= 0 ? h("span.badge", { class: n <= 3 ? "on" : "" }, dayWord(n)) : null),
    pastPapers(e.courseCode));
}

// ---- attendance -----------------------------------------------------------------------------------

function screenAttendance(s) {
  const now = new Date();
  const week = weekOf(s, App.slots);
  const cal = calendarOf(s.calendar);
  const exempt = Rules.exempt(s);
  const all = [...s.attendance].sort((a, b) => Rules.percent(a) - Rules.percent(b));
  const risky = exempt ? 0 : all.filter(Rules.atRisk).length;
  const marked = all.reduce((n, r) => n + (r.marked || 0), 0);
  let filter = 0;
  const opened = new Set(all.filter(Rules.atRisk).slice(0, 1).map(Rules.key));
  const tabs = h("div.segments", { role: "tablist" });
  const list = h("div.index");
  const draw = () => {
    tabs.replaceChildren(...["All", "Theory", "Lab"].map((t, i) => h("button.tab", { type: "button", role: "tab", "aria-selected": i === filter, class: i === filter ? "on" : "", onclick: () => { filter = i; draw(); } }, t)));
    const rows = all.filter((r) => filter === 0 || (filter === 2) === Rules.isLab(r.classType));
    list.replaceChildren(...rows.map((r, i) => row(r, i)));
    if (!rows.length) list.replaceChildren(empty(all.length ? "None of that kind." : `VTOP has no attendance for ${s.semester.name} yet.`));
  };
  const row = (r, i) => {
    const key = Rules.key(r);
    const left = remainingFor(r, week, cal, now);
    const bad = Rules.atRisk(r) && !exempt;
    const recovery = bad && remainingFor(r, week, cal, now, Rules.mustAttend(r));
    const remark = s.feeds.remarks.find((x) => x.code === r.courseCode && (!x.type || Rules.isLab(x.type) === Rules.isLab(r.classType)));
    const days = (s.history[key] || []).slice().sort((a, b) => Dates.vtop(a.date) - Dates.vtop(b.date));
    const mine = new Set((Yours.data.corrections || []).filter((c) => c.course === key && Corrections.state(c, s) === "waiting").map((c) => `${c.date}|${c.slot}`));
    const isOpen = opened.has(key);
    const caption = [Rules.isLab(r.classType) ? "Lab" : "Theory", bad ? `${r.attended} of ${r.total}` : Rules.atRisk(r) ? "exempt" : `can skip ${Rules.canSkipNow(r)}`, r.marked ? `+${r.marked} marked` : null].filter(Boolean).join(" · ");
    return h("div.indexrow", null,
      h("button.indexhead", { type: "button", "aria-expanded": isOpen, onclick: () => { if (isOpen) opened.delete(key); else opened.add(key); draw(); } },
        h("span.gauge", { class: bad ? "bad" : "", "aria-hidden": "true" }, h("i", { style: { height: `${Math.min(100, Math.max(0, Rules.percent(r)))}%` } })),
        h("div.grow", null, h("div.strong", { style: { fontSize: "1.15rem" } }, r.courseName), small(caption)),
        h("span.pct", { class: bad ? "bad" : "" }, `${Rules.shown(r)}`)),
      isOpen ? h("div.indexbody", null,
        attendanceBar(r),
        h("div.label.right", null, "75 line"),
        recovery ? small("Earliest 75% · " + Dates.short(recovery) + " if you attend every class") : null,
        button("Course overview", () => go("overview", { code: r.courseCode })),
        h("div.strong", { style: { fontSize: "1.1rem", margin: "10px 0 4px" } }, `${Rules.hint(r, left).replace(/^./, (c) => c.toUpperCase())}.`),
        remark && /debar|revok/i.test(remark.remark) ? h("div.err", null, `VTOP: ${remark.remark}`) : null,
        days.length ? [h("div.label", { style: { marginTop: "14px" } }, `Last ${Math.min(12, days.length)} classes`),
          h("div.strip", null, days.slice(-12).map((d) => h("i", { class: d.status === "Absent" ? (mine.has(`${d.date}|${d.slot}`) ? "m" : "a") : "", title: `${dayLabel(d.date)} · ${d.slot} · ${d.status}` })))] : null,
        h("div.row.wrap", { style: { marginTop: "14px" } }, button("Open the class", () => openClass(r), "ink"), button("Plan a leave", () => go("leave")), button("Marked wrong?", () => go("corrections")), button("Calculator", () => Calculator.open(r)))) : null);
  };
  draw();
  return h("div.page", null,
    h("div.title", null, h("h1", null, "Attendance"), iconButton("search", "Search (Ctrl+K)", () => Palette.open())),
    h("div.sub", null, `${all.length} course${all.length === 1 ? "" : "s"} · `, exempt ? "CGPA 9+ · exempt" : h("span", { style: { color: risky ? "var(--accent)" : "" } }, `${risky} under 75`), marked ? ` · ${marked} marked counted in` : "", " · worst first"),
    tabs, list);
}

// ---- academics ------------------------------------------------------------------------------------

const ACADEMICS = ["Marks", "Assignments", "Exams", "Grades", "Materials", "Faculty", "Notes"];

function screenAcademics(s, args = {}) {
  let tab = args.tab ?? 0;
  const body = h("div");
  const tabs = h("div.tabs", { role: "tablist" });
  const draw = () => {
    tabs.replaceChildren(...ACADEMICS.map((t, i) => h("button.tab", { type: "button", role: "tab", "aria-selected": i === tab, class: i === tab ? "on" : "", onclick: () => { tab = i; args = {}; draw(); } }, t)));
    body.replaceChildren(([marksTab, assignmentsTab, examsTab, gradesTab, materialsTab, facultyTab, (x, a) => screenNotes(x, { ...a, embedded: true })][tab])(s, args));
  };
  draw();
  return h("div.page", null, h("div.title", null, h("h1", null, "Study"), iconButton("search", "Search (Ctrl+K)", () => Palette.open())),
    h("div.sub", null, [shortSemester(s.semester.name), s.grades?.cgpa != null ? `CGPA ${(Math.floor(s.grades.cgpa * 100) / 100).toFixed(2)}` : null, `${Points.live().filter((p) => !p.done).length} kept`].filter(Boolean).join(" · ")), tabs, body);
}

const num = (n) => (n == null ? "–" : Number.isInteger(n) ? String(n) : String(+n.toFixed(2)));

function screenOverview(s, { code }) {
  const courses = s.timetable.filter((c) => c.courseCode === code);
  const rows = s.attendance.filter((r) => r.courseCode === code);
  const marks = s.marks.filter((c) => c.courseCode === code);
  const tasks = s.assignments.filter((c) => c.courseCode === code).flatMap((c) =>
    c.items.map((a) => button(a.title + " · " + (a.updated ? "Submitted" : a.due), () => go("assignment", { classId: c.classId, code: a.code }))));
  const now = new Date(), week = weekOf(s, App.slots), cal = calendarOf(s.calendar);
  let next;
  for (let i = 0; i < 31 && !next; i++) {
    const day = Dates.addDays(now, i);
    const slot = classesOn(week, day, cal).find((x) => x.course.courseCode === code && (i || x.meeting.start >= now.getHours() * 60 + now.getMinutes()));
    if (slot) next = "Next · " + Dates.short(day) + " · " + Dates.clock(slot.meeting.start) + " · " + slot.course.venue;
  }
  return h("div.page.stack", null, pageTitle(courses[0]?.courseName || rows[0]?.courseName || marks[0]?.courseName || code, code),
    next ? h("div.strong", null, next) : null,
    h("div.row.wrap", null, courses.map((c) => button([c.faculty, c.slot, c.venue].filter(Boolean).join(" · ") || code,
      () => go("academics", { tab: 5, faculty: c.faculty }))),
      rows.map((r) => button(r.classType + " · " + Rules.shown(r), () => go("klass", { key: Rules.key(r) })))),
    h("div.row.wrap", null, button("Class notes · " + Points.forCourse(code).length, () => go("klass", { code })),
      button("Materials", () => go("academics", { tab: 4, code }))), pastPapers(code),
    tasks.length ? [h("h2", null, "Tasks"), tasks] : null,
    s.exams.filter((e) => e.courseCode === code).map((e) => examCard(e, Dates.vtop(e.date), now)),
    marks.length ? marksTab({ ...s, marks }, true) : null);
}

function marksTab(s, overview = false) {
  if (!s.marks.length) return empty(`No marks for ${s.semester.name} yet.`);
  return h("div.grid2", null, s.marks.map((c) => {
    const total = c.items.reduce((t, m) => t + (m.weighted ?? 0), 0);
    const of = c.items.filter((m) => m.scored != null).reduce((t, m) => t + (m.weightage ?? 0), 0);
    return h("div.card.exams", null,
      overview === true ? null : button("Course overview", () => go("overview", { code: c.courseCode })),
      h("div.row", null,
        h("div.grow", null, h("div.strong", null, c.courseName), small(`${c.courseCode} · ${c.courseType}`)),
        h("div.right", null, h("div.big", null, num(+total.toFixed(2))), small(`of ${num(of)}`))),
      h("hr.rule"),
      c.items.length ? c.items.map((m) => h("div.row", { style: { padding: "2px 0" } },
        h("div.grow", null, h("div.strong", null, m.title), m.remark ? small(m.remark) : m.status && !/present/i.test(m.status) ? small(m.status) : null),
        h("div.right", null, h("div.strong", null, m.scored == null ? "–" : `${num(m.scored)}/${num(m.max)}`), small(m.weighted == null ? "" : `${num(m.weighted)} of ${num(m.weightage)}`)))) : small("Nothing yet."));
  }));
}

function assignmentsTab(s) {
  if (!s.assignments.length) return empty(`No assignments for ${s.semester.name} yet.`);
  const today = Dates.addDays(new Date(), 0);
  return h("div.stack", null, h("div.row.wrap", null, button("Scan to PDF", () => go("scanner")), moodleLink()), h("div.grid2", null, s.assignments.filter((c) => c.items.length).map((c) => h("div.card.assignments", null,
    h("div.strong", null, c.courseName), small(`${c.courseCode} · ${c.courseType}`),
    c.items.map((a) => {
      const d = Dates.vtop(a.due);
      const n = d ? Dates.between(today, d) : null;
      return h("div", null, h("hr.hair"),
        h("button.linkrow", { type: "button", onclick: () => go("assignment", { classId: c.classId, code: a.code }) },
          h("div.row", null, h("div.grow", null, h("div.strong", null, a.title), small([a.due && `Due ${a.due}`, a.max != null && `${num(a.max)} marks`, a.updated ? `Uploaded ${a.updated}` : null].filter(Boolean).join(" · "))),
            a.updated ? h("span.badge", null, "Done") : n != null && n >= 0 ? h("span.badge", { class: n <= 3 ? "on" : "" }, dayWord(n)) : n != null && a.canUpload ? h("span.badge.on", null, "Overdue") : null)));
    })))));
}

function revisionCard(s, upcoming) {
  const now = new Date();
  if (!upcoming.some(({ d }) => d > now)) return null;
  const week = weekOf(s, App.slots), cal = calendarOf(s.calendar);
  const meetings = (day) => classesOn(week, day, cal).map((x) => x.meeting);
  const actions = (Yours.data.revision ||= {})["term:" + s.semester.id] ||= {};
  if (!actions.anchor || Dates.iso(new Date(actions.anchor)) !== Dates.iso(now) || actions.anchor > +now) {
    actions.anchor = +now;
    Yours.save().catch(() => toast("Could not save today’s plan."));
  }
  const blocks = revisionAgenda(now, upcoming, meetings, actions);
  const skipped = blocks.filter((b) => b.status === "Skipped").length;
  const redistribute = async () => {
    const changes = redistributeSkipped(blocks, now, upcoming, meetings);
    Object.assign(actions, changes);
    await Yours.save();
    card.replaceWith(revisionCard(s, upcoming));
    toast("Rescheduled " + Object.keys(changes).length + " of " + skipped + " skipped sessions.");
  };
  const record = async (id, patch) => {
    actions[id] = { ...actions[id], ...patch };
    await Yours.save();
    card.replaceWith(revisionCard(s, upcoming));
  };
  const row = (b) => {
    const { day, start, e, id, status } = b;
    const options = revisionOptions(b, now, upcoming, blocks, meetings);
    return h("div", null, h("button.linkrow", { type: "button", onclick: () => go("overview", { code: e.courseCode }) },
      h("div.row.wrap", null, h("div.strong", null, Dates.short(day), " · ", Dates.clock(start), "–", Dates.clock(start + 45)),
        h("div.grow", null, e.courseCode, " · ", e.courseName), small("Course →"))),
      status ? button(status + " · Undo", () => record(id, { status: null })) :
        h("div.row.wrap", null, button("Done", () => record(id, { status: "Completed" })),
          button("Skip", () => record(id, { status: "Skipped" })),
          h("details", null, h("summary.linkrow", null, "Move"),
            options.length ? options.map((o) => button(Dates.short(o.day) + " · " + Dates.clock(o.start),
              () => record(id, { move: { day: Dates.iso(o.day), start: o.start } }))) : small("No other free slot before this exam"))));
  };
  const card = h("div.card", null, h("div.strong", null, "Revision plan"),
    small(Object.values(actions).filter((a) => a.status === "Completed").length + " completed this term"),
    small(blocks.length ? "Next 7 days · 45 minutes each" : "No available sessions in the next seven days"),
    !s.timetable.length ? small("No timetable yet. Check for clashes.") : null,
    skipped ? button("Reschedule skipped · " + skipped, redistribute) : null,
    blocks.slice(0, 2).map(row),
    blocks.length > 2 ? h("details", null, h("summary.linkrow", null, (blocks.length - 2) + " more sessions"), blocks.slice(2).map(row)) : null);
  return card;
}

function examsTab(s) {
  const today = Dates.addDays(new Date(), 0);
  const dated = s.exams.map((e) => ({ e, d: Dates.vtop(e.date) })).filter((x) => x.d).sort((a, b) => a.d - b.d);
  const upcoming = dated.filter((x) => x.d >= today);
  const past = dated.filter((x) => x.d < today);
  return h("div.stack", null,
    h("div.row.wrap", null, upcoming.length ? button("Exam board: every paper at a glance", () => go("examboard"), "solid") : null, button("Make-up, arrear and other exams", () => go("otherexams"))),
    revisionCard(s, upcoming),
    upcoming.length ? h("div.grid2", null, upcoming.map(({ e, d }) => examCard(e, d, today))) : empty("Your exam schedule shows here once VTOP publishes it."),
    past.length ? [h("h2", null, "Past"), h("div.grid2", { style: { opacity: 0.7 } }, past.map(({ e, d }) => examCard(e, d, today)))] : null);
}

function gradesTab(s) {
  const g = s.grades;
  const counts = {};
  for (const e of g?.entries || []) if (e.grade) counts[e.grade] = (counts[e.grade] || 0) + e.credits;
  return h("div.stack", null,
    h("div.card.exams", null, h("div.row", null, h("div.grow", null, label("CGPA"), small(g?.creditsEarned != null ? `${num(g.creditsEarned)} credits earned` : "")), h("div.big", null, g?.cgpa != null ? (Math.floor(g.cgpa * 100) / 100).toFixed(2) : "–"))),
    h("div.row.wrap", null, button("Semester GPA", () => go("grades")), button("Curriculum", () => go("curriculum"))),
    semesterPlanner(s),
    Object.keys(counts).length ? [h("h2", null, "Credits by grade"), h("div.chips", null, ["S", "A", "B", "C", "D", "E", "F", "N"].filter((x) => counts[x]).map((x) => h("span.badge", null, `${x}: ${num(counts[x])}`)))] : null,
    g?.curriculum?.length ? [h("h2", null, "Credits"), h("div.grid2", null, g.curriculum.map((c) => h("div.card", null, h("div.row", null, h("div.grow.strong", null, c.name), h("span", null, `${num(c.earned)}/${num(c.required)}`)))))] : null,
    g?.entries?.length ? [h("h2", null, "Grade history"), plainTable({ headers: ["Code", "Course", "Credits", "Grade", "Exam"], rows: Grades.merged(g.entries).map((e) => [e.courseCode, e.courseTitle, num(e.credits), e.grade ?? "–", e.examMonth]) })] : empty("No grades yet. They appear after your first results."));
}

function plainTable(t) {
  const keep = t.headers.map((_, i) => i).filter((i) => !/^(#|s\.?\s?no\.?|sl\.?\s?no\.?)$/i.test(t.headers[i]));
  return h("div.scroll-x", null, h("table.t", null,
    h("thead", null, h("tr", null, keep.map((i) => h("th", null, t.headers[i])))),
    h("tbody", null, t.rows.map((r) => h("tr", null, keep.map((i) => h("td", null, r[i] ?? "")))))));
}

function facultyTab(s, args) {
  const box = h("div");
  sectionInto(box, "people", (p) => facultyBody(s, args, p));
  return box;
}

function facultyBody(s, args, people) {
  let q = args.faculty ? titleCase(args.faculty) : "";
  const details = new Map(s.faculty.map((f) => [facultyKey(f.name), f]));
  const courses = Object.values(s.timetable.filter((t) => t.courseCode).reduce((m, t) => ((m[t.courseCode] ||= []).push(t), m), Object.create(null)));
  const list = h("div.grid2");
  const draw = () => {
    const words = q.toLowerCase().split(" ").filter(Boolean);
    const found = courses.filter((parts) => words.every((w) => parts.map((p) => `${p.courseName} ${p.courseCode} ${p.faculty} ${p.slot} ${p.venue}`).join(" ").toLowerCase().includes(w)));
    list.replaceChildren(...found.map((parts) => h("div.card.classes", null,
      h("div.strong", null, parts[0].courseName), small(parts[0].courseCode),
      Object.values(parts.reduce((m, p) => ((m[facultyKey(p.faculty)] ||= []).push(p), m), Object.create(null))).map((same) => {
        const who = same[0].faculty;
        const f = details.get(facultyKey(who));
        return h("div", null, h("hr.hair"),
          label(`${same.map((x) => (Rules.isLab(x.courseType) ? "Lab" : "Theory")).join(" + ")} · ${same.map((x) => x.slot).join(", ")}`),
          h("div.strong", null, titleCase(who || "Not assigned yet")),
          f ? small([f.designation, [f.department, f.school].filter(Boolean).join(", ")].filter(Boolean).join(" · ")) : null,
          h("div.row.wrap", { style: { marginTop: "5px" } },
            ratingLink(f?.empId, who),
            f?.cabin && here().map ? button(`Cabin ${f.cabin}`, () => go("map", { find: f.cabin })) : null,
            f?.email ? button(f.email, () => api("open_link", { url: `mailto:${f.email}` })) : null));
      }))));
    if (!found.length) list.replaceChildren(empty(`None of your courses match "${q}".`));
  };
  draw();
  const person = (p) => {
    const get = (w) => p.fields.find(([k]) => k.toLowerCase().includes(w))?.[1] || "";
    return h("div.card", null, label(p.role), h("div.strong", null, titleCase(get("name"))), small(get("designation")),
      h("div.row.wrap", { style: { marginTop: "5px" } }, get("cabin") && here().map ? button(`Cabin ${get("cabin")}`, () => go("map", { find: get("cabin") })) : null, get("mail") ? button(get("mail"), () => api("open_link", { url: `mailto:${get("mail")}` })) : null));
  };
  return [
    h("input.field", { placeholder: "Course, code or any teacher", "aria-label": "Search faculty", value: q, oninput: (e) => { q = e.target.value; draw(); }, style: { marginBottom: "12px" } }),
    list,
    h("h2", null, "Who to ask"),
    h("div.grid2", null, people.proctor ? person(people.proctor) : null, (people.hodDean || []).map(person)),
    h("div", { style: { marginTop: "12px" } }, button("Look up anyone on VTOP", () => go("people"))),
  ];
}

function ratingLink(empId, name) {
  const slot = h("span");
  Reviews.load().then((book) => {
    const f = book.find(empId, name);
    if (f && f.reviewCount > 0) slot.append(button(`Rated ${Number(f.rating).toFixed(1)} · ${f.reviewCount} review${f.reviewCount > 1 ? "s" : ""}`, () => go("review", { id: f.id })));
  });
  return slot;
}

// ---- week -----------------------------------------------------------------------------------------

const WEEK_MODES = ["Week", "List", "Month"];
const PHONE_WEEK_MODES = ["Day", "Grid", "Month"];

/** One day, as Android's Week shows it: the week's days in a strip, then that day's classes in order. */
function dayView(s, week, cal, picked, onpick) {
  const now = new Date();
  const today = Dates.addDays(now, 0);
  const minute = now.getHours() * 60 + now.getMinutes();
  const dates = [...weekDates(now), Dates.addDays(weekDates(now)[0], 6)];
  const iso = Dates.iso(picked);
  const strip = h("div.daystrip", { role: "tablist" }, dates.map((d) => {
    const note = cal?.day(d);
    const off = !!cal && note && !note.instructional;
    const swapped = note?.order && note.order !== Dates.weekday(d);
    const on = Dates.iso(d) === iso;
    return h("button.daybox", { type: "button", role: "tab", "aria-selected": on, class: [on ? "on" : "", off ? "off" : "", d < today ? "past" : "", swapped && !on ? "dots" : ""].join(" "),
      "aria-label": `${d.toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long" })}${off ? ", no classes" : ""}${swapped ? `, runs ${Dates.dayName(note.order)}` : ""}`, onclick: () => onpick(d) },
    h("span.mono", null, d.toLocaleDateString("en-GB", { weekday: "short" }).slice(0, 2)), h("span.display", null, String(d.getDate())));
  }));
  const swapDay = dates.find((d) => { const n = cal?.day(d); return n?.order && n.order !== Dates.weekday(d); });
  const holidays = !!cal && dates.some((d) => { const n = cal.day(d); return n && !n.instructional; });
  const legend = swapDay || holidays ? h("div.daylegend", null,
    swapDay ? h("span", null, h("i.dotkey"), h("span.mono", null, `Runs ${Dates.dayName(cal.day(swapDay).order).slice(0, 3)}`)) : null,
    holidays ? h("span", null, h("i.offkey"), h("span.mono", null, "No classes")) : null) : null;
  const note = cal?.day(picked);
  const dayNote = note && !note.instructional && note.type !== "None" ? [note.type, note.note].filter(Boolean).join(": ") : null;
  const classes = classesOn(week, picked, cal);
  const exempt = Rules.exempt(s);
  const rows = [];
  classes.forEach((c, i) => {
    const m = c.meeting;
    const isToday = iso === Dates.iso(today);
    const live = isToday && minute >= m.start && minute < m.end;
    const done = picked < today || (isToday && minute >= m.end);
    const a = c.attendance;
    const risk = !exempt && a && Rules.atRisk(a);
    const type = c.isLab ? "Lab" : "Theory";
    const kept = Points.on(c.course.courseCode, iso).length;
    const where = [c.course.venue, type].filter(Boolean).join(" · ");
    rows.push(h("button.dayclass", { type: "button", class: done ? "done" : "", onclick: () => (a ? openClass(a) : null) },
      h("div.when", null, h("div.display", { class: live ? "accent" : "" }, Dates.clock(m.start)), h("div.mono", null, Dates.clock(m.end))),
      live
        ? h("div.tile.accent.dots.grow", null, h("div.tilebody", null, h("div.label", null, `Now · ${m.end - minute} min left`), h("div.strong", null, c.course.courseName), h("div.small", null, where)))
        : h("div.grow", null, h("div.strong.name", null, c.course.courseName),
          risk && !done ? h("div.small", null, h("b.accent", null, `${Rules.shown(a)} · don't miss`), ` · ${where}`) : h("div.small", null, [where, a && !done ? `${Rules.shown(a)}` : null].filter(Boolean).join(" · "))),
      kept ? h("span.kept", null, icon("note", 16), h("span.mono", null, String(kept))) : null));
    const next = classes[i + 1];
    const gap = next ? next.meeting.start - m.end : 0;
    if (gap >= 30) {
      const friends = currentFriends();
      const count = new Set(freeInGap(friends, m.day, m.end, next.meeting.start).map((w) => w.id)).size;
      rows.push(h("button.freerow", { type: "button", style: { width: "100%" },
        onclick: () => go("friends", { date: iso, start: m.end, end: next.meeting.start }) },
        h("span.mono.when", null, Dates.clock(m.end)), h("span.mono", null, howLong(gap) + " free · " +
          (friends.length ? count + " free ≥30 min" : "Find a friend") + " →")));
    }
  });
  return h("div", null, strip, legend, dayNote ? h("div.mono.accent", { style: { marginTop: "8px" } }, dayNote) : null,
    h("div.dayrule"),
    rows.length ? rows : h("div.mono", { style: { textAlign: "center", marginTop: "18px" } }, s.timetable.length ? "No classes" : "No timetable yet"));
}

function screenWeek(s, args = {}) {
  const week = weekOf(s, App.slots);
  const cal = calendarOf(s.calendar);
  const now = new Date();
  let mode = args.mode ?? 0;
  const body = h("div");
  const tabs = h("div.segments", { role: "tablist" });
  const dates = weekDates(now);
  const span = `${dates[0].getDate()}–${dates.at(-1).getDate()} ${dates.at(-1).toLocaleDateString("en-GB", { month: "short" })}`;
  const left = cal?.daysLeft(now);
  // A phone opens on one day, as Android does; the grid is one tap away.
  let day = Dates.addDays(now, 0);
  const draw = () => {
    tabs.replaceChildren(...(App.mobile ? PHONE_WEEK_MODES : WEEK_MODES).map((t, i) => h("button.tab", { type: "button", role: "tab", "aria-selected": i === mode, class: i === mode ? "on" : "", onclick: () => { mode = i; draw(); } }, t)));
    body.replaceChildren(App.mobile && mode === 0 ? dayView(s, week, cal, day, (d) => { day = d; draw(); })
      : mode === 0 || (App.mobile && mode === 1) ? gridView(week, cal) : mode === 1 ? listView(week, cal) : calendarView(s, week, cal));
  };
  draw();
  return h("div.page", null,
    h("div.title", null, h("h1.grow", null, "Week"), iconButton("search", "Search (Ctrl+K)", () => Palette.open())),
    h("div.sub", null, [span, shortSemester(s.semester.name), left > 0 ? `${left} days left` : null, cal?.group ? `Group ${cal.group}` : null].filter(Boolean).join(" · ")),
    tabs, body);
}

function weekDates(today) {
  const wd = Dates.weekday(today);
  const monday = wd === 7 ? Dates.addDays(today, 1) : Dates.addDays(today, 1 - wd);
  return [0, 1, 2, 3, 4, 5].map((i) => Dates.addDays(monday, i));
}

function gridView(week, cal) {
  const today = new Date();
  const minute = today.getHours() * 60 + today.getMinutes();
  const dates = weekDates(today);
  const lanes = dates.map((d) => ({ d, classes: classesOn(week, d, cal) }));
  const all = lanes.flatMap((l) => l.classes.map((c) => c.meeting));
  const first = Math.floor(Math.min(480, ...all.map((m) => m.start)) / 60);
  const last = Math.ceil(Math.max(1080, ...all.map((m) => m.end)) / 60);
  const hourH = 54;
  const height = (last - first) * hourH;
  const grid = h("div.week", { style: { gridTemplateColumns: `48px repeat(${dates.length}, minmax(0, 1fr))` } });
  grid.append(h("div.head"));
  for (const { d } of lanes) {
    const note = cal?.day(d);
    grid.append(h("div.head", { title: note?.note || "", style: Dates.iso(d) === Dates.iso(today) ? { color: "var(--accent)" } : null }, d.toLocaleDateString("en-GB", { weekday: "short", day: "numeric" }),
      note && note.order && note.order !== Dates.weekday(d) ? h("div.small", null, `${Dates.dayName(note.order).slice(0, 3)} order`) : note && !note.instructional && note.type !== "None" ? h("div.small", null, note.type) : null));
  }
  grid.append(h("div", { style: { position: "relative", height: `${height}px` } }, Array.from({ length: last - first }, (_, i) => h("div.hour", { style: { position: "absolute", top: `${i * hourH}px`, left: 0, right: 0 } }, String(first + i).padStart(2, "0")))));
  for (const { d, classes } of lanes) {
    const isToday = Dates.iso(d) === Dates.iso(today);
    grid.append(h("div.lane", { class: isToday ? "today" : "", style: { height: `${height}px` } },
      Array.from({ length: last - first }, (_, i) => h("div.line", { style: { top: `${i * hourH}px` } })),
      classes.map((c) => {
        const live = isToday && minute >= c.meeting.start && minute < c.meeting.end;
        const kept = Points.on(c.course.courseCode, Dates.iso(d)).length;
        return h("div.slot", { class: [c.isLab ? "lab" : "", live ? "now" : ""].join(" "), role: "button", tabindex: "0", title: `${c.course.courseName} · ${c.course.venue}`,
          onclick: () => (c.attendance ? openClass(c.attendance) : null),
          style: { top: `${((c.meeting.start - first * 60) / 60) * hourH + 1}px`, height: `${((c.meeting.end - c.meeting.start) / 60) * hourH - 3}px` } },
        h("div.strong.clip", null, shortName(c.course.courseName)), h("div.clip.small", { style: { color: "inherit", opacity: 0.75 } }, `${Dates.clock(c.meeting.start)} · ${c.course.venue}${kept ? ` · ${kept} kept` : ""}`));
      })));
  }
  return h("div.scroll-x", null, h("div", { style: { minWidth: "680px" } }, grid));
}

const shortName = (n) => (n.length <= 18 ? n : n.split(/\s+/).filter((w) => !SKIP_WORDS.has(w.toLowerCase())).map((w) => w[0]).join("").toUpperCase());

function listView(week, cal) {
  const today = new Date();
  return h("div.index", null, weekDates(today).map((d) => {
    const classes = classesOn(week, d, cal);
    const note = cal?.day(d);
    const isToday = Dates.iso(d) === Dates.iso(today);
    return h("div.indexrow", { style: { padding: "14px 0" } },
      h("div.row", { style: { alignItems: "baseline" } },
        h("div.display", { style: { fontSize: "2rem", width: "64px", color: isToday ? "var(--accent)" : "" } }, d.getDate()),
        h("div.grow", null, h("div.label", { class: isToday ? "accent" : "" }, `${d.toLocaleDateString("en-GB", { weekday: "long" })}${isToday ? " · today" : ""}`),
          note && !note.instructional && note.type !== "None" ? small([note.type, note.note].filter(Boolean).join(": ")) : null,
          classes.length ? classes.map((c) => h("button.linkrow", { type: "button", style: { padding: "4px 0" }, onclick: () => (c.attendance ? openClass(c.attendance) : null) },
            h("div.row", null, h("span.mono", { style: { width: "52px" } }, Dates.clock(c.meeting.start)), h("div.grow.strong.clip", null, c.course.courseName), h("span.label", null, c.course.venue)))) : small("No classes"))));
  }));
}

// ---- the month: a day's sheet, and what skipping would do -------------------------------------------

function calendarView(s, week, cal) {
  if (!cal || !cal.days.length) return empty("The academic calendar shows here once VTOP publishes it.");
  const now = new Date();
  const today = Dates.addDays(now, 0);
  const firstDay = cal.days[0].date;
  const lastDay = cal.days.at(-1).date;
  const monthIndex = (d) => d.getFullYear() * 12 + d.getMonth();
  const min = monthIndex(firstDay);
  const max = monthIndex(lastDay);
  let at = Math.min(max, Math.max(min, monthIndex(today)));
  let dir = 0;
  let picked = Dates.iso(today);
  let skipping = false;
  const plan = subjectLeave(s, week, cal, now);
  const box = h("div.calwrap");
  const hasClasses = (d) => classesOn(week, d, cal).length > 0 && (!cal.lastTheory || d <= (cal.lastLab > cal.lastTheory ? cal.lastLab : cal.lastTheory));

  const exams = s.exams.map((e) => ({ e, d: Dates.vtop(e.date) })).filter((x) => x.d && x.d >= today).sort((a, b) => a.d - b.d);
  const examOn = (iso) => exams.filter((x) => Dates.iso(x.d) === iso);

  const panel = () => {
    const skip = plan.days();
    if (!skip.size && !skipping) return null;
    const out = skip.size ? plan.results().filter((x) => x.missed > 0) : [];
    return h("div.skippanel", null, plan.picker(draw),
      h("div.row", null,
        h("div.grow", null, h("div.label.accent", null, "If you skip"), h("div.strong", null, skip.size ? `${skip.size} day${skip.size === 1 ? "" : "s"}: ${[...skip].sort().map((d) => Dates.short(Dates.parse(d))).join(", ")}` : "Pick the days you'd miss")),
        skip.size ? button("Clear", () => { plan.clear(); draw(); }) : null,
        button("Done", () => { skipping = false; plan.clear(); draw(); }, "ink")),
      out.map((x) => h("div.skiprow", null,
        h("div.grow", null, h("div.strong", null, x.row.courseName), h("div.label", null, `${Rules.isLab(x.row.classType) ? "Lab" : "Theory"} · −${x.missed}${x.between ? ` · +${x.between} before` : ""} · ${x.verdict === "Out of reach" ? "can't climb back" : x.verdict === "Safe" ? "stays above" : "can climb back"}`)),
        h("span.mono", null, Rules.figure(x.row)), h("span.mono", null, "→"),
        h("span.to", { style: { color: Rules.atRisk(x.after) && !Rules.exempt(s) ? "var(--accent)" : "" } }, `${Rules.shown(x.after)}`))),
      out.some((x) => x.between) ? small("Classes before then count as attended; holidays count for nothing.") : null,
      skip.size && !out.length ? small("No classes on those days.") : null);
  };

  const grid = () => {
    const y = Math.floor(at / 12);
    const m = at % 12;
    const first = new Date(y, m, 1);
    const count = new Date(y, m + 1, 0).getDate();
    const cells = Array.from({ length: Dates.weekday(first) - 1 }, () => h("span.blank"));
    for (let i = 1; i <= count; i++) {
      const date = new Date(y, m, i);
      const iso = Dates.iso(date);
      const d = cal.day(date);
      const exam = d?.exam || examOn(iso).length > 0;
      const off = d && !d.instructional && !d.exam && d.type !== "None";
      const swap = d?.instructional && d.order !== Dates.weekday(date);
      const kept = Points.forDate(iso).length;
      const text = exam ? (d?.exam ? d.type : examOn(iso)[0].e.type || "Exam") : swap ? `${Dates.dayName(d.order).slice(0, 3)} order` : off ? d.note || d.type : "";
      cells.push(h("button.day", {
        type: "button",
        class: [exam ? "exam" : "", off ? "off" : "", iso === Dates.iso(today) ? "today" : "", skipping && plan.eligible(date) && plan.selected(iso) ? "skip" : "", iso === picked && !skipping ? "picked" : ""].join(" "),
        "aria-label": `${Dates.long(date)}${text ? `, ${text}` : ""}${kept ? `, ${kept} kept` : ""}`,
        onclick: () => {
          if (skipping) {
            if (date < today || !hasClasses(date)) return;
            if (plan.eligible(date)) plan.set(iso, !plan.selected(iso));
          } else picked = iso;
          dir = 0;
          draw();
        },
      }, h("span.n", null, i), text ? h("span.t", { class: swap ? "swap" : "" }, text) : null, kept ? h("i.pt") : null));
    }
    return h("div.months", { class: dir < 0 ? "back" : "" }, h("div.cal", null, ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((x) => h("span.dow", null, x)), cells));
  };

  const sheet = () => {
    const date = Dates.parse(picked);
    const d = cal.day(date);
    const classes = classesOn(week, date, cal);
    const pts = Points.forDate(picked);
    const past = date < today;
    const type = d && !d.instructional && d.type !== "None" ? [d.type, d.note].filter(Boolean).join(" · ") : d?.instructional && d.order !== Dates.weekday(date) ? `Follows ${Dates.dayName(d.order)}` : null;
    const ex = examOn(picked);
    return h("aside.sheet", { "aria-label": Dates.long(date) },
      h("div.row", { style: { alignItems: "flex-end" } },
        h("div.dnum", null, date.getDate()),
        h("div.grow", null, h("div.label", null, date.toLocaleDateString("en-GB", { weekday: "long", month: "long" })),
          h("div.label", { class: type || picked === Dates.iso(today) ? "accent" : "" }, type || (picked === Dates.iso(today) ? "Today" : past ? "Past" : "")))),
      ex.length ? ex.map((x) => h("div.row", { style: { padding: "10px 0", borderBottom: "1px solid var(--rule)" } }, h("span.badge.on", null, x.e.type || "Exam"), h("div.grow.strong", null, x.e.courseName), h("span.label", null, x.e.time || ""))) : null,
      h("div.label", { style: { marginTop: "16px" } }, classes.length ? `${classes.length} class${classes.length === 1 ? "" : "es"}` : "No classes"),
      classes.map((c) => {
        const kept = Points.on(c.course.courseCode, picked).length;
        return h("button.classrow", { type: "button", onclick: () => (c.attendance ? openClass(c.attendance) : null) },
          h("span.mono", { style: { width: "46px" } }, Dates.clock(c.meeting.start)),
          h("div.grow", null, h("div.strong.clip", null, c.course.courseName), h("div.label", null, [c.course.venue, c.isLab ? "Lab" : "Theory", kept ? `${kept} kept` : null].filter(Boolean).join(" · "))),
          c.attendance ? h("span.strong", { style: { color: Rules.atRisk(c.attendance) ? "var(--accent)" : "" } }, `${Rules.shown(c.attendance)}`) : null);
      }),
      h("div.label", { style: { marginTop: "18px" } }, "Kept"),
      pts.length ? h("div.points", null, pts.map((p) => pointRow(p, draw))) : small(past ? "Nothing kept that day." : "Nothing kept for this day yet."),
      h("div", { style: { marginTop: "8px" } }, addPointBox(s, { date: picked, preferred: classes[0]?.course.courseCode, onadd: draw })),
      !past && classes.length ? h("div", { style: { marginTop: "16px" } }, h("button.btn.solid.wide", { type: "button", onclick: () => { skipping = true; plan.set(picked, true); draw(); } }, "If I skip this day")) : null);
  };

  const draw = () => {
    const y = Math.floor(at / 12);
    const m = at % 12;
    const name = new Date(y, m, 1).toLocaleDateString("en-GB", { month: "long" });
    const here = at === monthIndex(today);
    const move = (n) => { if (at + n < min || at + n > max) return; at += n; dir = n; draw(); };
    box.replaceChildren(
      h("div", null,
        panel(),
        h("div.monthnav", null,
          h("button.iconbtn", { type: "button", "aria-label": "Previous month", disabled: at <= min || null, onclick: () => move(-1) }, icon("back")),
          h("button.name", { type: "button", title: here ? "" : "Back to this month", onclick: () => { dir = at > monthIndex(today) ? -1 : 1; at = Math.min(max, Math.max(min, monthIndex(today))); draw(); } },
            h("div.display", null, name), h("div.label", { class: here ? "" : "accent" }, `${y} · ${here ? "this month" : "back to now"}`)),
          h("button.iconbtn", { type: "button", "aria-label": "Next month", disabled: at >= max || null, onclick: () => move(1) }, icon("next"))),
        grid(),
        h("div.legend", null, [["", "Classes"], ["exam", "Exam"], ["off", "Off"], ["skip", "Skipped"]].map(([c, t]) => h("span", null, h(`i${c ? `.${c}` : ""}`), t)),
          h("span", null, h("i", { style: { borderRadius: "50%", width: "7px", height: "7px", background: "var(--accent)", border: 0 } }), "Kept")),
        exams.length ? [h("h2", null, "Exams"), h("div.index", null, exams.slice(0, 8).map(({ e, d }) => h("div.indexrow", null,
          h("button.indexhead", { type: "button", style: { padding: "10px 0" }, onclick: () => { dir = monthIndex(d) - at; at = Math.min(max, Math.max(min, monthIndex(d))); picked = Dates.iso(d); draw(); } },
            h("span.mono", { style: { width: "84px" } }, d.toLocaleDateString("en-GB", { day: "numeric", month: "short" })), h("div.grow.strong.clip", null, e.courseName), h("span.label", null, e.type || ""), h("span.badge", { class: Dates.between(today, d) <= 3 ? "on" : "" }, dayWord(Dates.between(today, d)))))))] : null),
      skipping ? h("aside.sheet", null, h("div.label.accent", null, "Skip mode"), h("div.strong", { style: { fontSize: "1.2rem", margin: "6px 0" } }, "Pick a subject and tap a highlighted day to attend, or another class day to skip."), small("Only days ahead with classes. The panel shows where each course lands, assuming you attend everything else."), h("div", { style: { marginTop: "14px" } }, button("Done", () => { skipping = false; plan.clear(); draw(); }, "ink"))) : sheet());
  };
  // Arrow keys page the months while the calendar is on screen.
  const keys = (e) => {
    if (!box.isConnected) { removeEventListener("keydown", keys); return; }
    if (/^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName)) return;
    if (e.key === "ArrowLeft" && at > min) { at--; dir = -1; draw(); }
    else if (e.key === "ArrowRight" && at < max) { at++; dir = 1; draw(); }
  };
  addEventListener("keydown", keys);
  draw();
  return box;
}
