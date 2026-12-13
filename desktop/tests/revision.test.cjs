const test = require("node:test");
const assert = require("node:assert/strict");
const { revisionPlan, Dates } = require("../ui/logic.js");
const now = new Date(2026, 11, 14, 9, 30);
const paper = (courseCode, days) => ({ e: { courseCode }, d: Dates.addDays(now, days) });

test("skips exam days and gaps too short for both class buffers", () => {
  const exams = [paper("B", 4), paper("A", 1), paper("C", 4)];
  const blocks = revisionPlan(now, exams, () => [{ start: 540, end: 600 }, { start: 660, end: 705 }]);
  assert.equal(blocks[0].start, 720); // First quarter-hour after 11:45 + ten minutes.
  assert.equal(blocks[0].e.courseCode, "A");
  assert.ok(blocks.every(({ day }) => [0, 2, 3].includes(Dates.between(now, day))));
});

test("rotates courses and restricts sessions to the next seven days", () => {
  const blocks = revisionPlan(now, [paper("A", 9), paper("B", 10), paper("C", 11)], () => []);
  assert.equal(blocks.length, 14);
  assert.equal(blocks[0].start, 585);
  assert.deepEqual(blocks.slice(0, 3).map(({ e }) => e.courseCode), ["A", "B", "C"]);
  assert.equal(new Set(blocks.map(({ day, e }) => Dates.iso(day) + e.courseCode)).size, 14);
});

test("no available time, no courses or exam today", () => {
  const full = () => [{ start: 480, end: 1260 }];
  assert.deepEqual(revisionPlan(now, [paper("A", 2)], full), []);
  assert.deepEqual(revisionPlan(now, [], () => []), []);
  assert.deepEqual(revisionPlan(now, [paper("A", 0)], () => []), []);
});
