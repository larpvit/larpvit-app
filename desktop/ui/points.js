// Class points: one-line things you keep from a class ("bring the lab record", "ch 4 is in
// CAT 2"), each against the course and the day, any of them a reminder. They stay on this
// computer with the rest of what's yours. Plus the class page that holds them, the Notes
// library, and corrections you marked, counted into your attendance until VTOP catches up.
"use strict";

// ---- short names --------------------------------------------------------------------------------

const SKIP_WORDS = new Set(["and", "of", "the", "for", "in", "to", "with", "on", "a", "an", "&", "-", "i", "ii", "iii", "iv", "lab", "laboratory", "theory", "embedded"]);

/** Filler words go, then the first letter of every main word (Structured and Object-Oriented Programming → SOOP); one word gives its first three letters. */
function suggestCode(name) {
  const words = (name || "").split(/[^A-Za-z0-9]+/).filter((w) => w && !SKIP_WORDS.has(w.toLowerCase()));
  const out = !words.length ? (name || "").replace(/[^A-Za-z0-9]/g, "").slice(0, 3)
    : words.length === 1 ? words[0].slice(0, 3)
    : words.map((w) => w[0]).join("");
  return out.toUpperCase();
}

const codeFor = (row) => suggestCode(row.courseName) + (Rules.isLab(row.classType) ? "·L" : "");

/** "Fall Semester 2026-27 - VLR" → "Fall 26-27". */
function shortSemester(name) {
  const base = (name || "").split(" - ")[0].trim();
  const season = base.split(" ")[0] || base;
  const m = /20(\d\d)-(\d\d)/.exec(base);
  return m ? `${season} ${m[1]}-${m[2]}` : base;
}

// ---- points -------------------------------------------------------------------------------------

const Points = {
  all: () => (Yours.data.points ||= []),
  live: () => Points.all().filter((p) => !p.trashed),
  on: (code, date) => Points.live().filter((p) => p.course === code && p.date === date),
  forDate: (date) => Points.live().filter((p) => p.date === date),
  forCourse: (code) => Points.live().filter((p) => p.course === code),
  async add(course, date, text, remind) {
    const t = (text || "").trim();
    if (!t) return null;
    const p = { id: `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`, course, date, text: t, remind: remind || null, done: false, created: Date.now() };
    Points.all().push(p);
    await Yours.save();
    return p;
  },
  async update(id, change) {
    const p = Points.all().find((x) => x.id === id);
    if (!p) return;
    Object.assign(p, change);
    await Yours.save();
  },
  async remove(id) {
    Yours.data.points = Points.all().filter((x) => x.id !== id);
    await Yours.save();
  },
  /** "Calculus" for a course code, from this semester's timetable. */
  courseLabel(code) {
    const s = App.snapshot;
    const t = s?.timetable.find((x) => x.courseCode === code);
    return t ? (Names.all()[code] || t.courseName) : code;
  },
  chip(code) {
    const s = App.snapshot;
    const t = s?.timetable.find((x) => x.courseCode === code && !Rules.isLab(x.courseType)) || s?.timetable.find((x) => x.courseCode === code);
    return t ? suggestCode(Names.all()[code] || t.courseName) : code.slice(0, 4);
  },
  /** Reminders due this minute, for Alerts.tick. */
  due(now = new Date()) {
    return Points.live().filter((p) => p.remind && !p.done).filter((p) => {
      const at = new Date(p.remind);
      return at <= now && now - at < 6 * 3600e3;
    }).map((p) => ({ key: `pt:${p.id}|${p.remind}`, title: p.text, text: `${Points.courseLabel(p.course)} · kept ${Dates.short(Dates.parse(p.date))}` }));
  },
};

/** The courses with a class, for the course picker: one entry a course code. */
function coursesOf(s) {
  const seen = new Map();
  for (const t of s?.timetable || []) if (t.courseCode && !seen.has(t.courseCode)) seen.set(t.courseCode, Names.all()[t.courseCode] || t.courseName);
  return [...seen];
}

/** "Tomorrow 08:50" from an ISO local datetime. */
function whenText(iso) {
  const d = new Date(iso);
  if (isNaN(d)) return "";
  const n = Dates.between(new Date(), d);
  const day = n === 0 ? "Today" : n === 1 ? "Tomorrow" : n === -1 ? "Yesterday" : d.toLocaleDateString("en-GB", { day: "numeric", month: "short" });
  return `${day} ${Dates.clock(d.getHours() * 60 + d.getMinutes())}`;
}

/** A local "YYYY-MM-DDTHH:MM" for an input, [mins] from now or at a class's start. */
function localInput(d) {
  return `${Dates.iso(d)}T${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
}

/** One point as a row: tick it done, set or clear its reminder, throw it away. */
function pointRow(p, redraw, opts = {}) {
  const bell = h("input.field", { type: "datetime-local", value: p.remind || "", "aria-label": "Remind me at", style: { width: "210px", display: "none" }, onchange: async (e) => { await Points.update(p.id, { remind: e.target.value || null }); redraw(); } });
  return h("div.point", { class: p.done ? "done" : "" },
    h("button.iconbtn", { type: "button", title: p.done ? "Not done" : "Done", "aria-label": p.done ? "Mark not done" : "Mark done", style: { width: "26px", height: "26px" }, onclick: async () => { await Points.update(p.id, { done: !p.done }); redraw(); } }, p.done ? icon("close", 14) : null),
    opts.code !== false ? h("span.mono.accent.code", { style: { width: "54px", paddingTop: "4px" } }, Points.chip(p.course)) : null,
    h("div.text", null, h("div", null, p.text),
      h("div.when", null, [opts.date ? Dates.short(Dates.parse(p.date)) : null, p.remind ? `Bell · ${whenText(p.remind)}` : null].filter(Boolean).join(" · ")), bell),
    h("button.btn.quiet", { type: "button", title: "Remind me", onclick: () => { bell.style.display = bell.style.display === "none" ? "block" : "none"; if (!p.remind) { const d = new Date(Date.now() + 3600e3); d.setMinutes(0); bell.value = localInput(d); } bell.focus(); } }, icon("bell", 15)),
    h("button.btn.quiet", { type: "button", title: "Delete", onclick: async () => { await Points.remove(p.id); redraw(); } }, icon("trash", 15)));
}

/** A line to type a point into, for a course (or a picker) and a day. */
function addPointBox(s, { course, date, onadd, autofocus, preferred }) {
  const courses = coursesOf(s);
  const pick = course ? null : h("select.field", { "aria-label": "Course", style: { width: "190px", flex: "none" } }, courses.map(([code, name]) => h("option", { value: code }, name)));
  if (pick && preferred && courses.some(([c]) => c === preferred)) pick.value = preferred;
  const input = h("input.field", { placeholder: "Keep a point: due dates, what's in the test, what to bring", "aria-label": "New point", autofocus: autofocus || null,
    onkeydown: (e) => { if (e.key === "Enter") add(); } });
  const add = async () => {
    const code = course || pick?.value;
    if (!code) return;
    const p = await Points.add(code, date || Dates.iso(new Date()), input.value);
    if (p) { input.value = ""; onadd?.(p); }
  };
  if (!courses.length && !course) return small("Points need a timetable. They come with the next sync.");
  return h("div.addpoint", null, pick, input, button("Keep", add, "solid"));
}

// ---- corrections, counted in -------------------------------------------------------------------

/**
 * Classes you marked present or on duty that VTOP still shows absent, counted as attended: the
 * percentage you see is the one you'll have once it's fixed. History stays as VTOP has it, so
 * the corrections screen can still tell what's settled.
 */
Corrections.apply = (s) => {
  if (!s) return s;
  const open = new Map();
  for (const c of Yours.data.corrections || []) if (Corrections.state(c, s) === "waiting") open.set(c.course, (open.get(c.course) || 0) + 1);
  if (!open.size) return s;
  return {
    ...s,
    attendance: s.attendance.map((r) => {
      const n = open.get(Rules.key(r));
      if (!n) return r;
      const lines = s.history[Rules.key(r)] || [];
      const days = new Set(lines.map((d) => d.date));
      const double = Rules.isLab(r.classType) && r.total === 2 * days.size && lines.length === days.size;
      return { ...r, attended: Math.min(r.total, r.attended + n * (double ? 2 : 1)), marked: n };
    }),
  };
};

// ---- the class page -----------------------------------------------------------------------------

/** One course, theory or lab: where it stands, what you kept, the days VTOP has, its next classes. */
function screenClass(s, args) {
  const r = s.attendance.find((x) => Rules.key(x) === args.key) || s.attendance.find((x) => x.courseCode === args.code);
  const code = r?.courseCode || args.code;
  const page = h("div.page");
  const now = new Date();
  const week = weekOf(s, App.slots);
  const cal = calendarOf(s.calendar);
  const course = s.timetable.find((t) => t.courseCode === code && (!r || Rules.isLab(t.courseType) === Rules.isLab(r.classType))) || s.timetable.find((t) => t.courseCode === code);
  const draw = () => {
    const raw = App.snapshot ? Names.apply(App.snapshot) : s;
    const history = (raw.history[r ? Rules.key(r) : ""] || []).slice().sort((a, b) => Dates.vtop(b.date) - Dates.vtop(a.date));
    const left = r ? remainingFor(r, week, cal, now) : null;
    const upcoming = [];
    if (r) for (let d = 0; d < 21 && upcoming.length < 4; d++) {
      const day = Dates.addDays(now, d);
      for (const c of classesOn(week, day, cal)) if (c.attendance && Rules.key(c.attendance) === Rules.key(r) && (d > 0 || c.meeting.start > now.getHours() * 60 + now.getMinutes())) upcoming.push({ day, c });
    }
    const kept = Points.forCourse(code).sort((a, b) => (a.done - b.done) || b.date.localeCompare(a.date) || b.created - a.created);
    page.replaceChildren(...[
      h("div.title", null, h("h1", null, r?.courseName || Points.courseLabel(code)), iconButton("back", "Back", () => window.history.back())),
      h("div.sub", null, [code, r ? (Rules.isLab(r.classType) ? "Lab" : "Theory") : null, course?.venue, course?.slot, course?.faculty ? titleCase(course.faculty) : null].filter(Boolean).join(" · ")),
      button("Course overview", () => go("overview", { code })),
      r ? h("div.todaygrid", { style: { marginTop: "14px" } },
        h("div.tile", { class: Rules.atRisk(r) && !Rules.exempt(s) ? "accent dots" : "" }, h("div.tilebody", null,
          h("div.label", null, r.marked ? `Attendance · counting ${r.marked} you marked` : "Attendance"),
          h("div.display", { style: { fontSize: "4.6rem", marginTop: "6px" } }, `${Rules.shown(r)}`),
          h("div.grow"),
          h("div.strong", null, Rules.hint(r, left).replace(/^./, (x) => x.toUpperCase())),
          small(`${r.attended} of ${r.total}${left != null ? ` · ${left} left this semester` : ""}`))),
        h("div.tile", null, h("div.tilebody", null,
          h("div.label", null, "Next"),
          upcoming.length ? upcoming.map(({ day, c }) => h("div.row", { style: { padding: "6px 0", borderBottom: "1px solid var(--rule)" } },
            h("span.mono", { style: { width: "92px" } }, Dates.between(now, day) === 0 ? "Today" : Dates.between(now, day) === 1 ? "Tomorrow" : day.toLocaleDateString("en-GB", { weekday: "short", day: "numeric" })),
            h("span.strong", null, Dates.clock(c.meeting.start)), h("span.grow.small.clip", null, c.course.venue || ""))) : small("No more classes this semester.")))) : null,
      h("h2", null, "Kept"),
      addPointBox(s, { course: code, onadd: draw, autofocus: args.add }),
      kept.length ? h("div.points", { style: { marginTop: "6px" } }, kept.map((p) => pointRow(p, draw, { code: false, date: true }))) : small("Nothing kept yet. A line here can carry a reminder."),
      r && history.length ? [h("h2", null, "Days on VTOP"),
        h("div.strip", { style: { gridTemplateColumns: `repeat(${Math.min(24, history.length)}, 1fr)` } }, history.slice(0, 24).reverse().map((d) => {
          const marked = (Yours.data.corrections || []).some((c) => c.course === Rules.key(r) && c.date === d.date && c.slot === d.slot);
          return h("i", { class: d.status === "Absent" ? (marked ? "m" : "a") : "", title: `${dayLabel(d.date)} · ${d.slot} · ${d.status}${marked ? " · marked" : ""}` });
        })),
        history.filter((d) => d.status === "Absent").map((d) => {
          const mark = (Yours.data.corrections || []).find((c) => c.course === Rules.key(r) && c.date === d.date && c.slot === d.slot);
          return h("div.row", { style: { padding: "8px 0", borderBottom: "1px solid var(--rule)" } },
            h("div.grow", null, h("div.strong", null, dayLabel(d.date)), h("div.label", { class: mark ? "accent" : "" }, mark ? `${d.slot} · counted in` : `${d.slot} · absent on VTOP`)),
            [[false, "Was there"], [true, "OD"]].map(([od, t]) => h("button.chip", { type: "button", class: mark && mark.onDuty === od ? "on" : "", "aria-pressed": !!(mark && mark.onDuty === od), onclick: async () => {
              if (mark) await Corrections.toggle(Rules.key(r), d.date, d.slot, mark.onDuty);
              if (!mark || mark.onDuty !== od) await Corrections.toggle(Rules.key(r), d.date, d.slot, od);
              render();
            } }, t)));
        })] : null,
      h("div.row.wrap", { style: { marginTop: "22px" } },
        button("Materials", () => go("academics", { tab: 4 })), button("Marks", () => go("academics", { tab: 0 })), course?.venue && here().map ? button(`Find ${course.venue}`, () => go("map", { find: course.venue })) : null),
    ].flat(Infinity).filter(Boolean));
  };
  draw();
  return page;
}

// ---- Study › Notes ------------------------------------------------------------------------------

/** Everything you kept, by course, newest first, with a search. N anywhere opens it ready to type. */
function screenNotes(s, args = {}) {
  const page = h("div.page");
  let q = "";
  let only = null;
  const list = h("div");
  const draw = () => {
    const words = q.toLowerCase().split(/\s+/).filter(Boolean);
    const pts = Points.live().filter((p) => (!only || p.course === only) && words.every((w) => `${p.text} ${Points.courseLabel(p.course)}`.toLowerCase().includes(w)));
    const by = new Map();
    for (const p of pts.sort((a, b) => b.date.localeCompare(a.date) || b.created - a.created)) by.set(p.course, [...(by.get(p.course) || []), p]);
    const open = pts.filter((p) => !p.done).length;
    list.replaceChildren(...[
      h("div.chips", { style: { margin: "14px 0 6px" } }, h("button.chip", { type: "button", class: only ? "" : "on", onclick: () => { only = null; draw(); } }, "All"),
        coursesOf(s).map(([code, name]) => h("button.chip", { type: "button", class: only === code ? "on" : "", title: name, onclick: () => { only = only === code ? null : code; draw(); } }, Points.chip(code)))),
      h("div.label", { style: { margin: "4px 0 0" } }, `${pts.length} kept · ${open} open`),
      by.size ? [...by].map(([code, items]) => [h("h2", null, h("button.linkrow", { type: "button", style: { width: "auto" }, onclick: () => { const r = s.attendance.find((x) => x.courseCode === code); go("klass", r ? { key: Rules.key(r) } : { code }); } }, Points.courseLabel(code))), h("div.points", null, items.map((p) => pointRow(p, draw, { code: false, date: true })))])
        : empty(q ? "Nothing kept says that." : "Nothing kept yet. Type a line above, or open a class and keep it there."),
    ].flat(Infinity).filter(Boolean));
  };
  draw();
  page.append(...[args.embedded ? null : h("div.title", null, h("h1", null, "Notes")), args.embedded ? null : h("div.sub", null, `Kept in class · on this ${App.device}`),
    addPointBox(s, { onadd: draw, autofocus: args.add }),
    h("input.field", { placeholder: "Search what you kept", "aria-label": "Search notes", style: { marginTop: "10px" }, oninput: (e) => { q = e.target.value; draw(); } }),
    list].filter(Boolean));
  return page;
}

if (typeof module !== "undefined") module.exports = { suggestCode, shortSemester };

// ---- the attendance calculator ---------------------------------------------------------------------

/** Add classes you'll attend and miss; a ring shows where the course lands against the 75 line. */
const Calculator = {
  open(row) {
    let attend = 0, miss = 0;
    const R = 62, C = 2 * Math.PI * R;
    const ring = h("svg", { viewBox: "0 0 160 160", width: 170, height: 170, class: "calcring", "aria-hidden": "true" });
    const big = h("div.calcpct"), frac = h("div.label"), verdict = h("div.strong"), now = small("");
    const counts = { attend: h("b.calcnum"), miss: h("b.calcnum") };
    const seg = (cls) => { const c = document.createElementNS("http://www.w3.org/2000/svg", "circle"); c.setAttribute("cx", 80); c.setAttribute("cy", 80); c.setAttribute("r", R); c.setAttribute("class", cls); ring.append(c); return c; };
    const ground = seg("g-miss"), sNow = seg("g-now"), sAdd = seg("g-add"), sMissed = seg("g-missed");
    const tick = document.createElementNS("http://www.w3.org/2000/svg", "line");
    const ang = (-90 + 270) * Math.PI / 180;
    tick.setAttribute("x1", 80 + (R - 17) * Math.cos(ang)); tick.setAttribute("y1", 80 + (R - 17) * Math.sin(ang));
    tick.setAttribute("x2", 80 + (R + 13) * Math.cos(ang)); tick.setAttribute("y2", 80 + (R + 13) * Math.sin(ang));
    tick.setAttribute("class", "g-tick"); ring.append(tick);
    const put = (el, from, part) => { el.style.strokeDasharray = `${Math.max(0, part * C)} ${C}`; el.style.strokeDashoffset = `${-from * C}`; };
    const draw = () => {
      const after = { ...row, attended: row.attended + attend, total: row.total + attend + miss };
      const t = Math.max(1, after.total), bad = Rules.atRisk(after);
      put(sNow, 0, row.attended / t); put(sAdd, row.attended / t, attend / t); put(sMissed, (row.attended + attend) / t, (row.total - row.attended) / t);
      big.textContent = `${Rules.shown(after)}`; big.classList.toggle("bad", bad);
      frac.textContent = `${after.attended}/${after.total}`;
      verdict.textContent = bad ? "Below the line." : "On the line or above."; verdict.style.color = bad ? "var(--accent)" : "";
      now.textContent = `Now ${row.attended} of ${row.total} · ${Rules.shown(row)}`;
      counts.attend.textContent = attend; counts.miss.textContent = miss;
    };
    const stepper = (label, key) => h("div.calcstep", null, h("span.grow", null, label),
      iconButton("minus", `${label} one fewer`, () => { if (key === "attend") attend = Math.max(0, attend - 1); else miss = Math.max(0, miss - 1); draw(); }),
      counts[key],
      iconButton("plus", `${label} one more`, () => { if (key === "attend") attend = Math.min(200, attend + 1); else miss = Math.min(200, miss + 1); draw(); }));
    const key = (c, t) => h("div.calckey", null, h("i", { style: { background: c } }), t);
    const close = () => { wrap.remove(); document.removeEventListener("keydown", esc); };
    const esc = (e) => { if (e.key === "Escape") close(); };
    const wrap = h("div.palette", { onclick: (e) => { if (e.target === wrap) close(); } },
      h("div.box.calc", { role: "dialog", "aria-label": `Calculator for ${row.courseName}` },
        h("div.row", null, h("div.grow", null, h("div.label", null, Rules.isLab(row.classType) ? "Calculator · lab" : "Calculator · theory"), h("div.strong", { style: { fontSize: "1.15rem" } }, row.courseName)), iconButton("close", "Close", close)),
        h("div.calcmain", null,
          h("div.calcwheel", null, ring, h("div.calcmid", null, big, frac)),
          h("div", null, verdict, now, h("div.calckeys", null, key("var(--ink)", "Attended"), key("var(--accent)", "You'll attend"), key("var(--raised)", "Missed"), key("color-mix(in srgb, var(--accent) 45%, transparent)", "You'll miss")))),
        stepper("Attend", "attend"), stepper("Miss", "miss")));
    document.body.append(wrap);
    document.addEventListener("keydown", esc);
    draw();
  },
};
