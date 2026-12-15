// Exercise the actual UI modules with synthetic data. Never start a VTOP session.
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { execFileSync } = require("node:child_process");
const browser = [process.env.LARPVIT_BROWSER, "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe",
  "/usr/bin/chromium", "/usr/bin/google-chrome"].find((exe) => exe && fs.existsSync(exe));

test("18 friends, saved group, duplicate import, Week, course, exam, event and revision controls", { skip: !browser }, () => {
  const ui = path.resolve(__dirname, "../ui");
  const read = (file) => fs.readFileSync(path.join(ui, file), "utf8");
  const dir = fs.mkdtempSync(path.join(require("node:os").tmpdir(), "larpvit-ui-"));
  const file = path.join(dir, "smoke.html");
  const html = read("index.html")
    .replace("<head>", '<head><base href="' + pathToFileURL(ui + path.sep) + '"><script>window.onerror=m=>document.title="FAIL "+m;window.__TAURI__={core:{invoke:async()=>[]}}</script>')
    .replace('<script src="app.js"></script>', () => "<script>" + read("app.js").split("boot().catch")[0] + "</script>")
    .replace("</body>", () => "<script>(" + verify.toString() + ")().then(()=>{if(!document.title.startsWith('FAIL'))document.title='PASS'}).catch(e=>document.title='FAIL '+e)</script></body>");
  try {
    fs.writeFileSync(file, html);
    const output = execFileSync(browser, ["--headless", "--disable-gpu", "--no-first-run", "--user-data-dir=" + path.join(dir, "profile"),
      "--virtual-time-budget=3000", "--dump-dom", pathToFileURL(file).href], { encoding: "utf8", windowsHide: true, timeout: 60000, stdio: ["ignore", "pipe", "pipe"] });
    assert.equal(output.match(/<title>(.*?)<\/title>/)?.[1], "PASS");
  } finally {
    fs.rmSync(dir, { recursive: true, force: true, maxRetries: 5 });
  }
});

async function verify() {
  const area = document.getElementById("app");
  const t = { courseCode: "MA", courseName: "Math", courseType: "TH", slot: "A1", venue: "MB", faculty: "Jay", classId: "1" };
  const s = {
    semester: { id: "1", name: "Fall" }, attendance: [], timetable: [t, { ...t, slot: "D1" }],
    marks: [], exams: [], assignments: [], faculty: [], history: {}, feeds: { remarks: [], feedback: [], windows: [] },
  };
  App.slots = new Map(["A1", "D1"].map((slot, i) => [slot, [{ day: 1, start: 480 + 120 * i, end: 530 + 120 * i, slot }]]));
  Yours.data = { friends: Array.from({ length: 18 }, (_, i) => ({
    id: i + 1, name: "Friend " + i, week: "LARPVIT1:Sam:A1@SJT",
  })), points: [] };
  const page = screenFriends(s, { date: "2026-12-14", start: 530, end: 600 });
  area.append(page);
  function assert(ok, msg) { if (!ok) throw Error(msg); }
  function check(text) { assert(page.textContent.includes(text), "missing " + text); }
  function press(text) {
    const target = [...page.querySelectorAll("button")].find((b) => b.textContent === text);
    assert(target, "missing button " + text);
    target.click();
  }
  const tick = () => new Promise((resolve) => setTimeout(resolve, 20));
  check("18 of 18 free");
  press("Choose people");
  press("Clear");
  check("0 of 18");
  press("All");
  press("Done");
  press("Together");
  check("Free together");
  assert(!page.textContent.toLowerCase().includes("sun "), "Sunday leaked from Week");
  press("My break");
  check("18 of 18 free");

  press("Choose people");
  press("Clear");
  const pick = [...page.querySelectorAll("button")].find((b) => b.textContent.startsWith("Friend 0"));
  pick.click();
  const field = page.querySelector('[placeholder="Group name"]');
  field.value = "Lab";
  field.dispatchEvent(new Event("input"));
  press("Save group");
  await tick();
  assert(Yours.data.friends[0].groups.includes("Lab"), "group");
  press("Choose people");
  press("All");
  press("Lab");
  check("1 of 18 selected");
  press("Done");

  press("Manage");
  check("Saved friends");
  press("Share my QR code");
  check("Your code");
  press("Back to saved friends");
  for (let i = 0; i < 2; i++) {
    press("Paste a code they sent");
    page.querySelector('[placeholder="Their message or code"]').value = "LARPVIT1:Alex:A1@SJT";
    press("Add");
    await tick();
  }
  assert(Yours.data.friends.at(-1).name === "Alex 2", "duplicate");

  assert(!WeekCode.decode("LARPVIT1:" + "A".repeat(100) + ":A1@MB"), "name cap");
  assert(!WeekCode.decode("LARPVIT1:Alex:" + "A1@MB,".repeat(150)), "week cap");
  assert(!Ics.file([{ uid: "a\r\nBAD", title: "b\rBAD", date: new Date(), allDay: true }]).includes("\rBAD"), "calendar escapes CR");
  let stopped = 0;
  const old = window.__TAURI__.core.invoke;
  const saved = JSON.stringify(Yours.data);
  window.__TAURI__.core.invoke = async () => saved;
  await Yours.load();
  window.__TAURI__.core.invoke = old;
  assert(Yours.data.friends.length === 20, "retain stored week codes");
  Object.defineProperty(navigator, "mediaDevices", { value: { getUserMedia: async () => {
    const stream = new MediaStream();
    stream.getTracks = () => [{ stop: () => stopped++ }];
    return stream;
  } } });
  press("Scan with the camera");
  await tick();
  assert(page.querySelector("video"), "mounted QR camera");
  page.remove();
  await tick();
  assert(stopped === 1, "QR camera stopped");
  const scan = screenScanner(s, {});
  area.append(scan);
  Array.from(scan.querySelectorAll("button")).find(b => b.textContent === "Use the camera").click();
  await tick();
  assert(scan.querySelector("video"), "mounted scanner");
  scan.remove();
  await tick();
  assert(stopped === 2, "document camera stopped");
  area.append(page);

  const exam = { ...t, date: "18-Dec-2026", type: "CAT" };
  area.append(revisionCard(s, [{ e: exam, d: Dates.addDays(new Date(), 4) }]));
  const clickRevision = async (text) => {
    const control = [...area.lastElementChild.querySelectorAll("button")].find((b) => b.textContent.includes(text));
    assert(control, "missing revision control " + text);
    control.click();
    await tick();
  };
  await clickRevision("Done");
  assert(area.textContent.includes("1 completed this term"), "done");
  await clickRevision("Undo");
  assert(area.textContent.includes("0 completed this term"), "undo");
  await clickRevision("Skip");
  await clickRevision("Reschedule skipped");
  assert(Object.values(Yours.data.revision["term:1"]).some((a) => a.move), "reschedule");

  const event = eventSchedule(s, "14-Dec-2026")[0];
  assert(event.textContent.includes("Math"), "event");
  area.append(screenAttendance({ ...s, attendance: [{ ...t, classType: "Theory", attended: 2, total: 3 }] }));
  area.append(screenOverview({ ...s, marks: [{ ...t, items: [] }], exams: [exam],
    assignments: [{ ...t, items: [{ title: "HW", due: "Monday" }] }] }, { code: "MA" }));
  area.append(dayView(s, weekOf(s, App.slots), null, Dates.parse("2026-12-14"), () => {}));
  assert(area.lastElementChild.textContent.includes("20 free"), "Week gap");
  area.append(screenHome(s));
  Scan.pages = [{ image: { close() {} } }];
  Scan.name = "Private";
  screenScanner(s, { target: { classId: "another", code: "T2", title: "Second" } });
  assert(!Scan.pages.length && Scan.name === "Second", "scanner resets on target change");
  localStore.set("courseNames", "private");
  localStore.set("theme", "light");
  Uploads.state.set("item", {});
  clearAccountData();
  assert(!Uploads.state.size && !Scan.pages.length && !Scan.name, "pending work cleared");
  assert(!localStore.get("courseNames", "") && localStore.get("theme") === "light", "account cleared, theme retained");
}
