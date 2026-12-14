// The app's rules, the same as Android's. VIT counts attendance rounded up (74.01% is 75%), so
// a shown percentage is the ceiling and "in" is integer arithmetic: 100·attended > 74·total.
"use strict";

const Rules = {
  // No classes yet counts as 0, and shows as a dash.
  percent: (r) => (r.total === 0 ? 0 : Math.ceil((r.attended * 100) / r.total)),
  shown: (r) => (r.total === 0 ? "—" : `${Rules.percent(r)}%`),
  figure: (r) => (r.total === 0 ? "—" : String(Rules.percent(r))),
  afterMissing: (r, n) => (r.total + n === 0 ? 0 : Math.ceil((r.attended * 100) / (r.total + n))),
  belowAfterMissing: (r, n) => r.total + n > 0 && 100 * r.attended <= 74 * (r.total + n),
  atRisk: (r) => r.total > 0 && 100 * r.attended <= 74 * r.total,
  canSkipNow: (r) => (Rules.atRisk(r) ? 0 : Math.max(0, Math.floor((100 * r.attended - 74 * r.total - 1) / 74))),
  mustAttend: (r) => (Rules.atRisk(r) ? Math.floor((74 * r.total - 100 * r.attended) / 26) + 1 : 0),
  skipTillEnd: (r, left) => (r.total + left === 0 ? 0 : Math.floor((100 * r.attended + 26 * left - 74 * r.total - 1) / 100)),
  exempt: (s) => (s.grades?.cgpa ?? 0) >= 9,

  hint(r, left) {
    if (left == null) return Rules.atRisk(r) ? `attend the next ${Rules.mustAttend(r)} to reach 75%` : `can skip ${Rules.canSkipNow(r)} and stay at 75%`;
    const k = Rules.skipTillEnd(r, left);
    if (left === 0) return Rules.atRisk(r) ? "no classes left to reach 75%" : "no classes left";
    if (k < 0) return `75% can't be reached with ${left} classes left`;
    if (Rules.atRisk(r)) return `attend the next ${Rules.mustAttend(r)} to reach 75% (${left} left)`;
    if (k >= left) return left === 1 ? "can skip the last one" : `can skip all ${left} left`;
    return `can skip ${k} of the ${left} left`;
  },

  // The mean of each course's exact fraction, rounded up once at the end.
  overall(rows) {
    const held = rows.filter((r) => r.total > 0);
    if (!held.length) return null;
    let num = 0n, den = 1n;
    for (const r of held) {
      num = num * BigInt(r.total) + BigInt(r.attended) * den;
      den *= BigInt(r.total);
    }
    const d = den * BigInt(held.length);
    return Number((num * 100n + d - 1n) / d);
  },

  isLab: (type) => /lab/i.test(type || ""),
  key: (r) => `${r.courseCode}|${r.classType}`,
};

// An embedded course's theory and lab get one grade between them: entries of one course in one
// exam session become one, credits added; a course this semester is its theory and lab together.
const Grades = {
  merged(entries) {
    const groups = new Map();
    for (const e of entries || []) {
      const k = `${e.examMonth}|${e.courseCode}`;
      groups.set(k, [...(groups.get(k) || []), e]);
    }
    return [...groups.values()].map((parts) => parts.length === 1 ? parts[0] : {
      ...parts[0],
      courseTitle: parts.reduce((a, b) => (b.courseTitle.length < a.courseTitle.length ? b : a)).courseTitle,
      credits: parts.reduce((n, e) => n + e.credits, 0),
      grade: parts.map((e) => e.grade).find((g) => g != null) ?? null,
    });
  },
  courses(timetable) {
    const seen = new Set();
    const groups = new Map();
    for (const c of timetable || []) {
      if (!(c.credits > 0) || seen.has(`${c.courseCode}|${c.courseType}`)) continue;
      seen.add(`${c.courseCode}|${c.courseType}`);
      groups.set(c.courseCode, [...(groups.get(c.courseCode) || []), c]);
    }
    return [...groups.entries()].map(([code, parts]) => ({
      courseCode: code,
      courseName: parts.reduce((a, b) => (b.courseName.length < a.courseName.length ? b : a)).courseName,
      credits: parts.reduce((n, c) => n + c.credits, 0),
      parts: [...new Set(parts.map((c) => (Rules.isLab(c.courseType) ? "Lab" : "Theory")))],
    }));
  },
};

/** A slot table: a lab pair it only lists as halves (L17+L18, a break apart) reads as both halves. */
class SlotMap extends Map {
  get(slot) {
    const whole = super.get(slot);
    if (whole || !slot.includes("+")) return whole;
    const halves = slot.split("+").flatMap((x) => super.get(x) || []);
    return halves.length ? halves : undefined;
  }
}

/** Your campus's slot table: lines above any `[campus]` header are Vellore's. */
function parseSlots(text, campus = "vellore") {
  const map = new SlotMap();
  let section = "vellore";
  for (const raw of (text || "").split("\n")) {
    const line = raw.trim();
    if (!line || line.startsWith("#")) continue;
    if (line.startsWith("[") && line.endsWith("]")) { section = line.slice(1, -1).trim().toLowerCase(); continue; }
    if (section !== campus) continue;
    const [slot, ...fields] = line.split(" ").filter(Boolean);
    const mins = (t) => Number(t.slice(0, 2)) * 60 + Number(t.slice(2));
    map.set(slot, fields.map((f) => {
      const [day, range] = f.split(":");
      const [a, b] = range.split("-");
      return { day: Number(day), start: mins(a), end: mins(b), slot };
    }));
  }
  return map;
}

function splitSlots(slot) {
  const parts = (slot || "").split("+").map((x) => x.trim().toUpperCase()).filter(Boolean);
  if (!parts.length || !parts.every((x) => x.startsWith("L"))) return parts;
  const out = [];
  for (let i = 0; i < parts.length; i += 2) out.push(parts.slice(i, i + 2).join("+"));
  return out;
}

function matchAttendance(course, rows) {
  return rows.find((r) => r.classId && r.classId === course.classId)
    || rows.find((r) => r.courseCode === course.courseCode && Rules.isLab(r.classType) === Rules.isLab(course.courseType))
    || rows.find((r) => r.courseCode === course.courseCode) || null;
}

function weekOf(snapshot, slots) {
  const week = {};
  for (const course of snapshot.timetable) {
    const att = matchAttendance(course, snapshot.attendance);
    for (const part of splitSlots(course.slot)) {
      for (const m of slots.get(part) || []) {
        (week[m.day] ||= []).push({ course, meeting: m, attendance: att, isLab: Rules.isLab(course.courseType) || m.slot.startsWith("L") });
      }
    }
  }
  for (const d of Object.keys(week)) week[d].sort((a, b) => a.meeting.start - b.meeting.start);
  return week;
}

const Dates = {
  iso(d) {
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
  },
  parse(s) {
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(s || "");
    return m ? new Date(+m[1], +m[2] - 1, +m[3]) : null;
  },
  // VTOP's "15-Oct-2026" or "15-10-2026".
  vtop(s) {
    const m = /^(\d{1,2})-([A-Za-z]{3}|\d{2})-(\d{4})/.exec((s || "").trim());
    if (!m) return null;
    const month = /\d/.test(m[2]) ? +m[2] - 1 : "jan feb mar apr may jun jul aug sep oct nov dec".split(" ").indexOf(m[2].toLowerCase());
    return month < 0 ? null : new Date(+m[3], month, +m[1]);
  },
  weekday: (d) => (d.getDay() === 0 ? 7 : d.getDay()),
  addDays: (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n),
  between: (a, b) => Math.round((Dates.addDays(b, 0) - Dates.addDays(a, 0)) / 864e5),
  clock: (m) => `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`,
  short: (d) => d.toLocaleDateString("en-GB", { day: "numeric", month: "short" }),
  long: (d) => d.toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long" }),
  dayName: (n) => ["", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"][n],
};

// The calendar's cells, read as Android's AcademicCalendar.fromVtop reads them.
function calendarOf(cal) {
  if (!cal) return null;
  const names = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"];
  const days = new Map();
  for (const c of cal.cells) {
    const date = Dates.parse(c.date);
    const label = c.label.toLowerCase();
    let d;
    if (label.startsWith("instructional")) {
      const m = /(\w+)\s+day\s+order/i.exec(c.note);
      const order = m ? names.indexOf(m[1].toLowerCase()) + 1 : 0;
      d = { type: "Instructional", order: order > 0 ? order : Dates.weekday(date), note: c.note };
    } else if (label.startsWith("holiday") || label.includes("no instruction") || label.includes("non instruction")) {
      d = { type: "Holiday", order: 0, note: c.note };
    } else if (label.startsWith("cat")) {
      d = { type: /ii\s*$|2/.test(label.split("(")[0].trim()) ? "CAT-2" : "CAT-1", order: 0, note: "" };
    } else if (label.includes("mid term")) {
      d = { type: "MTT", order: 0, note: "" };
    } else if (!label.trim()) {
      d = { type: "None", order: 0, note: "" };
    } else {
      d = { type: c.label, order: 0, note: c.note };
    }
    d.date = date;
    d.instructional = d.type === "Instructional";
    d.exam = /^CAT|^FAT$|^MTT$/i.test(d.type);
    days.set(c.date, d);
  }
  const ins = [...days.values()].filter((d) => d.instructional).sort((a, b) => a.date - b.date);
  const lastWith = (...w) => [...ins].reverse().find((d) => d.note && w.every((x) => d.note.toLowerCase().includes(x)))?.date;
  const any = lastWith("last", "instruction");
  const lastDay = ins.at(-1)?.date ?? null;
  const lastTheory = lastWith("last", "theory") || any || lastDay;
  const lastLab = lastWith("last", "lab") || any || lastDay;
  return {
    group: cal.group,
    day: (date) => days.get(Dates.iso(date)) || null,
    days: [...days.values()].sort((a, b) => a.date - b.date),
    lastTheory,
    lastLab,
    timetableDay(date) {
      const d = days.get(Dates.iso(date));
      if (!d) return Dates.weekday(date);
      if (!d.instructional) return null;
      return d.order >= 1 && d.order <= 7 ? d.order : Dates.weekday(date);
    },
    daysLeft: (from) => ins.filter((d) => d.date >= Dates.addDays(from, 0) && (!lastTheory || d.date <= lastTheory)).length,
  };
}

function classesOn(week, date, cal) {
  const wd = cal ? cal.timetableDay(date) : Dates.weekday(date);
  return wd ? week[wd] || [] : [];
}

// Mirror Android's Revision.kt. Leave ten minutes either side of class and skip exam days.
function revisionPlan(now, exams, meetings) {
  const ordered = [...exams].sort((a, b) => a.d - b.d);
  const counts = new Map(), blocks = [];
  const earliest = now.getHours() * 60 + now.getMinutes() + 5;
  for (let offset = 0; offset < 7; offset++) {
    const day = Dates.addDays(now, offset);
    if (ordered.some(({ d }) => +d === +day)) continue;
    const busy = meetings(day), used = new Set();
    for (const [first, last] of [[540, 735], [840, 1215]]) {
      let start = first;
      while (start <= last && ((!offset && start < earliest) ||
        busy.some((m) => start < m.end + 10 && start + 55 > m.start))) start += 15;
      if (start > last) continue;
      const tomorrow = +Dates.addDays(day, 1);
      const count = (x) => counts.get(x.e.courseCode) || 0;
      const next = ordered.filter(({ e, d }) => d > day && e.courseCode.trim() && !used.has(e.courseCode))
        .sort((a, b) => Number(+b.d === tomorrow) - Number(+a.d === tomorrow) || count(a) - count(b))[0];
      if (!next) break;
      blocks.push({ day, start, e: next.e });
      used.add(next.e.courseCode);
      counts.set(next.e.courseCode, count(next) + 1);
    }
  }
  return blocks;
}

function planFor(week, at, cal) {
  const minute = at.getHours() * 60 + at.getMinutes();
  const today = classesOn(week, at, cal);
  const now = today.find((s) => minute >= s.meeting.start && minute < s.meeting.end) || null;
  let next = today.find((s) => s.meeting.start > minute) || null;
  let inDays = 0;
  let nextDate = next ? at : null;
  if (!next) {
    for (let d = 1; d <= 21; d++) {
      const when = Dates.addDays(at, d);
      const first = classesOn(week, when, cal)[0];
      if (first) {
        next = first;
        inDays = d;
        nextDate = when;
        break;
      }
    }
  }
  return { today, now, next, inDays, nextDate, minute, done: today.filter((s) => s.meeting.end <= minute).length, day: cal?.day(at) || null };
}

// Classes of this row's course still to come, from now to the last theory or lab day.
function remainingFor(row, week, cal, at, target = null) {
  if (!cal) return null;
  const end = Rules.isLab(row.classType) ? cal.lastLab : cal.lastTheory;
  if (!end) return null;
  const meetings = Object.values(week).flat().filter((s) => s.attendance && Rules.key(s.attendance) === Rules.key(row)).map((s) => s.meeting);
  if (!meetings.length) return null;
  const minute = at.getHours() * 60 + at.getMinutes();
  let count = 0;
  for (let d = Dates.addDays(at, 0); d <= end; d = Dates.addDays(d, 1)) {
    const wd = cal.timetableDay(d);
    if (!wd) continue;
    const today = Dates.iso(d) === Dates.iso(at);
    count += meetings.filter((m) => m.day === wd && (!today || m.start > minute)).length;
    if (target && count >= target) return d;
  }
  return target ? null : count;
}

const facultyKey = (name) => (name || "").toUpperCase().replace(/^(DR|PROF|MR|MRS|MS)\.?\s*/, "").replace(/[^A-Z ]/g, " ").trim().replace(/\s+/g, " ");
const matchKey = (name) => facultyKey(name).split(" ").sort().join(" ");
const titleCase = (s) => (s || "").toLowerCase().replace(/(^|[\s(.-])(\p{L})/gu, (m, a, b) => a + b.toUpperCase());
const clubName = (s) => titleCase(s).replace(/\(([^()]+)\)/g, (m, x) => `(${x.toUpperCase()})`).replace(/\bVit\b/g, "VIT");

// Each candidate starts at the beginning of at least one person's free interval.
function rankedBreaks(spans) {
  const best = new Map();
  for (const start of new Set(spans.map((w) => w.start))) {
    const active = spans.filter((w) => w.start <= start && w.end >= start + 30);
    for (const end of new Set(active.map((w) => w.end))) {
      const members = active.filter((w) => w.end >= end);
      const key = members.map((w) => w.id).join(",");
      const prev = best.get(key);
      if (!prev || end - start > prev.end - prev.start) best.set(key, { start, end, members });
    }
  }
  return [...best.values()].sort((a, b) => b.members.length - a.members.length || b.end - b.start - (a.end - a.start));
}

function scheduleChanges(old, s) {
  if (!old || old.semester.id !== s.semester.id) return [];
  const list = [];
  function compare(label, a, b) {
    if (b && b !== "-" && a !== b) list.push("+ " + label + " · " + (a || "pending") + " → " + b);
  }
  for (const c of s.timetable) {
    const p = old.timetable.find((x) => c.classId && x.classId === c.classId) ||
      old.timetable.find((x) => x.courseCode === c.courseCode && x.courseType === c.courseType);
    if (p) for (const k of ["venue", "slot", "faculty"]) compare(c.courseCode + " " + k, p[k], c[k]);
  }
  for (const e of s.exams) {
    const p = old.exams.find((x) => x.courseCode === e.courseCode && x.type === e.type && x.classId === e.classId);
    if (p || old.exams.length) for (const k of p ? ["seat", "date", "time", "venue"] : ["seat"])
      compare(e.courseCode + " " + e.type + " " + k, p?.[k], e[k]);
  }
  for (const c of s.assignments) {
    const prev = old.assignments.find((x) => x.classId === c.classId && x.courseCode === c.courseCode);
    for (const a of c.items) {
      const p = prev?.items.find((x) => a.code ? x.code === a.code : x.title === a.title);
      if (p) compare(c.courseCode + " " + a.title + " due", p.due, a.due);
    }
  }
  const before = calendarOf(old.calendar);
  const label = (d) => d.instructional ? "Day " + d.order : d.type;
  for (const day of calendarOf(s.calendar)?.days || []) {
    const p = before?.day(day.date);
    if (p) compare(Dates.short(day.date), label(p), label(day));
  }
  return list;
}

function revisionOptions(block, now, exams, occupied, meetings) {
  const options = [], until = exams.find(({ e }) => e === block.e)?.d;
  for (let i = 0; i < 7; i++) {
    const day = Dates.addDays(now, i);
    if (!until || day >= until || exams.some(({ d }) => +d === +day)) continue;
    const busy = meetings(day);
    for (const [a, b] of [[540, 735], [840, 1215]]) {
      for (let t = a; t <= b; t += 15) {
        if (!i && t < now.getHours() * 60 + now.getMinutes() + 5) continue;
        if (busy.some((m) => t < m.end + 10 && t + 55 > m.start)) continue;
        if (occupied.some((m) => +m.day === +day && t < m.start + 45 && t + 45 > m.start)) continue;
        options.push({ day, start: t });
        break;
      }
    }
  }
  return options;
}

function redistributeSkipped(blocks, now, exams, meetings) {
  const reserved = [...blocks], moves = {};
  for (const block of blocks.filter((b) => b.status === "Skipped")) {
    const next = revisionOptions(block, now, exams, reserved, meetings).find((o) =>
      o.day > block.day || (+o.day === +block.day && o.start > block.start));
    if (!next) continue;
    reserved.push(next);
    moves[block.id] = { move: { day: Dates.iso(next.day), start: next.start } };
  }
  return moves;
}

function revisionAgenda(now, exams, meetings, actions) {
  const key = (b) => [Dates.iso(b.day), b.e.courseCode, b.e.type, b.e.date, b.start < 840].join("|");
  const blocks = new Map();
  for (const [id, value] of Object.entries(actions)) {
    if (!value.move) continue;
    const [, code, type, date] = id.split("|");
    const exam = exams.find(({ e }) => e.courseCode === code && e.type === type && e.date === date);
    const day = Dates.parse(value.move.day), start = value.move.start;
    if (!exam || !day || day < Dates.addDays(now, 0) || day >= exam.d || exams.some(({ d }) => +d === +day)) continue;
    if (meetings(day).some((m) => start < m.end + 10 && start + 55 > m.start)) continue;
    blocks.set(id, { day, start, e: exam.e });
  }
  // Plan once from the day's first visit. A session should still be visible after it starts.
  const anchor = new Date(actions.anchor);
  const firstVisit = Number.isFinite(+anchor) && Dates.iso(anchor) === Dates.iso(now) && anchor <= now ? anchor : now;
  for (const b of revisionPlan(firstVisit, exams, meetings)) {
    if (blocks.has(key(b)) || [...blocks.values()].some((m) => +m.day === +b.day && Math.abs(m.start - b.start) < 45)) continue;
    blocks.set(key(b), b);
  }
  return [...blocks].map(([id, b]) => ({ ...b, id, status: actions[id]?.status }))
    .sort((a, b) => Number(!!a.status) - Number(!!b.status) || a.day - b.day || a.start - b.start);
}

// Run stop once el leaves the document, so navigating away cannot leave a camera
// or timer running behind the next screen. Re-adding el in the same redraw is fine:
// observer callbacks run after the redraw, when el is connected again. Returns a
// cancel function for when stop already ran by hand.
function stopWhenRemoved(el, stop) {
  const watcher = new MutationObserver(() => {
    if (!el.isConnected) { watcher.disconnect(); stop(); }
  });
  watcher.observe(document.documentElement, { childList: true, subtree: true });
  return () => watcher.disconnect();
}

if (typeof module !== "undefined") module.exports = { stopWhenRemoved, redistributeSkipped, revisionAgenda, rankedBreaks, scheduleChanges, revisionOptions, Rules, parseSlots, splitSlots, Dates, calendarOf, planFor, remainingFor, weekOf, facultyKey, matchKey, clubName, revisionPlan };
