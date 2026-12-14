const test = require("node:test");
const assert = require("node:assert/strict");
const { stopWhenRemoved, redistributeSkipped, rankedBreaks, scheduleChanges, revisionOptions, revisionAgenda, remainingFor, Dates } = require("../ui/logic.js");
const now = new Date(2026, 11, 14, 8, 0);
const day = (n) => Dates.addDays(now, n);

test("overlap accounts for separate intervals, same names and 30-minute boundary", () => {
  const span = (id, start, end) => ({ id, name: "Sam", start, end });
  const result = rankedBreaks([span(1, 480, 540), span(2, 510, 570), span(3, 511, 560)]);
  assert.equal(result[0].members.length, 2);
  assert.equal(result[0].end - result[0].start, 49);
  assert.ok(result.some((r) => r.start === 510 && r.end === 540 && r.members.length === 2));
  assert.deepEqual(rankedBreaks([span(1, 480, 509)]), []);
});

test("18 people with staggered timetables", () => {
  const spans = Array.from({ length: 18 }, (_, id) => ({ id, start: 480 + id, end: 540 + id }));
  const [first] = rankedBreaks(spans);
  assert.deepEqual([first.start, first.end, first.members.length], [497, 540, 18]);
});

test("changes match by course and semester and ignore missing records", () => {
  const s = { semester: { id: "A" }, timetable: [{ courseCode: "MA", classId: "1", venue: "SJT" }],
    assignments: [{ courseCode: "MA", classId: "1", items: [{ code: "HW", title: "HW", due: "Monday" }] }],
    exams: [{ type: "CAT", courseCode: "MA", seat: "" }] };
  const t = structuredClone(s);
  Object.assign(t.timetable[0], { venue: "TT", faculty: "Anne", slot: "A1" });
  t.assignments[0].items[0].due = "Tuesday";
  t.exams[0].seat = "1";
  assert.equal(scheduleChanges(s, t).length, 5);
  assert.deepEqual(scheduleChanges(t, t), []);
  assert.deepEqual(scheduleChanges(t, { ...t, timetable: [] }), []);
  assert.deepEqual(scheduleChanges(s, { ...t, semester: { id: "B" } }), []);
});

test("recovery counts only future classes, including swapped day orders", () => {
  const row = { courseCode: "MA", classType: "TH", attended: 2, total: 3 };
  const cal = { lastTheory: day(2), timetableDay: (d) => +d === +day(1) ? null : 1 };
  const week = { 1: [{ attendance: row, meeting: { day: 1, start: 480 } }] };
  assert.equal(+remainingFor(row, week, cal, now, 1), +day(2));
  assert.equal(remainingFor(row, week, cal, now, 2), null);
});

test("saved move survives reopening after the source day and skips exam days", () => {
  const exams = [{ e: { courseCode: "A", type: "CAT", date: "18-Dec-2026" }, d: day(4) }];
  const empty = () => [];
  const blocks = revisionAgenda(now, exams, empty, {});
  const first = blocks[0];
  const options = revisionOptions(first, now, exams, blocks, empty);
  assert.equal(options[0].start, 585);
  assert.ok(options.every((o) => o.day < day(4)));
  const actions = { [first.id]: { move: { day: Dates.iso(day(1)), start: 585 }, status: "Completed" } };
  const moved = revisionAgenda(day(1), exams, empty, actions).find((b) => b.id === first.id);
  assert.equal(moved.status, "Completed");
  assert.equal(moved.start, 585);
  assert.equal(revisionAgenda(day(1), exams, () => [{ start: 605, end: 680 }], actions).find((b) => b.id === first.id), undefined);
});

test("today stays anchored and skipped blocks get distinct later times", () => {
  const exams = ["A","B"].map((courseCode) => ({ e: { courseCode, type: "CAT", date: "18-Dec-2026" }, d: day(4) }));
  const empty = () => [];
  const later = new Date(2026, 11, 14, 11, 0);
  const blocks = revisionAgenda(later, exams, empty, { anchor: +now });
  assert.equal(blocks[0].start, 540);
  blocks[0].status = blocks[1].status = "Skipped";
  const moves = redistributeSkipped(blocks, later, exams, empty);
  assert.equal(Object.keys(moves).length, 2);
  assert.ok(moves[blocks[0].id].move.start >= 665);
  assert.equal(Object.keys(redistributeSkipped(blocks, later, exams, () => [{ start: 0, end: 1440 }])).length, 0);
});

test("stopWhenRemoved stops once the element leaves the document", () => {
  let callback, disconnected = false;
  global.MutationObserver = class {
    constructor(cb) { callback = cb; }
    observe() {}
    disconnect() { disconnected = true; }
  };
  global.document = { documentElement: {} };
  try {
    const el = { isConnected: true };
    let stops = 0;
    const cancel = stopWhenRemoved(el, () => stops++);
    callback();
    assert.equal(stops, 0);
    el.isConnected = false;
    callback();
    assert.equal(stops, 1);
    assert.equal(disconnected, true);
    cancel();
  } finally {
    delete global.MutationObserver;
    delete global.document;
  }
});
