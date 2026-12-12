"use strict";

// ---- emergency numbers ------------------------------------------------------------------------------

/**
 * Who to call, bundled so it works offline. Campus numbers are the ones each campus publishes
 * (vit.ac.in health services, chennai.vit.ac.in health centre, vitap.ac.in healthcare,
 * vitbhopal.ac.in contacts), checked December 2026; the national ones work anywhere. As on Android.
 */
const Emergency = {
  campus: {
    vellore: [
      ["Health centre", "0416 220 2000", "04162202000", "Round the clock, with ambulances. Also 0416 220 2217. 1st floor, A.L. Mudhaliar Block."],
      ["From a campus phone", "2000 · 2238 · 2217", null, "Ambulance, on the intercom."],
      ["First aid in the hostels", "2571 · 2744", null, "Men's G block 2571, ladies' E block 2744, on the intercom."],
    ],
    chennai: [
      ["Health centre", "044 3993 1100", "04439931100", "Round the clock, with two ambulances. Near Academic Block 2."],
      ["Campus office", "044 3993 1555", "04439931555", "The main line."],
    ],
    ap: [
      ["Ambulance", "79979 65624", "7997965624", "The campus ambulance."],
      ["Health centre", "0863 237 0905", "08632370905", "Open round the clock, with beds."],
    ],
    bhopal: [
      ["Helpline", "07560 350913", "07560350913", "The university's helpline. Each hostel has a doctor and an ambulance on call."],
      ["Reception", "07560 350900", "07560350900", "The main line. Also 350901 and 350902."],
    ],
  },
  national: [
    ["Emergency", "112", "112", "Police, fire or ambulance, anywhere in India."],
    ["Ambulance", "108", "108", "Free, across India."],
    ["Tele-MANAS", "14416", "14416", "Someone to talk to, free and private, any hour, in your language."],
  ],
};

function screenEmergency() {
  const group = (title, lines) => [h("h2", null, title), h("div.card.events", null, lines.map(([name, shown, dial, note], i) => [
    i ? h("hr.hair") : null,
    h("div.row", { style: { padding: "6px 0" } },
      h("div.grow", null, h("div.strong", null, name), small(note)),
      dial && App.mobile ? button(shown, () => api("open_link", { url: `tel:${dial}` }), "solid")
        : h("span.badge", { class: dial ? "on" : "", style: { fontSize: ".85rem" }, title: dial ? "Copy" : null, onclick: dial ? () => navigator.clipboard?.writeText(dial).then(() => toast(`${shown} copied`)) : null }, shown)),
  ]))];
  return h("div.page", null, pageTitle("Emergency numbers", App.mobile ? "Tap one to dial. They work without larpVIT reaching VTOP." : "Click a number to copy it. They work without larpVIT reaching VTOP."),
    group(CAMPUSES[App.campus]?.label || "Your campus", Emergency.campus[App.campus] || Emergency.campus.vellore),
    group("Anywhere in India", Emergency.national),
    small("Campus numbers from each campus's website, December 2026. Your warden's number is on your hostel's notice board."));
}

// ---- laundry days -----------------------------------------------------------------------------------

/**
 * Chennai's hostel laundry rota: each block takes its rooms in turn, Monday to Saturday, with nothing
 * on Sunday. From the rota students put together in September 2025; a student whose day has moved sets their own.
 * Vellore has no fixed days. As on Android.
 */
const Laundry = {
  chennai: {
    "A|M": [[112, 336], [337, 542], [543, 812], [813, 1031], [1032, 1243], [1244, 1523]],
    "B|F": [[101, 437], [438, 714], [715, 924], [925, 1129], [1130, 1340], [1341, 1551]],
    "C|F": [[113, 337], [338, 535], [536, 735], [736, 936], [937, 1135], [1136, 9999]],
    "C|M": [[1502, 1647], [101, 402], [403, 729], [730, 944], [945, 1220], [1221, 1501]],
    "D1|M": [[116, 405], [406, 625], [626, 908], [909, 1129], [1130, 1409], [1410, 1629]],
    "D2|M": [[101, 319], [320, 602], [603, 821], [822, 1131], [1132, 1414], [1415, 1635]],
    "E|M": [[201, 207], [208, 215], [216, 223], [224, 232], [233, 245], [246, 353]],
  },
  days: ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"],
  hasRota: () => App.campus === "chennai",
  blockOf(name) {
    const t = (name || "").toUpperCase().replace(/\b(BLOCK|HOSTEL|LADIES|MENS?|MEN'S|WOMEN'?S?|BOYS|GIRLS)\b/g, " ");
    const m = /\b([A-E])\s*-?\s*([12])?\b/.exec(t);
    return m ? m[1] + (m[2] || "") : null;
  },
  roomOf: (text) => { const all = (text || "").match(/\d{3,4}/g); return all ? Number(all.at(-1)) : null; },
  /** [weekday 1-6, [from, to]] for this hostel room, or null off the rota. */
  lookup(hostel, gender) {
    if (!Laundry.hasRota() || !hostel) return null;
    const block = Laundry.blockOf(hostel.block);
    const room = Laundry.roomOf(hostel.room);
    if (!block || room == null) return null;
    const g = /^f/i.test((gender || "").trim()) ? "F" : "M";
    const own = Object.keys(Laundry.chennai).filter((k) => k.startsWith(`${block}|`));
    const ranges = Laundry.chennai[`${block}|${g}`] || (own.length === 1 ? Laundry.chennai[own[0]] : null);
    if (!ranges) return null;
    const i = ranges.findIndex(([a, b]) => room >= a && room <= b);
    return i < 0 ? null : [i + 1, ranges[i]];
  },
  /** Your day, 1 = Monday: the one you set, else the rota's. */
  dayFor(p, s) {
    if (!Laundry.hasRota()) return null;
    if (p.laundryDay >= 1 && p.laundryDay <= 6) return p.laundryDay;
    return Laundry.lookup(s?.profile?.hostel, s?.profile?.gender)?.[0] ?? null;
  },
  /** At 8 PM the evening before your day. */
  reminders(p, s, now) {
    if (!p.laundry) return [];
    const day = Laundry.dayFor(p, s);
    if (!day) return [];
    const tomorrow = Dates.addDays(now, 1);
    const minute = now.getHours() * 60 + now.getMinutes();
    if (Dates.weekday(tomorrow) !== day || minute < 20 * 60 || minute > 20 * 60 + 45) return [];
    return [{ key: `laundry:${Dates.iso(tomorrow)}`, title: "Laundry tomorrow", text: "Tomorrow is your room's laundry day." }];
  },
};

/** The hostel screen's laundry card: your day, picking another, the evening-before reminder. */
function laundryCard(s) {
  if (!Laundry.hasRota()) return null;
  const box = h("div");
  const draw = () => {
    const p = AlertPrefs.get();
    const rota = Laundry.lookup(s?.profile?.hostel, s?.profile?.gender);
    const day = Laundry.dayFor(p, s);
    box.replaceChildren(h("div.card.vtop", null,
      h("div.strong", null, day ? `Your day: ${Laundry.days[day - 1]}` : "Pick your day"),
      small(p.laundryDay >= 1 ? "Set by you." : rota ? `Rooms ${rota[1][0]}${rota[1][1] < 9999 ? `–${rota[1][1]}` : " on"} go on this day.` : "Your block or room isn't on the rota larpVIT has, so pick the day your block gave you."),
      h("div", { style: { marginTop: "8px" } }, choiceRow(["Auto", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"], p.laundryDay || 0, (i) => { AlertPrefs.set({ ...AlertPrefs.get(), laundryDay: i }); draw(); })),
      h("label.row", { style: { marginTop: "10px", gap: "8px" } }, h("input", { type: "checkbox", checked: !!p.laundry, onchange: (e) => { AlertPrefs.set({ ...AlertPrefs.get(), laundry: e.target.checked }); } }), h("span", null, "Remind me at 8 PM the evening before"))));
  };
  draw();
  return [h("h2", null, "Laundry"), box];
}

// ---- VTOP's emailed sign-in code ----------------------------------------------------------------------

/** What the backend says when VTOP stops a sign-in for its emailed code. */
const CODE_ASKED = "VTOP emailed you a code";

/**
 * VTOP's emailed sign-in code (VIT-AP asks for one now and then). Nothing signs in again while
 * this is up, since a new sign-in would void the code that was sent. [done] runs once you're in.
 */
function codeCard(done, back) {
  const field = h("input.field", { inputmode: "numeric", autocomplete: "one-time-code", "aria-label": "Code", maxlength: 8, oninput: (e) => { e.target.value = e.target.value.replace(/[^0-9a-z]/gi, ""); } });
  const note = h("div.small", { role: "status" });
  const go = button("Sign in", async () => {
    if (field.value.length < 4) return;
    go.disabled = true;
    note.textContent = "Checking the code…";
    try {
      await api("login_code", { code: field.value });
      App.otpWait = false;
      done();
    } catch (e) {
      note.textContent = String(e);
      go.disabled = false;
    }
  }, "solid");
  const again = button("Send a new code", async () => {
    again.disabled = true;
    note.textContent = "Asking VTOP…";
    try {
      const r = await api("login_code_again");
      if (r === "in") { App.otpWait = false; done(); return; }
      field.value = "";
      note.textContent = "VTOP is sending a new code to your email.";
    } catch (e) {
      note.textContent = String(e);
    }
    again.disabled = false;
  });
  field.addEventListener("keydown", (e) => { if (e.key === "Enter") go.click(); });
  return h("div.card.vtop", { style: { borderColor: "var(--accent)", margin: "0 0 14px" } },
    h("div.strong", null, "Code from VTOP"),
    small("VTOP emailed a code to your VIT email to finish signing in. It asks now and then, after a quiet spell or on a new network."),
    h("div.row.wrap", { style: { marginTop: "10px", gap: "8px" } }, h("div.grow", { style: { minWidth: "140px" } }, field), go, again, back ? button("Back", back) : null),
    note);
}

// ---- Moodle's deadlines ------------------------------------------------------------------------------

/**
 * The campus Moodle (Chennai's): its own sign-in, then the dashboard timeline's deadlines. The
 * list lives encrypted on this computer; it's read again after a sync, at most every half hour.
 */
const Moodle = {
  state: null,
  async load() {
    Moodle.state = await api("moodle_status").catch(() => null);
    return Moodle.state;
  },
  /** After a sync: read Moodle again if signed in and the list is old. Quiet on failure. */
  async afterSync(force) {
    const st = Moodle.state || (await Moodle.load());
    if (!st?.available || !st.signedIn || (!force && Date.now() - (st.at || 0) < 30 * 60000)) return;
    Moodle.state = await api("moodle_refresh").catch(() => st);
  },
  /** Due today or tomorrow, for the alerts. */
  alerts(now) {
    const out = [];
    for (const d of Moodle.state?.list || []) {
      const n = Dates.between(Dates.addDays(now, 0), new Date(d.due * 1000));
      if ((n === 0 || n === 1) && d.due * 1000 > now) out.push({ key: `moodle:${d.id}|${d.due}|${n}`, title: `${n === 0 ? "Due today · " : "Due tomorrow · "}${d.name}`, text: d.course || "Moodle" });
    }
    return out;
  },
};

/** Study's way in to Moodle, on a campus that has one. */
function moodleLink() {
  const st = Moodle.state;
  if (!st?.available) return null;
  const open = (st.list || []).filter((d) => d.due * 1000 >= Date.now()).length;
  return button(!st.signedIn ? "Moodle deadlines · sign in" : open ? `Moodle · ${open} due` : "Moodle · nothing due", () => go("moodle"));
}

function moodleDue(d, now) {
  const at = new Date(d.due * 1000);
  const days = Dates.between(Dates.addDays(now, 0), at);
  const time = at.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" });
  if (at < now) return days === 0 ? `Was due ${time}` : `${-days} day${days === -1 ? "" : "s"} late`;
  if (days === 0) return `Today ${time}`;
  if (days === 1) return `Tomorrow ${time}`;
  return at.toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" });
}

function screenMoodle() {
  const page = h("div.page");
  let note = "";
  let busy = false;
  const draw = () => {
    const st = Moodle.state;
    const head = pageTitle("Moodle", `Deadlines from ${st?.host || "your campus Moodle"}. Its own sign-in, not VTOP's.`);
    if (!st) { page.replaceChildren(...[head, empty("Reading…")].flat().filter(Boolean)); return; }
    if (!st.available) { page.replaceChildren(...[head, empty(`larpVIT doesn't know a Moodle for ${here().label} yet.`)].flat().filter(Boolean)); return; }
    const err = note ? h("div.small.err", { style: { margin: "6px 0" } }, note) : null;
    if (!st.signedIn) {
      const user = h("input.field", { autocomplete: "username", "aria-label": "Moodle username", maxlength: 60 });
      const pass = h("input.field", { type: "password", autocomplete: "current-password", "aria-label": "Moodle password", maxlength: 100 });
      const form = h("form", { style: { maxWidth: "380px" }, onsubmit: async (e) => {
        e.preventDefault();
        if (busy || !user.value.trim() || !pass.value) return;
        busy = true;
        note = "";
        form.querySelector("button[type=submit]").textContent = "Signing in";
        try {
          Moodle.state = await api("moodle_sign_in", { username: user.value, password: pass.value });
        } catch (x) { note = String(x); }
        busy = false;
        draw();
      } }, small("Sign in with your Moodle username and password. larpVIT keeps them encrypted on this computer and only reads what's due; it never submits anything."),
        h("label", { style: { display: "block", marginTop: "10px" } }, label("Moodle username"), user),
        h("label", { style: { display: "block", marginTop: "10px" } }, label("Moodle password"), pass),
        err, h("div", { style: { marginTop: "12px" } }, h("button.btn.solid", { type: "submit" }, "Sign in to Moodle")));
      page.replaceChildren(...[head, form].flat().filter(Boolean));
      return;
    }
    const now = new Date();
    const list = st.list || [];
    const week = Dates.addDays(now, 7);
    const groups = [["Overdue", list.filter((d) => d.due * 1000 < now)], ["This week", list.filter((d) => d.due * 1000 >= now && new Date(d.due * 1000) < week)], ["Later", list.filter((d) => new Date(d.due * 1000) >= week)]];
    page.replaceChildren(...[head, err,
      list.length ? null : empty(st.at ? "Nothing due on Moodle for the next two months." : "Not read yet. Press Refresh."),
      groups.filter(([, l]) => l.length).map(([t, l]) => [h("h2", null, t), h("div.card.assignments", null, l.map((d, i) => [i ? h("hr.hair") : null,
        h("div.row", { style: { padding: "6px 0", cursor: d.url ? "pointer" : "default" }, onclick: () => d.url && api("open_link", { url: d.url }) },
          h("div.grow", null, h("div.strong", null, d.name), small([d.course, d.action].filter(Boolean).join(" · "))),
          h("span.badge", { class: d.due * 1000 < now || Dates.between(Dates.addDays(now, 0), new Date(d.due * 1000)) === 0 ? "on" : "" }, moodleDue(d, now)))]))]),
      h("div.row.wrap", { style: { marginTop: "14px" } },
        button(busy ? "Reading Moodle" : "Refresh", async () => {
          busy = true; note = ""; draw();
          try { Moodle.state = await api("moodle_refresh"); } catch (x) { note = String(x); }
          busy = false; draw();
        }, "solid"),
        button("Sign out of Moodle", async () => { Moodle.state = await api("moodle_sign_out"); draw(); })),
      small("Click one to open it on Moodle. Due today or tomorrow comes as a deadline alert, like VTOP's."),
    ].flat(Infinity).filter(Boolean));
  };
  if (Moodle.state) draw(); else Moodle.load().then(draw);
  draw();
  return page;
}
