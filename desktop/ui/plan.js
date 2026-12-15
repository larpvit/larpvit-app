// The planners: FFCS, a leave, the CGPA this semester could lead to, the mess menu, and your own
// course names. The rules are Android's.
"use strict";

// ---- FFCS: best clash-free timetables ---------------------------------------------------------------

const EIGHT = 8 * 60;
const AFTERNOON = 14 * 60;
const NOON = 12 * 60;
/** The hours free time with friends is counted in. */
const DAY_FROM = 8 * 60;
const DAY_TO = 19 * 60 + 30;

/** The ways to rank timetables, as on Android: [id, label, what it means]. */
const RANKS = [
  ["balanced", "Balanced", "Days off, little waiting, few 8:00 starts."],
  ["half", "Half days", "Mornings or afternoons, not both, on as many days as it can."],
  ["gaps", "Fewest gaps", "Classes back to back, the least waiting between them."],
  ["early", "Early finish", "Done as early in the day as it can."],
  ["late", "Late start", "Starting as late in the day as it can."],
];

/** Course codes in a pasted list, each once, with the title after it on the line when there is one. */
function pastedSubjects(text, have = []) {
  const out = new Map();
  for (const line of (text || "").split(/\r?\n/)) {
    const found = [...line.matchAll(/\b([A-Za-z]{3,5}\d{3,4}[A-Za-z]?)\b/g)];
    found.forEach((m, i) => {
      if (!/^[A-Z]{3}/.test(m[1])) return;
      const code = m[1].toUpperCase();
      if (have.some((s) => s.code === code) || out.has(code)) return;
      const rest = line.slice(m.index + m[0].length, found[i + 1]?.index ?? line.length);
      const title = found.length > 1 ? "" : (rest.split(/[\t|;]/).find((x) => x.trim()) || "").trim().replace(/^[-–:,.\s]+/, "")
        .replace(/(\s+\d+(\.\d+)?)+\s*$/, "").replace(/\s+(ETH|ELA|TH|LO|EPJ|PJT|SS|ECA)\s*$/i, "").trim().slice(0, 60);
      out.set(code, { code, title, faculty: [] });
    });
  }
  return [...out.values()];
}

function shortLunch(classes) {
  const morning = classes.filter((c) => c[1] <= AFTERNOON).map((c) => c[1]);
  const afternoon = classes.filter((c) => c[0] >= AFTERNOON).map((c) => c[0]);
  if (!morning.length || !afternoon.length) return false;
  return Math.max(...morning) >= 12 * 60 + 50 && Math.min(...afternoon) === AFTERNOON;
}

function meetingsOf(slot, slots) {
  return splitSlots(slot).flatMap((p) => slots.get(p) || []);
}

function allocationOptions(table, code, title, slots) {
  const col = (...w) => table.headers.findIndex((h) => w.some((x) => h.toLowerCase().includes(x)));
  const slot = Math.max(col("slot"), 0);
  const [venue, faculty, type] = [col("venue"), col("faculty"), col("type")];
  return table.rows.map((r) => {
    const s = (r[slot] || "").replace(/ /g, "").toUpperCase();
    return !s || s === "-" ? null : { code, title, slot: s, venue: r[venue] || "", faculty: r[faculty] || "", type: r[type] || "", meetings: meetingsOf(s, slots) };
  }).filter(Boolean);
}

/** Lower is better. Every term past the days only grows as classes are added, so the search's bound holds. */
function score(t, rules) {
  const rank = { half: t.fullDays * 250, gaps: t.gapMinutes, early: t.lateMinutes / 2, late: t.earlyMinutes / 2 }[rules.rank] || 0;
  return (rules.daysOff ? -t.daysOff.length * 400 : 0) + (rules.fewGaps ? t.gapMinutes / 5 : 0) + t.eightAmDays * 20 + t.shortLunchDays * 15 + (rules.sameFaculty ? t.splitFaculty * 120 : 0) + rank + t.apart / 3;
}

function assess(order, picked, rules, friends = []) {
  const picks = [];
  let split = 0;
  const byCode = Object.create(null);
  order.forEach((p, i) => (byCode[p.code] ||= []).push(i));
  for (const idx of Object.values(byCode)) {
    let common = null;
    if (rules.sameFaculty && idx.length > 1) {
      const sets = idx.map((i) => new Set(picked[i].classes.map((c) => facultyKey(c.faculty))));
      common = [...sets[0]].find((f) => sets.every((s) => s.has(f))) ?? null;
    }
    if (idx.length > 1 && common == null) split++;
    for (const i of idx) picks.push(picked[i].classes.find((c) => common != null && facultyKey(c.faculty) === common) || picked[i].classes[0]);
  }
  const days = {};
  for (let d = 1; d <= 5; d++) days[d] = picks.flatMap((p) => p.meetings.filter((m) => m.day === d)).sort((a, b) => a.start - b.start);
  const eight = Object.values(days).filter((ms) => ms.some((m) => m.start === EIGHT)).length;
  const short = Object.values(days).filter((ms) => shortLunch(ms.map((m) => [m.start, m.end]))).length;
  if (rules.shortLunchDays != null && short > rules.shortLunchDays) return null;
  if (rules.eightAmDays != null && eight > rules.eightAmDays) return null;
  let gaps = 0;
  for (const ms of Object.values(days)) for (let i = 1; i < ms.length; i++) { const g = Math.max(0, ms[i].start - ms[i - 1].end); if (g > 15) gaps += g; }
  const classDays = Object.values(days).filter((ms) => ms.length);
  // Your class minutes that fall where a friend is free, over each friend.
  let apart = 0;
  for (const theirs of friends) for (const [d, ms] of Object.entries(days)) for (const m of ms) {
    apart += m.end - m.start - theirs.filter((o) => o.day === Number(d)).reduce((a, o) => a + Math.max(0, Math.min(m.end, o.end) - Math.max(m.start, o.start)), 0);
  }
  let together = 0;
  if (friends.length) for (const [d, ms] of Object.entries(days)) {
    const busy = [...ms, ...friends.flat().filter((o) => o.day === Number(d))].map((x) => [Math.max(x.start, DAY_FROM), Math.min(x.end, DAY_TO)]).filter(([a, b]) => a < b).sort((a, b) => a[0] - b[0]);
    let free = DAY_FROM;
    for (const [a, b] of busy) { if (a > free) together += a - free; free = Math.max(free, b); }
    together += Math.max(0, DAY_TO - free);
  }
  return {
    picks, daysOff: Object.keys(days).filter((d) => !days[d].length).map(Number), eightAmDays: eight, shortLunchDays: short, gapMinutes: gaps, splitFaculty: split,
    fullDays: classDays.filter((ms) => ms.some((m) => m.end <= AFTERNOON) && ms.some((m) => m.start >= AFTERNOON)).length,
    lateMinutes: classDays.reduce((a, ms) => a + Math.max(0, Math.max(...ms.map((m) => m.end)) - NOON), 0),
    earlyMinutes: classDays.reduce((a, ms) => a + Math.max(0, NOON - Math.min(...ms.map((m) => m.start))), 0),
    apart, together,
  };
}

/** Tries every clash-free mix of slots, best first; {found, complete} or {missing, relax} when nothing fits. */
function findTimetables(subjects, options, rules, limit = 10, millis = 3000, explain = true, friends = []) {
  const parts = [];
  const missing = [];
  for (const s of subjects) {
    const all = options[s.code] || [];
    if (!all.length) { missing.push(`${s.code} has no classes in the allocation`); continue; }
    const byType = Object.create(null);
    for (const c of all) (byType[c.type] ||= []).push(c);
    for (const [type, list] of Object.entries(byType)) {
      const allowed = list.filter((c) => !s.faculty.length || s.faculty.some((f) => facultyKey(f) === facultyKey(c.faculty)));
      const fits = allowed.filter((c) => c.meetings.length && c.meetings.every((m) => m.start >= rules.earliest && (rules.latest == null || m.end <= rules.latest)));
      const bySlot = Object.create(null);
      for (const c of fits) (bySlot[c.slot] ||= []).push(c);
      const choices = Object.values(bySlot).map((classes) => ({ classes, meetings: classes[0].meetings.filter((m) => m.day >= 1 && m.day <= 5) }));
      if (!choices.length) missing.push(`${s.code} ${type}`.trim() + (allowed.length ? ": none within your start and end times" : ": none with the faculty you picked"));
      else parts.push({ code: s.code, type, choices });
    }
  }
  if (missing.length) return { missing, relax: [] };

  const order = [...parts].sort((a, b) => a.choices.length - b.choices.length);
  const days = [null, [], [], [], [], []];
  const clashes = (c) => c.meetings.some((m) => days[m.day].some(([a, b]) => m.start < b && a < m.end));
  const best = [];
  const picked = [];
  const deadline = Date.now() + millis;
  let timedOut = false;
  let nodes = 0;
  const worst = () => (best.length < limit ? Infinity : score(best.at(-1), rules));
  const bound = () => {
    let b = 0;
    for (let d = 1; d <= 5; d++) b += !days[d].length ? (rules.daysOff ? -400 : 0) : (days[d].some((x) => x[0] === EIGHT) ? 20 : 0) + (shortLunch(days[d]) ? 15 : 0);
    return b;
  };
  const go = (i) => {
    if (timedOut) return;
    if ((++nodes & 1023) === 0 && Date.now() > deadline) { timedOut = true; return; }
    if (i === order.length) {
      const t = assess(order, picked, rules, friends);
      if (!t) return;
      best.push(t);
      best.sort((a, b) => score(a, rules) - score(b, rules));
      if (best.length > limit) best.pop();
      return;
    }
    const ranked = order[i].choices.filter((c) => !clashes(c)).sort((a, b) => {
      const cost = (c) => new Set(c.meetings.filter((m) => !days[m.day].length).map((m) => m.day)).size * 1000 + c.meetings.filter((m) => m.start === EIGHT).length * 20;
      return cost(a) - cost(b);
    });
    for (const c of ranked) {
      for (const m of c.meetings) days[m.day].push([m.start, m.end]);
      const count = (f) => [1, 2, 3, 4, 5].filter((d) => f(days[d])).length;
      const ok = (rules.eightAmDays == null || count((x) => x.some((y) => y[0] === EIGHT)) <= rules.eightAmDays)
        && (rules.shortLunchDays == null || count(shortLunch) <= rules.shortLunchDays) && bound() < worst();
      if (ok) {
        picked[i] = c;
        go(i + 1);
      }
      for (const m of c.meetings) days[m.day].splice(days[m.day].findIndex((x) => x[0] === m.start && x[1] === m.end), 1);
      if (timedOut) return;
    }
  };
  go(0);
  if (best.length) return { found: best, complete: !timedOut };
  if (!explain) return { missing: [], relax: [] };
  const works = (s, r) => !!findTimetables(s, options, r, 1, 800, false, friends).found;
  const relax = [
    rules.eightAmDays != null && works(subjects, { ...rules, eightAmDays: null }) && "8:00 starts",
    rules.shortLunchDays != null && works(subjects, { ...rules, shortLunchDays: null }) && "Short lunches",
    rules.earliest > EIGHT && works(subjects, { ...rules, earliest: EIGHT }) && "Start time",
    rules.latest != null && works(subjects, { ...rules, latest: null }) && "End time",
    subjects.some((s) => s.faculty.length) && works(subjects.map((s) => ({ ...s, faculty: [] })), rules) && "Faculty choices",
  ].filter(Boolean);
  return { missing: relax.length ? [] : [timedOut ? "Couldn't find one that keeps every rule in time. Loosen a rule or take out a subject." : "No mix of these subjects avoids a clash with the classes allotted."], relax };
}

function planGrid(picks) {
  const meetings = picks.flatMap((p) => p.meetings.map((m) => ({ m, p })));
  const first = Math.floor(Math.min(480, ...meetings.map((x) => x.m.start)) / 60);
  const last = Math.ceil(Math.max(1020, ...meetings.map((x) => x.m.end)) / 60);
  const hourH = 30;
  const height = (last - first) * hourH;
  const grid = h("div.week", { style: { gridTemplateColumns: "32px repeat(5, minmax(0, 1fr))" } });
  grid.append(h("div.head"), ...["Mon", "Tue", "Wed", "Thu", "Fri"].map((d) => h("div.head", null, d)));
  grid.append(h("div", { style: { position: "relative", height: `${height}px` } }, Array.from({ length: last - first }, (_, i) => h("div.hour", { style: { position: "absolute", top: `${i * hourH}px`, left: 0, right: 0 } }, first + i))));
  for (let d = 1; d <= 5; d++) {
    grid.append(h("div.lane", { style: { height: `${height}px` } },
      meetings.filter((x) => x.m.day === d).map(({ m, p }) => h("div.slot", { class: Rules.isLab(p.type) || p.slot.startsWith("L") ? "lab" : "", title: `${p.title} · ${p.slot} · ${p.faculty}`, style: { top: `${((m.start - first * 60) / 60) * hourH}px`, height: `${((m.end - m.start) / 60) * hourH - 1}px` } }, h("div.clip", null, p.code)))));
  }
  return grid;
}

function screenFfcs() {
  const saved = () => {
    try {
      const list = JSON.parse(localStore.get("ffcs", "[]"));
      return Array.isArray(list) ? list.filter(x => x && typeof x === "object") : [];
    } catch { return []; }
  };
  const rules = { earliest: EIGHT, latest: null, eightAmDays: null, shortLunchDays: null, daysOff: true, fewGaps: true, sameFaculty: true, rank: "balanced" };
  // Friends (by id) whose weeks yours should line up with.
  const withFriends = new Set();
  const friendWeeks = () => Yours.data.friends.filter((f) => withFriends.has(f.id)).map((f) => (WeekCode.decode(f.week)?.classes || []).flatMap((c) => meetingsOf(c.slot, App.slots)));
  const subjects = [];
  const options = Object.create(null);
  const chosen = h("div.stack");
  const results = h("div");
  const courseSelect = h("select.field", { "aria-label": "Course" }, h("option", { value: "" }, "Pick a category first"));
  const page = h("div.page");
  page.append(...pageTitle("FFCS", "Pick your subjects and how you like your days, and get the best clash-free timetables from VTOP's course allocation.").flat().filter(Boolean));

  const drawChosen = () => {
    chosen.replaceChildren(...subjects.map((s) => {
      const names = [...new Set((options[s.code] || []).map((c) => c.faculty).filter(Boolean))].sort();
      return h("div.card.classes", null,
        h("div.row", null, h("div.grow.strong", null, `${s.code} · ${s.title}`), button("Remove", () => { subjects.splice(subjects.indexOf(s), 1); drawChosen(); })),
        small(`${(options[s.code] || []).length} classes allotted · ${s.faculty.length ? `${s.faculty.length} faculty you'd take` : "Any faculty"}`),
        h("div.chips", { style: { marginTop: "6px" } }, names.map((n) => h("button.chip", { type: "button", class: s.faculty.includes(n) ? "on" : "", onclick: () => { s.faculty = s.faculty.includes(n) ? s.faculty.filter((x) => x !== n) : [...s.faculty, n]; drawChosen(); } }, titleCase(n)))));
    }));
    if (!subjects.length) chosen.replaceChildren(empty("No subjects yet."));
  };
  drawChosen();

  const rule = (text, input) => h("label.row", { style: { justifyContent: "space-between" } }, h("span", null, text), input);
  const pick = (values, get, set) => h("select", { class: "field", style: { width: "150px" }, onchange: (e) => set(e.target.value === "" ? null : Number(e.target.value)) }, values.map(([v, t]) => h("option", { value: v ?? "", selected: get === v }, t)));
  const check = (key, text) => rule(text, h("input", { type: "checkbox", checked: rules[key], onchange: (e) => { rules[key] = e.target.checked; } }));
  const times = (from, to) => { const out = []; for (let m = from; m <= to; m += 60) out.push([m, Dates.clock(m)]); return out; };

  const search_ = () => {
    if (!subjects.length) { results.replaceChildren(empty("Add a subject first.")); return; }
    const r = findTimetables(subjects, options, rules, 10, 3000, true, friendWeeks());
    if (!r.found) {
      results.replaceChildren(h("h2", null, "Nothing fits"), ...r.missing.map((m) => small(m)), r.relax.length ? small(`Dropping one of these would give timetables: ${r.relax.join(", ")}.`) : "");
      return;
    }
    results.replaceChildren(h("h2", null, `Best ${r.found.length}${r.complete ? "" : ", in the time it had"}`), h("div.grid2", null, r.found.map((t, i) => h("div.card", null,
      h("div.row", null, h("div.strong.grow", null, `Option ${i + 1}`), button("Use this", () => {
        Plan.set(App.allocationSemester || "", t.picks.map(({ meetings, ...p }) => p));
        go("ffcs");
      }, "solid"), button("Save", (e) => {
        const list = saved();
        list.unshift({ name: `Plan ${list.length + 1}`, picks: t.picks.map(({ meetings, ...p }) => p) });
        localStore.set("ffcs", JSON.stringify(list));
        e.target.textContent = "Saved";
        drawSaved();
      })),
      small([t.daysOff.length ? `${t.daysOff.length} day${t.daysOff.length > 1 ? "s" : ""} off` : "No day off", `${t.eightAmDays} 8:00 start${t.eightAmDays === 1 ? "" : "s"}`, `${t.shortLunchDays} short lunch${t.shortLunchDays === 1 ? "" : "es"}`, `${Math.round(t.gapMinutes / 60)} h between classes`, t.splitFaculty ? `${t.splitFaculty} split faculty` : null, t.together ? `${howLong(t.together)} a week free with friends` : null].filter(Boolean).join(" · ")),
      h("div", { style: { margin: "8px 0" } }, planGrid(t.picks)),
      plainTable({ headers: ["Code", "Slot", "Room", "Faculty"], rows: t.picks.map((p) => [p.code, p.slot, p.venue, titleCase(p.faculty)]) })))));
  };

  const savedBox = h("div");
  const drawSaved = () => {
    const list = saved();
    savedBox.replaceChildren(...(list.length ? [h("h2", null, "Saved"), h("div.grid2", null, list.map((p, i) => h("div.card", null,
      h("div.row", null, h("div.strong.grow", null, p.name), button("Delete", () => { const l = saved(); l.splice(i, 1); localStore.set("ffcs", JSON.stringify(l)); drawSaved(); })),
      h("div", { style: { margin: "8px 0" } }, planGrid(p.picks.map((x) => ({ ...x, meetings: meetingsOf(x.slot, App.slots) })))),
      plainTable({ headers: ["Code", "Slot", "Room", "Faculty"], rows: p.picks.map((x) => [x.code, x.slot, x.venue, titleCase(x.faculty)]) }))))] : []));
  };
  drawSaved();

  const rankBox = h("div");
  const drawRank = () => {
    const i = RANKS.findIndex(([id]) => id === rules.rank);
    rankBox.replaceChildren(label("Rank by"), h("div", { style: { marginTop: "6px" } }, choiceRow(RANKS.map((r) => r[1]), i, (n) => { rules.rank = RANKS[n][0]; drawRank(); })), small(RANKS[i][2]));
  };
  const friendsBox = h("div");
  const drawFriends = () => {
    const list = Yours.data.friends;
    friendsBox.replaceChildren(label("Line up with friends"), list.length
      ? [h("div.chips", { style: { marginTop: "6px" } }, list.map((f) => h("button.chip", { type: "button", class: withFriends.has(f.id) ? "on" : "", "aria-pressed": withFriends.has(f.id), onclick: () => { if (withFriends.has(f.id)) withFriends.delete(f.id); else withFriends.add(f.id); drawFriends(); } }, f.name))),
        small("Timetables free when they are rank higher. Use their FFCS plan's code for next semester.")]
      : small("Add a friend's code under Free time with friends, and timetables free when they are rank higher."));
  };
  const top = h("div");
  page.append(top, h("div.grid2", { style: { marginTop: "12px" } },
    h("div", null, label("Subjects"), chosen),
    h("div.card", null, label("Your rules"), h("div.stack", { style: { marginTop: "6px" } },
      rule("Classes from", pick(times(480, 720), rules.earliest, (v) => { rules.earliest = v ?? EIGHT; })),
      rule("Done by", pick([[null, "Any time"], ...times(960, 1200)], rules.latest, (v) => { rules.latest = v; })),
      rule("8:00 starts, at most", pick([[null, "Don't mind"], [0, "None"], [1, "1 day"], [2, "2 days"], [3, "3 days"]], rules.eightAmDays, (v) => { rules.eightAmDays = v; })),
      rule("Short lunches, at most", pick([[null, "Don't mind"], [0, "None"], [1, "1 day"], [2, "2 days"]], rules.shortLunchDays, (v) => { rules.shortLunchDays = v; })),
      check("daysOff", "Prefer days off"), check("fewGaps", "Prefer less waiting"), check("sameFaculty", "Same faculty for theory and lab"),
      rankBox,
      friendsBox,
      button("Find timetables", search_, "solid")))), results, savedBox);
  drawRank();
  drawFriends();

  // A pasted list (curriculum, a senior's message): every course code in it, added with its classes.
  const pasteBox = (note) => {
    const box = h("textarea.field", { rows: 4, placeholder: "Paste a course list: codes one per line, or any text with them in", "aria-label": "Course list", style: { marginTop: "8px", width: "100%" } });
    return h("div", null, box, h("div", { style: { marginTop: "6px" } }, button("Add the codes in it", async (e) => {
      const found = pastedSubjects(box.value, subjects);
      if (!found.length) { note.textContent = "No course codes in that."; return; }
      e.target.disabled = true;
      const failed = [];
      for (const s of found) {
        try {
          const r = await api("section", { name: "allocationClasses", arg: s.code, force: null });
          options[s.code] = allocationOptions(r.data, s.code, s.title || s.code, App.slots);
          subjects.push({ ...s, title: s.title || s.code });
          drawChosen();
        } catch { failed.push(s.code); }
      }
      e.target.disabled = false;
      box.value = "";
      note.textContent = failed.length ? `VTOP had no classes for ${failed.join(", ")}.` : `Added ${found.length}.`;
    })));
  };
  sectionInto(top, "allocation", (a) => {
    App.allocationSemester = a.semester;
    if (!a.categories.length) return empty("VTOP's course allocation isn't open right now.");
    const cat = h("select.field", { "aria-label": "Category", onchange: async (e) => {
      if (!e.target.value) return;
      const r = await api("section", { name: "allocationCourses", arg: e.target.value, force: null });
      courseSelect.replaceChildren(h("option", { value: "" }, "Choose a course"), ...r.data.map(([code, t]) => h("option", { value: code }, t)));
    } }, h("option", { value: "" }, "Curriculum category"), a.categories.map(([id, t]) => h("option", { value: id }, t)));
    const note = h("div.small.err");
    return [small(a.semester ? `Allocation for ${a.semester}.` : ""), h("div.row.wrap", { style: { marginTop: "6px" } }, h("div.grow", { style: { minWidth: "220px" } }, cat), h("div.grow", { style: { minWidth: "220px" } }, courseSelect), button("Add", async () => {
      const code = courseSelect.value;
      if (!code || subjects.some((s) => s.code === code)) return;
      const title = courseSelect.selectedOptions[0].textContent.split(" - ").slice(1).join(" - ");
      note.textContent = "";
      try {
        const r = await api("section", { name: "allocationClasses", arg: code, force: null });
        options[code] = allocationOptions(r.data, code, title, App.slots);
        subjects.push({ code, title, faculty: [] });
        drawChosen();
      } catch (e) { note.textContent = e; }
    }, "solid")), pasteBox(note), note];
  });
  return page;
}

// ---- plan a leave ------------------------------------------------------------------------------------

/** The first day of each CAT after today, from the calendar or else the exam schedule: [["CAT 1", date], ...]. */
function catStarts(s, cal, today) {
  const first = Object.create(null);
  const add = (n, d) => { if (d && (!first[n] || d < first[n])) first[n] = d; };
  for (const d of cal?.days || []) if (/^CAT/i.test(d.type)) add(d.type.endsWith("2") ? "CAT 2" : "CAT 1", d.date);
  // The exam schedule fills in a CAT the calendar doesn't name, as on Android.
  const fromCal = { ...first };
  for (const e of s.exams || []) {
    const t = (e.type || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
    const n = t === "CAT1" || t === "CATI" ? "CAT 1" : t === "CAT2" || t === "CATII" ? "CAT 2" : null;
    if (n && !fromCal[n]) add(n, Dates.vtop(e.date));
  }
  return ["CAT 1", "CAT 2"].filter((n) => first[n] && first[n] > today).map((n) => [n, first[n]]);
}

function subjectLeave(s, week, cal, now) {
  const common = new Set(), exceptions = new Map();
  let subject = "";
  const days = () => new Set([...common, ...exceptions.keys()]);
  const selected = (iso, key = subject) => common.has(iso) !== !!exceptions.get(iso)?.has(key);
  const eligible = (date) => {
    if (date < Dates.addDays(now, 0)) return false;
    if (!subject) return true;
    const day = cal ? cal.timetableDay(date) : Dates.weekday(date);
    const row = s.attendance.find((r) => Rules.key(r) === subject);
    const end = cal && (Rules.isLab(row.classType) ? cal.lastLab : cal.lastTheory);
    return day && (!end || date <= end) && (week[day] || []).some(({ attendance, meeting }) =>
      attendance && Rules.key(attendance) === subject &&
      (Dates.iso(date) !== Dates.iso(now) || meeting.start > now.getHours() * 60 + now.getMinutes()));
  };
  function set(iso, skip) {
    if (!subject) {
      exceptions.delete(iso);
      if (skip) common.add(iso); else common.delete(iso);
    } else {
      const keys = exceptions.get(iso) || new Set();
      if (skip !== common.has(iso)) keys.add(subject); else keys.delete(subject);
      if (keys.size) exceptions.set(iso, keys); else exceptions.delete(iso);
    }
  }
  function picker(draw) {
    return h("select.field", { "aria-label": "Plan leave for", onchange: (e) => { subject = e.target.value; draw(); } },
      h("option", { value: "", selected: !subject }, "All subjects"),
      s.attendance.map((row) => h("option", { value: Rules.key(row), selected: subject === Rules.key(row) },
        row.courseName + (Rules.isLab(row.classType) ? " · Lab" : " · Theory"))));
  }
  return { days, selected, eligible, set, picker, clear() { common.clear(); exceptions.clear(); subject = ""; },
    results: () => afterLeave(s, [...days()], week, cal, now, selected) };
}

function afterLeave(s, dates, week, cal, at, selected) {
  const today = Dates.addDays(at, 0);
  const chosen = dates.map(Dates.parse).filter((d) => d && d >= today);
  const set = new Set(chosen.map(Dates.iso));
  const last = chosen.length ? new Date(Math.max(...chosen)) : null;
  const minute = at.getHours() * 60 + at.getMinutes();
  const cats = catStarts(s, cal, today);
  return s.attendance.map((row) => {
    const meetings = Object.values(week).flat().filter((x) => x.attendance && Rules.key(x.attendance) === Rules.key(row)).map((x) => x.meeting);
    const end = cal && (Rules.isLab(row.classType) ? cal.lastLab : cal.lastTheory);
    const counted = (d) => {
      if (end && d > end) return 0;
      const wd = cal ? cal.timetableDay(d) : Dates.weekday(d);
      if (!wd) return 0;
      const isToday = Dates.iso(d) === Dates.iso(at);
      return meetings.filter((m) => m.day === wd && (!isToday || m.start > minute)).length;
    };
    const skipped = (d) => selected ? selected(Dates.iso(d), Rules.key(row)) : set.has(Dates.iso(d));
    const missed = chosen.reduce((n, d) => n + (skipped(d) ? counted(d) : 0), 0);
    let between = 0;
    if (last) for (let d = today; d <= last; d = Dates.addDays(d, 1)) if (!skipped(d)) between += counted(d);
    const after = { ...row, attended: row.attended + between, total: row.total + between + missed };
    const remaining = remainingFor(row, week, cal, at);
    const left = remaining == null ? null : Math.max(0, remaining - missed - between);
    const verdict = Rules.exempt(s) ? "Exempt" : !Rules.atRisk(after) ? "Safe" : left == null || Rules.skipTillEnd(after, left) >= 0 ? "Recoverable" : "Out of reach";
    // Up to the evening before each CAT: the picked days missed, every other class attended.
    const beforeCats = cats.map(([name, start]) => {
      let went = 0, gone = 0;
      for (let d = today; d < start; d = Dates.addDays(d, 1)) if (skipped(d)) gone += counted(d); else went += counted(d);
      return [name, { ...row, attended: row.attended + went, total: row.total + went + gone }];
    });
    return { row, missed, between, after, left, verdict, beforeCats };
  }).sort((a, b) => (a.missed === 0) - (b.missed === 0) || (a.verdict === "Safe") - (b.verdict === "Safe") || Rules.percent(a.after) - Rules.percent(b.after));
}

function screenLeave(s) {
  const now = new Date();
  const week = weekOf(s, App.slots);
  const cal = calendarOf(s.calendar);
  const plan = subjectLeave(s, week, cal, now);
  const calendar = h("div.card");
  let month = new Date(now.getFullYear(), now.getMonth(), 1);
  const list = h("div.grid2");
  const picked = h("div.chips", { style: { margin: "8px 0" } });
  const cats = catStarts(s, cal, Dates.addDays(now, 0));
  const catsNote = small("");
  const draw = () => {
    const dates = plan.days();
    const shift = (by) => { month = new Date(month.getFullYear(), month.getMonth() + by, 1); draw(); };
    const cells = Array.from({ length: Dates.weekday(month) - 1 }, () => h("span.blank"));
    for (let d = month; d.getMonth() === month.getMonth(); d = Dates.addDays(d, 1)) {
      const iso = Dates.iso(d), enabled = plan.eligible(d) && (cal ? classesOn(week, d, cal).length : week[Dates.weekday(d)]?.length);
      const on = enabled && plan.selected(iso);
      cells.push(h("button.day", { type: "button", disabled: !enabled, class: on ? "skip" : "",
        style: { opacity: enabled ? "1" : ".35" }, "aria-label": Dates.long(d), "aria-pressed": String(!!on),
        onclick: () => { plan.set(iso, !on); draw(); } }, h("span.n", null, d.getDate())));
    }
    calendar.replaceChildren(plan.picker(draw), small("Tap a class day to skip it or a highlighted day to attend. Changing a whole day resets its exceptions."),
      h("div.row", null, button("Previous", () => shift(-1)), h("div.strong.grow", null, month.toLocaleDateString("en-GB", {month:"long", year:"numeric"})), button("Next", () => shift(1))),
      h("div.cal", null, ["Mon","Tue","Wed","Thu","Fri","Sat","Sun"].map((x) => h("span.dow", null, x)), cells));
    picked.replaceChildren(...[...dates].sort().map((iso) => small(Dates.short(Dates.parse(iso)))),
      ...(dates.size ? [button("Clear all", () => { plan.clear(); draw(); })] : []));
    const out = dates.size ? plan.results() : [];
    list.replaceChildren(...out.map((x) => h("div.card.attendance", null,
      h("div.row", null, h("div.grow", null, h("div.strong", null, x.row.courseName), small(`${Rules.isLab(x.row.classType) ? "Lab" : "Theory"} · misses ${x.missed} · ${x.between} attended before`)),
        h("span.badge", { class: x.verdict === "Out of reach" ? "on" : "" }, x.verdict)),
      h("div.row", { style: { marginTop: "4px" } }, small(`${Rules.shown(x.row)} now`), h("span", null, "→"), h("span.big", { class: Rules.atRisk(x.after) ? "bad" : "" }, `${Rules.shown(x.after)}`), small(`${x.after.attended}/${x.after.total}`)),
      x.left != null ? small(Rules.hint(x.after, x.left)) : null,
      x.beforeCats.length ? h("div.row", { style: { marginTop: "6px", gap: "14px" } }, x.beforeCats.map(([n, r]) =>
        h("span.strong.small", { class: Rules.atRisk(r) && !Rules.exempt(s) ? "bad" : "", title: `${r.attended}/${r.total}` }, `Before ${n}  ${Rules.shown(r)}`))) : null)));
    if (!dates.size) list.replaceChildren(empty("Add the days you'd be away."));
    catsNote.textContent = cats.length ? cats.map(([n, d]) => `${n} starts ${Dates.short(d)}`).join(" · ") + ". Each course shows where it stands the evening before." : "";
  };
  draw();
  const from = h("input.field", { type: "date", min: Dates.iso(now), "aria-label": "From", style: { width: "170px" } });
  const to = h("input.field", { type: "date", min: Dates.iso(now), "aria-label": "To", style: { width: "170px" } });
  return h("div.page", null, pageTitle("Plan a leave", "What days away will cost, assuming you attend everything else until then."),
    calendar, h("div.row.wrap", null, from, h("span", null, "to"), to, button("Add", () => {
      const a = Dates.parse(from.value);
      const b = Dates.parse(to.value) || a;
      if (!a || a < Dates.addDays(now, 0) || b < a) return;
      for (let d = a; d <= b; d = Dates.addDays(d, 1)) if (plan.eligible(d)) plan.set(Dates.iso(d), true);
      draw();
    }, "solid")), picked, catsNote, list);
}

// ---- CGPA, this semester ----------------------------------------------------------------------------

const GRADES = [["S", 10], ["A", 9], ["B", 8], ["C", 7], ["D", 6], ["E", 5], ["F", 0]];

function gradeRecord(history) {
  const points = Object.fromEntries([...GRADES, ["N", 0]]);
  const graded = (history?.entries || []).filter((e) => e.credits > 0 && (e.grade || "").toUpperCase() in points);
  return [graded.reduce((n, e) => n + e.credits, 0), graded.reduce((n, e) => n + e.credits * points[e.grade.toUpperCase()], 0)];
}

function semesterPlanner(s) {
  // Embedded theory and lab share one grade, so they're one course here.
  const courses = Grades.courses(s.timetable);
  if (!courses.length) return null;
  const picks = courses.map(() => 1);
  const out = courses.map(() => false);
  const value = h("div.big");
  const note = small("");
  const rows = h("div");
  const [credits, points] = gradeRecord(s.grades);
  const draw = () => {
    const counted = courses.map((c, i) => [c, i]).filter(([, i]) => !out[i]);
    const addC = counted.reduce((n, [c]) => n + c.credits, 0);
    const addP = counted.reduce((n, [c, i]) => n + c.credits * GRADES[picks[i]][1], 0);
    const total = credits + addC;
    value.textContent = total > 0 ? (Math.floor(((points + addP) / total) * 100) / 100).toFixed(2) : "–";
    const needed = addC > 0 ? (9 * (credits + addC) - points) / addC : null;
    note.textContent = needed == null ? "" : needed <= 0 ? "You're above 9 whatever happens." : needed > 10 ? "9 is out of reach this semester." : `Needs an average of ${needed.toFixed(2)} for 9.`;
    rows.replaceChildren(...courses.map((c, i) => h("div", null, h("hr.hair"),
      h("div.row.wrap", null,
        h("div.grow", { style: { minWidth: "200px", opacity: out[i] ? 0.5 : 1 } }, h("div.strong", null, c.courseName), small(`${c.courseCode} · ${c.parts.join(" + ")} · ${num(c.credits)} credits`)),
        out[i] ? null : h("div.chips", null, GRADES.map(([g], k) => h("button.chip", { type: "button", class: k === picks[i] ? "on" : "", onclick: () => { picks[i] = k; draw(); } }, g))),
        button(out[i] ? "Count it" : "Leave out", () => { out[i] = !out[i]; draw(); })))));
  };
  draw();
  return [h("h2", null, "Plan this semester"), h("div.card.exams", null, h("div.row", null, h("div.grow", null, label("CGPA if these hold"), note), value), rows)];
}

// ---- mess menu ---------------------------------------------------------------------------------------

const MEALS = ["Breakfast", "Lunch", "Snacks", "Dinner"];

/** "7:30 AM to 9:30 AM" as [start, end] minutes from midnight. */
function mealTimes(range) {
  const t = [...(range || "").matchAll(/(\d{1,2}):(\d{2})\s*(AM|PM)/gi)].map((m) => ((+m[1] % 12) + (/pm/i.test(m[3]) ? 12 : 0)) * 60 + +m[2]);
  return t.length >= 2 ? [t[0], t[1]] : t.length ? [t[0], t[0] + 90] : null;
}

/** A small print for each meal, so they tell apart at a glance: sunrise, plate, cup, moon. */
function mealArt(meal) {
  const ns = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(ns, "svg");
  svg.setAttribute("viewBox", "0 0 60 60");
  svg.setAttribute("class", "art");
  svg.setAttribute("aria-hidden", "true");
  const art = {
    Breakfast: '<path d="M8 40h44" stroke="currentColor" stroke-width="2.2"/><path d="M16 40a14 14 0 0128 0z" fill="currentColor" opacity=".9"/><path d="M30 14v6M14.5 20.5l4 4.2M45.5 20.5l-4 4.2M8 31h5M47 31h5" stroke="currentColor" stroke-width="2.2" stroke-linecap="square"/><path d="M14 47h32M20 53h20" stroke="currentColor" stroke-width="1.6" opacity=".5"/>',
    Lunch: '<circle cx="30" cy="31" r="17" fill="none" stroke="currentColor" stroke-width="2.2"/><circle cx="30" cy="31" r="10" fill="currentColor" opacity=".9"/><path d="M6 14v12M3 14v6a3 3 0 006 0v-6M6 26v22M54 14c-3 2-4 6-4 12h4v22" stroke="currentColor" stroke-width="2.2" fill="none"/>',
    Snacks: '<path d="M14 26h26v12a10 10 0 01-10 10h-6a10 10 0 01-10-10z" fill="currentColor" opacity=".9"/><path d="M40 30h4a5 5 0 010 10h-4" fill="none" stroke="currentColor" stroke-width="2.2"/><path d="M21 8c-3 4 3 6 0 11M28 6c-3 4 3 6 0 11M35 8c-3 4 3 6 0 11" fill="none" stroke="currentColor" stroke-width="2"/><path d="M10 53h38" stroke="currentColor" stroke-width="2.2"/>',
    Dinner: '<path d="M38 10a20 20 0 1012 30A16 16 0 0138 10z" fill="currentColor" opacity=".9"/><path d="M14 14l1.2 2.8L18 18l-2.8 1.2L14 22l-1.2-2.8L10 18l2.8-1.2zM50 50l.9 2 2 .9-2 .9-.9 2-.9-2-2-.9 2-.9z" fill="currentColor"/><circle cx="24" cy="8" r="1.3" fill="currentColor"/><circle cx="8" cy="34" r="1.3" fill="currentColor"/>',
  }[meal] || "";
  svg.innerHTML = art;
  return svg;
}

function screenMess() {
  const page = h("div.page");
  const bell = h("div");
  let open = false;
  const box = h("div");
  page.append(h("div.title", null, h("h1", null, "Mess"), h("button.btn", { type: "button", onclick: () => { open = !open; drawBell(); } }, icon("bell", 15), "Reminders")), h("div.sub", { id: "messsub" }, ""), bell, box);
  const drawBell = () => {
    const mess = MessBook.current();
    const times = mess && MessBook.sheet(mess, new Date())?.times;
    const p = AlertPrefs.get();
    bell.replaceChildren(...(open && mess ? [h("div.card", { style: { margin: "12px 0" } }, label("Meal reminders"),
      MEALS.map((m) => (times?.[m]
        ? toggleRow(m, times[m], p.meals.includes(m), () => { AlertPrefs.set({ ...p, meals: p.meals.includes(m) ? p.meals.filter((x) => x !== m) : [...p.meals, m] }); drawBell(); draw(); })
        : h("div.settingrow", null, h("div.grow", null, h("div.strong", null, m), small("No time known, so no reminder."))))),
      h("div.strong", { style: { marginTop: "10px" } }, "How early"),
      h("div", { style: { marginTop: "6px" } }, choiceRow(["When it starts", "10 min", "15 min", "30 min"], [0, 10, 15, 30].indexOf(p.beforeMeal), (i) => { AlertPrefs.set({ ...p, beforeMeal: [0, 10, 15, 30][i] }); drawBell(); })),
      !p.on ? small("Notifications are off, so these won't show. Turn them on in Settings.") : null)] : []));
  };
  let at = Dates.addDays(new Date(), 0);
  const draw = () => {
    const mess = MessBook.current();
    if (!mess) return;
    const now = new Date();
    const isToday = Dates.iso(at) === Dates.iso(now);
    const minute = now.getHours() * 60 + now.getMinutes();
    const sheet = MessBook.sheet(mess, at);
    const row = MessBook.row(sheet, at);
    const p = AlertPrefs.get();
    const span = MEALS.map((m) => ({ m, t: mealTimes(sheet?.times?.[m]) }));
    const next = isToday ? span.find((x) => x.t && x.t[1] > minute)?.m : null;
    const sub = document.getElementById("messsub");
    if (sub) sub.replaceChildren(...MessBook.data.messes.map(m =>
      h("button.btn", { type: "button", "aria-pressed": String(m === mess), onclick: () => {
        MessBook.select(m);
        draw();
        drawBell();
      } }, (m === mess ? "✓ " : "") + m.name)
    ), " · " + mess.hostel);
    const day = isToday ? "Today" : Dates.between(now, at) === 1 ? "Tomorrow" : Dates.between(now, at) === -1 ? "Yesterday" : at.toLocaleDateString("en-GB", { weekday: "long" });
    box.replaceChildren(
      h("div.monthnav", { style: { maxWidth: "520px" } },
        h("button.iconbtn", { type: "button", "aria-label": "Day before", onclick: () => { at = Dates.addDays(at, -1); draw(); } }, icon("back")),
        h("button.name", { type: "button", title: isToday ? "" : "Back to today", onclick: () => { at = Dates.addDays(new Date(), 0); draw(); } },
          h("div.display", null, day), h("div.label", { class: isToday ? "" : "accent" }, isToday ? at.toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" }) : "back to today")),
        h("button.iconbtn", { type: "button", "aria-label": "Day after", onclick: () => { at = Dates.addDays(at, 1); draw(); } }, icon("next"))),
      row ? h("div.meals", { class: "months" }, span.map(({ m, t }) => {
        const over = isToday && t && t[1] <= minute;
        const isNext = m === next;
        const items = (row[m.toLowerCase()] || "Not on the sheet.").split(/,\s*/).join(" · ");
        return h("div.tile.meal", { class: [isNext ? "next" : "", over ? "over" : ""].join(" ") },
          mealArt(m),
          h("div.tilebody", null,
            h("div.label", null, [m, isNext && t && t[0] > minute ? `in ${t[0] - minute < 60 ? `${t[0] - minute} min` : `${Math.floor((t[0] - minute) / 60)} h ${(t[0] - minute) % 60} min`}` : isNext ? "on now" : null, p.meals.includes(m) ? "bell on" : null].filter(Boolean).join(" · ")),
            t ? h("div.time", null, Dates.clock(t[0]), h("small", null, `– ${Dates.clock(t[1])}`)) : null,
            h("div.items", null, items)));
      }))
        : empty(sheet ? "The sheet has no row for this date." : "No sheet for this month yet."));
  };
  MessBook.load().then(() => { draw(); drawBell(); });
  return page;
}

// ---- your own course names ---------------------------------------------------------------------------

const Names = {
  all: () => {
    try {
      const data = JSON.parse(localStore.get("courseNames", "{}"));
      if (data && typeof data === "object" && !Array.isArray(data)) return Object.assign(Object.create(null), data);
    } catch { /* unreadable local names */ }
    return Object.create(null);
  },
  apply(s) {
    if (!s) return s;
    const names = Names.all();
    if (!Object.keys(names).length) return s;
    const rename = (x, codeKey, nameKey) => (names[x[codeKey]] ? { ...x, [nameKey]: names[x[codeKey]] } : x);
    return {
      ...s,
      attendance: s.attendance.map((r) => rename(r, "courseCode", "courseName")),
      timetable: s.timetable.map((r) => rename(r, "courseCode", "courseName")),
      marks: s.marks.map((r) => rename(r, "courseCode", "courseName")),
      exams: s.exams.map((r) => rename(r, "courseCode", "courseName")),
      assignments: s.assignments.map((r) => rename(r, "courseCode", "courseName")),
    };
  },
};
