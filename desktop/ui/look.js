// How larpVIT looks, the phone's look colour for colour: near-black or cream paper, grey steps,
// one accent you pick, and the second ink drawn from it. Welcome and Set up live here too.
"use strict";

// ---- colour arithmetic --------------------------------------------------------------------------

const Colour = {
  rgb(hex) {
    const n = parseInt(hex.slice(1), 16);
    return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
  },
  hex: (c) => `#${c.map((v) => Math.round(Math.min(255, Math.max(0, v))).toString(16).padStart(2, "0")).join("")}`,
  lerp(a, b, t) {
    const [x, y] = [Colour.rgb(a), Colour.rgb(b)];
    return Colour.hex(x.map((v, i) => v + (y[i] - v) * t));
  },
  lum(hex) {
    const [r, g, b] = Colour.rgb(hex).map((v) => {
      const c = v / 255;
      return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
    });
    return 0.2126 * r + 0.7152 * g + 0.0722 * b;
  },
  contrast(a, b) {
    const [x, y] = [Colour.lum(a) + 0.05, Colour.lum(b) + 0.05];
    return Math.max(x, y) / Math.min(x, y);
  },
};

// ---- the inks -------------------------------------------------------------------------------------

/** id, name, night, day: the phone's five accents. */
const ACCENTS = [["red", "Red", "#D44A3F", "#C8261E"], ["blue", "Blue", "#5A86D0", "#2D5FB0"], ["green", "Green", "#4E9C6C", "#2E7A4C"], ["ochre", "Ochre", "#C98A2E", "#9A600C"], ["violet", "Violet", "#9474D0", "#6A48A8"]];
const INKS_NIGHT = { paper: "#111112", surface: "#1B1B1D", raised: "#26262A", text: "#ECEAE4", muted: "#9A978F", rule: "#2E2E33", on: "#F7F2E8", hostel: "#5B7FA8", food: "#C99A4E", green: "#6F9160", service: "#9A86B8" };
const INKS_DAY = { paper: "#EFE8DA", surface: "#E5DCC9", raised: "#D9CDB5", text: "#141311", muted: "#5A564E", rule: "#CDBFA6", on: "#FFF8EE", hostel: "#3D6795", food: "#A8701E", green: "#4C6E3C", service: "#6A5690" };
const THEMES = [["system", "Auto"], ["light", "Day"], ["dark", "Night"], ["custom", "System file"]];
const TEXT_SIZES = [100, 115, 130];

const isHex = (v) => typeof v === "string" && /^#[0-9a-f]{6}$/i.test(v.trim());
const pickHex = (...vals) => {
  for (const v of vals) if (isHex(v)) return v.trim();
  return null;
};

/** Accepts either larpVIT's own ink names or a Material 3 / Matugen palette JSON. */
function normalizeCustomTheme(raw) {
  if (!raw || typeof raw !== "object") return null;
  const paper = pickHex(raw.paper, raw.background, raw.surface);
  const accent = pickHex(raw.accent, raw.a, raw.primary, raw.color1, raw.color4);
  if (!paper && !accent) return null;
  const dark = typeof raw.dark === "boolean" ? raw.dark : (paper ? Colour.lum(paper) < 0.4 : true);
  const fallback = dark ? INKS_NIGHT : INKS_DAY;
  const resolvedPaper = paper || fallback.paper;
  const surface = pickHex(raw.surfaceContainerLow, raw.surface !== resolvedPaper ? raw.surface : null, raw.surfaceVariant) || Colour.lerp(resolvedPaper, dark ? "#ffffff" : "#000000", 0.045);
  const raised = pickHex(raw.raised, raw.surfaceContainer, raw.surfaceContainerHigh, raw.surfaceVariant) || Colour.lerp(surface, dark ? "#ffffff" : "#000000", 0.06);
  const text = pickHex(raw.text, raw.ink, raw.onSurface, raw.foreground, raw.onBackground) || fallback.text;
  const muted = pickHex(raw.muted, raw.onSurfaceVariant, raw.color8) || Colour.lerp(text, resolvedPaper, 0.42);
  const rule = pickHex(raw.rule, raw.outlineVariant, raw.outline) || Colour.lerp(resolvedPaper, text, 0.18);
  const a = accent || (dark ? ACCENTS[0][2] : ACCENTS[0][3]);
  const on = pickHex(raw.on, raw.onPrimary, raw.onAccent) || (Colour.lum(a) > 0.36 ? "#141311" : "#F7F2E8");
  const second = pickHex(raw.second, raw.secondary) || Colour.lerp(a, muted, dark ? 0.5 : 0.42);
  return {
    name: typeof raw.name === "string" && raw.name.trim() ? raw.name.trim() : "System file",
    dark,
    paper: resolvedPaper,
    surface,
    raised,
    text,
    muted,
    rule,
    a,
    on,
    second,
    page: pickHex(raw.page, raw.surfaceContainerLowest) || Colour.lerp(resolvedPaper, "#000000", dark ? 0.25 : 0.06),
    hostel: pickHex(raw.hostel, raw.secondary) || fallback.hostel,
    food: pickHex(raw.food, raw.tertiary) || fallback.food,
    green: pickHex(raw.green, raw.tertiary, raw.color2) || fallback.green,
    service: pickHex(raw.service, raw.secondary) || fallback.service,
    fontSans: typeof raw.fontSans === "string" ? raw.fontSans.trim() : "",
    fontDisplay: typeof raw.fontDisplay === "string" ? raw.fontDisplay.trim() : "",
    fontMono: typeof raw.fontMono === "string" ? raw.fontMono.trim() : "",
    radius: Number.isFinite(Number(raw.radius)) ? Number(raw.radius) : null,
  };
}

const Look = {
  custom: null,
  customPath: "",
  setCustomTheme(raw, path = "") {
    if (path) Look.customPath = path;
    Look.custom = normalizeCustomTheme(raw);
    applyTheme();
  },
  accent: () => Math.max(0, ACCENTS.findIndex((a) => a[0] === (typeof localStore !== "undefined" ? localStore.get("accent", "red") : "red"))),
  setAccent(i) {
    localStore.set("accent", ACCENTS[i][0]);
    applyTheme();
  },
  theme() {
    const stored = typeof localStore !== "undefined" ? localStore.get("theme", "") : "";
    if (stored) return stored;
    return Look.custom ? "custom" : "system";
  },
  isDark() {
    const t = Look.theme();
    if (t === "custom" && Look.custom) return Look.custom.dark;
    return t === "dark" || (t === "system" && typeof matchMedia === "function" && matchMedia("(prefers-color-scheme: dark)").matches);
  },
  contrast: () => (typeof localStore !== "undefined" ? localStore.get("contrast", "0") === "1" : false),
  textSize: () => (typeof localStore !== "undefined" ? Number(localStore.get("textSize", "100")) || 100 : 100),
  // One look now; kept so older call sites still read.
  isEditorial: () => true,

  /** The inks to print with: the ground for day or night, your accent, and the second ink from it. */
  inks(dark = Look.isDark()) {
    if (Look.theme() === "custom" && Look.custom) {
      const i = { ...Look.custom };
      if (Look.contrast()) {
        i.muted = Colour.lerp(i.muted, i.text, 0.4);
        i.rule = Colour.lerp(i.paper, i.text, 0.4);
      }
      return i;
    }
    const base = dark ? INKS_NIGHT : INKS_DAY;
    const accent = ACCENTS[Look.accent()];
    const a = dark ? accent[2] : accent[3];
    const i = { ...base, dark, a, second: Colour.lerp(a, base.muted, dark ? 0.5 : 0.42), name: accent[1] };
    if (Look.contrast()) {
      i.muted = Colour.lerp(base.muted, base.text, 0.4);
      i.rule = Colour.lerp(base.paper, base.text, 0.4);
    }
    return i;
  },
};

function applyTheme() {
  if (typeof document === "undefined") return;
  const i = Look.inks();
  const root = document.documentElement;
  root.dataset.theme = i.dark ? "dark" : "light";
  root.dataset.contrast = Look.contrast() ? "1" : "0";
  root.style.fontSize = `${Look.textSize()}%`;
  const set = (k, v) => root.style.setProperty(k, v);
  for (const k of ["paper", "surface", "raised", "muted", "rule", "on", "second", "hostel", "food", "green", "service"]) set(`--${k}`, i[k]);
  set("--ink", i.text);
  set("--accent", i.a);
  if (i.fontSans) set("--sans", i.fontSans); else root.style.removeProperty("--sans");
  if (i.fontDisplay) set("--display", i.fontDisplay); else root.style.removeProperty("--display");
  if (i.fontMono) set("--mono", i.fontMono); else root.style.removeProperty("--mono");
  if (i.radius != null) set("--r", `${i.radius}px`); else root.style.removeProperty("--r");
  // The older names, for the screens that still print with them.
  set("--coral", i.a);
  set("--on-coral", i.on);
  set("--teal", i.text);
  set("--teal-ink", i.text);
  set("--on-teal", i.paper);
  set("--soft-rule", i.rule);
  set("--page", i.page || (i.dark ? "#0A0A0B" : "#E2D9C6"));
  const meta = document.querySelector('link[rel="icon"]');
  if (meta) meta.href = `icons/${ACCENTS[Look.accent()][0]}.png`;
  for (const c of document.querySelectorAll("canvas.bannerart, canvas.artthumb")) {
    const idx = Number(c.dataset.artStyle);
    if (Number.isFinite(idx)) drawArt(c, idx);
  }
  window.dispatchEvent(new CustomEvent("larpvit-theme", { detail: i }));
}

// ---- you ------------------------------------------------------------------------------------------

// Your avatar is your mascot: see mascot.js.

// ---- small pieces ---------------------------------------------------------------------------------

/** Chips where the chosen one is solid. */
function choiceRow(options, selected, onselect) {
  return h("div.chips", { role: "radiogroup" }, options.map((t, i) => h("button.chip", { type: "button", role: "radio", "aria-checked": i === selected, class: i === selected ? "on" : "", onclick: () => onselect(i) }, t)));
}

function toggleRow(title, body, on, ontoggle) {
  return h("button.settingrow", { type: "button", role: "switch", "aria-checked": on, onclick: ontoggle },
    h("div.grow", null, h("div.strong", null, title), body ? small(body) : null),
    h("span.switch", { class: on ? "on" : "" }, h("i")));
}

function settingRow(title, body, action, onclick) {
  return h("div.settingrow", null, h("div.grow", null, h("div.strong", null, title), body ? small(body) : null), action ? button(action, onclick) : null);
}

function settingsCard(title, ...kids) {
  return h("div.card.settingscard", null, title ? label(title) : null, ...kids);
}

/** The five accents as swatches; the app recolours as you pick. */
function accentRow(redraw) {
  const at = Look.accent();
  const dark = Look.isDark();
  return h("div.chips", { role: "radiogroup", "aria-label": "Accent" }, ACCENTS.map(([, name, night, day], i) =>
    h("button.swatch", { type: "button", role: "radio", "aria-checked": i === at, "aria-label": name, title: name, class: i === at ? "on" : "", style: { background: dark ? night : day }, onclick: () => { Look.setAccent(i); redraw(); } })));
}

function themeRow(redraw) {
  const t = Look.theme();
  return choiceRow(THEMES.map((x) => x[1]), Math.max(0, THEMES.findIndex((x) => x[0] === t)), (i) => { localStore.set("theme", THEMES[i][0]); applyTheme(); redraw(); });
}

function textSizeRow(redraw) {
  return choiceRow(TEXT_SIZES.map((x) => `${x}%`), Math.max(0, TEXT_SIZES.indexOf(Look.textSize())), (i) => { localStore.set("textSize", String(TEXT_SIZES[i])); applyTheme(); redraw(); });
}

function contrastRow(redraw) {
  return toggleRow("Higher contrast", "Firmer rules and captions, no dots.", Look.contrast(), () => { localStore.set("contrast", Look.contrast() ? "0" : "1"); applyTheme(); redraw(); });
}

// ---- the picture ----------------------------------------------------------------------------------

const PRINTS = ["Hills", "Sun", "Blocks", "Dots"];

const Banner = {
  get() {
    try {
      return { style: 0, photo: false, focus: 0.5, ...JSON.parse(localStore.get("banner", "{}")) };
    } catch {
      return { style: 0, photo: false, focus: 0.5 };
    }
  },
  set: (b) => localStore.set("banner", JSON.stringify(b)),
};

/** The built-in prints, cut from flat shapes in your inks, the phone's own. */
function drawArt(c, style) {
  const rect = c.getBoundingClientRect();
  const dpr = window.devicePixelRatio || 1;
  const W = Math.max(1, rect.width);
  const H = Math.max(1, rect.height);
  if (c.width !== Math.round(W * dpr) || c.height !== Math.round(H * dpr)) {
    c.width = Math.round(W * dpr);
    c.height = Math.round(H * dpr);
  }
  const x = c.getContext("2d");
  const i = Look.inks();
  x.setTransform(dpr, 0, 0, dpr, 0, 0);
  const fill = (col, l, t, w, hh) => { x.fillStyle = col; x.fillRect(l, t, w, hh); };
  const dots = (col, l, t, w, hh, cell = 7, r = 1.5) => {
    if (Look.contrast()) return;
    x.fillStyle = col;
    for (let y = t + cell / 2; y < t + hh; y += cell) for (let px = l + cell / 2; px < l + w; px += cell) { x.beginPath(); x.arc(px, y, r, 0, 7); x.fill(); }
  };
  fill(i.surface, 0, 0, W, H);
  if (style === 0) {
    dots(i.second, 0, 0, W, H * 0.62);
    x.fillStyle = i.food;
    x.beginPath(); x.arc(W * 0.72, H * 0.38, H * 0.22, 0, 7); x.fill();
    fill(i.text, W * 0.52, H * 0.42, W * 0.05, H * 0.38);
    fill(i.text, W * 0.59, H * 0.52, W * 0.05, H * 0.28);
    x.fillStyle = i.raised;
    x.beginPath(); x.moveTo(W * 0.3, H); x.quadraticCurveTo(W * 0.5, H * 0.66, W * 0.8, H * 0.72); x.quadraticCurveTo(W * 0.95, H * 0.75, W, H * 0.7); x.lineTo(W, H); x.closePath(); x.fill();
    x.fillStyle = i.paper;
    x.beginPath(); x.moveTo(W * 0.45, H); x.quadraticCurveTo(W * 0.75, H * 0.84, W, H * 0.9); x.lineTo(W, H); x.closePath(); x.fill();
  } else if (style === 1) {
    dots(i.second, 0, 0, W, H);
    x.fillStyle = i.a;
    x.beginPath(); x.arc(W * 0.62, H * 0.62, H * 0.36, Math.PI, 0); x.fill();
    fill(i.paper, 0, H * 0.62, W, H * 0.38);
    fill(i.text, 0, H * 0.62, W, 2);
  } else if (style === 2) {
    const cols = [0, 0.3, 0.55, 0.78, 1];
    const tones = [i.raised, i.paper, i.second, i.raised, i.a, i.paper, i.raised, i.surface];
    let k = 0;
    for (let r = 0; r < 2; r++) for (let q = 0; q < 4; q++) {
      fill(tones[k++], W * cols[q], H * r * 0.5, W * (cols[q + 1] - cols[q]), H * 0.5);
    }
    x.strokeStyle = i.rule;
    x.lineWidth = 1;
    for (const v of cols.slice(1, -1)) { x.beginPath(); x.moveTo(W * v, 0); x.lineTo(W * v, H); x.stroke(); }
    x.beginPath(); x.moveTo(0, H / 2); x.lineTo(W, H / 2); x.stroke();
  } else {
    x.fillStyle = i.a;
    for (let y = 6; y < H; y += 12) for (let px = 6; px < W; px += 12) { x.beginPath(); x.arc(px, y, 12 * 0.46 * (px / W), 0, 7); x.fill(); }
  }
}

/** Your photo, cropped at its focus, or the chosen print. */
function bannerBackground(b, cls = "bannerart") {
  if (b.photo && Yours.data.bannerPhoto) return h(`img.${cls}`, { src: Yours.data.bannerPhoto, alt: "", style: { objectFit: "cover", objectPosition: `50% ${b.focus * 100}%` } });
  const c = h(`canvas.${cls}`, { "aria-hidden": "true", "data-art-style": String(b.style) });
  new ResizeObserver(() => drawArt(c, b.style)).observe(c);
  return c;
}

/** Make the picture on Today yours: a print or your own photo. Nothing leaves this computer. */
function screenDisplayCard(s) {
  const page = h("div.page");
  const fileInput = h("input", { type: "file", accept: "image/*", hidden: true, onchange: async (e) => {
    const f = e.target.files[0];
    if (!f) return;
    try {
      Yours.data.bannerPhoto = await shrinkImage(f, 1600, 0.82);
      await Yours.save();
      Banner.set({ ...Banner.get(), photo: true });
      draw();
    } catch {
      toast("Couldn't read that image.");
    }
  } });
  const draw = () => {
    const b = Banner.get();
    const set = (next) => { Banner.set(next); draw(); };
    page.replaceChildren(...[
      pageTitle("Picture", null, button("Back", () => history.back())),
      h("div", { style: { maxWidth: "640px" } }, todayPicture(s)),
      h("h2", null, "Print"),
      h("div.prints", null, PRINTS.map((name, i) => h("button.artoption", { type: "button", role: "radio", "aria-checked": !b.photo && b.style === i, class: !b.photo && b.style === i ? "on" : "", onclick: () => set({ ...b, style: i, photo: false }) }, bannerBackground({ style: i, photo: false }, "artthumb"), h("div.label", null, name)))),
      h("div.row.wrap", { style: { marginTop: "12px" } }, button(b.photo ? "Another photo" : "Your photo", () => fileInput.click(), "solid"),
        b.photo ? button("Remove photo", async () => { delete Yours.data.bannerPhoto; await Yours.save(); set({ ...b, photo: false }); }) : null),
      fileInput,
      b.photo ? [h("h2", null, "Show"), choiceRow(["Top", "Middle", "Bottom"], [0, 0.5, 1].findIndex((x) => Math.abs(x - b.focus) < 0.2), (i) => set({ ...b, focus: [0, 0.5, 1][i] }))] : null,
    ].flat(Infinity).filter(Boolean));
  };
  draw();
  return page;
}

/** An image file as a JPEG data URI no larger than [max] pixels across. */
function shrinkImage(file, max, quality) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      const k = Math.min(1, max / Math.max(img.width, img.height));
      const c = h("canvas", { width: Math.round(img.width * k), height: Math.round(img.height * k) });
      c.getContext("2d").drawImage(img, 0, 0, c.width, c.height);
      URL.revokeObjectURL(url);
      resolve(c.toDataURL("image/jpeg", quality));
    };
    img.onerror = () => { URL.revokeObjectURL(url); reject(new Error("unreadable")); };
    img.src = url;
  });
}

// ---- look settings --------------------------------------------------------------------------------

/** Accent, day or night, contrast and text size: everything the look has. */
function screenColours() {
  const page = h("div.page");
  const draw = () => page.replaceChildren(...[
    pageTitle("Look", null, button("Back", () => history.back())),
    h("div.stack", { style: { maxWidth: "640px" } },
      settingsCard("Accent", h("div", { style: { marginTop: "10px" } }, accentRow(draw))),
      settingsCard("Theme", h("div", { style: { marginTop: "10px" } }, themeRow(draw))),
      settingsCard("Text", h("div", { style: { marginTop: "10px" } }, textSizeRow(draw)), contrastRow(draw)),
      settingsCard("Today", settingRow("Picture", null, "Change", () => go("displaycard")))),
  ].flat(Infinity).filter(Boolean));
  draw();
  return page;
}

// ---- welcome and set up ---------------------------------------------------------------------------

/** Before signing in: your accent and day or night. Both stay in Settings afterwards. */
function screenWelcome(onContinue) {
  const box = h("div.welcome");
  const draw = () => {
    box.replaceChildren(
      h("div.row", { style: { gap: "12px" } }, h("img", { src: "logo.png", alt: "", style: { width: "44px", height: "44px" } }), h("div.wordmark", null, wordmark())),
      h("h1.hero", null, "Make it yours"),
      h("div.welcomegrid", null,
        h("div.stack", null, label("Accent"), accentRow(draw), label("Theme"), themeRow(draw), label("Text"), textSizeRow(draw)),
        h("div", { style: { maxWidth: "420px" } }, sampleTiles())),
      h("div", { style: { marginTop: "26px", maxWidth: "420px" } },
        h("button.btn.solid.wide", { type: "button", onclick: () => { localStore.set("welcomed", "1"); onContinue(); } }, App.signedIn ? "Continue" : "Continue to sign in")));
  };
  draw();
  document.getElementById("app").replaceChildren(h("div.fullpage", null, box));
}

/** "larp" in the text ink and "VIT" in the accent, as on the phone. */
function wordmark() {
  return [h("span", null, "larp"), h("span", { style: { color: "var(--accent)" } }, "VIT")];
}

function sampleTiles() {
  return h("div.todaygrid", null,
    h("div.tile.accent.dots", null, h("div.tilebody", null, h("div.label", null, "At risk"), h("div.display", { style: { fontSize: "40px" } }, "68%"), h("div.strong", null, "Programming Basics"))),
    h("div.tile", null, h("div.tilebody", null, h("div.label", { style: { color: "var(--accent)" } }, "Next · MB-210"), h("div.display", { style: { fontSize: "40px" } }, "09:00"), h("div.strong", null, "Calculus"))));
}

/** Once, after the first sync: the few things worth deciding now, each one optional. */
function screenSetup(s, onDone) {
  const box = h("div.welcome", { style: { maxWidth: "640px" } });
  const draw = () => {
    const p = AlertPrefs.get();
    box.replaceChildren(
      h("h1.hero", null, "Set up"),
      h("div.stack", { style: { marginTop: "16px" } },
        settingsCard("Notifications",
          toggleRow("Let larpVIT notify you", "Low attendance, new marks, what's due and exams.", p.on, () => { AlertPrefs.set({ ...p, on: !p.on }); draw(); }),
          toggleRow("Before class", "10 minutes before, for courses near the line.", p.beforeClass > 0, () => { AlertPrefs.set({ ...p, beforeClass: p.beforeClass > 0 ? 0 : 10, beforeClassNearLine: true }); draw(); })),
        settingsCard("Sync",
          toggleRow("In the background", "At :15 and :45 from the tray.", Background.on(), () => { Background.set(!Background.on()); draw(); }),
          autostartRow(draw)),
        s && s.semesters.length > 1 ? settingsCard("Semester",
          h("div", { style: { marginTop: "8px" } }, choiceRow(s.semesters.slice(0, 3).map((x) => x.name.split(" - ")[0]), s.semesters.slice(0, 3).findIndex((x) => x.id === s.semester.id), (i) => {
            const id = s.semesters[i].id;
            if (id !== s.semester.id) { Choices.setSemester(id); sync(true).then(() => { s = App.snapshot; draw(); }); }
          }))) : null),
      h("div", { style: { marginTop: "20px" } }, h("button.btn.solid.wide", { type: "button", onclick: () => { localStore.set("setupDone", "1"); onDone(); } }, "Done")));
  };
  draw();
  document.getElementById("app").replaceChildren(h("div.fullpage", null, box));
}

function autostartRow(redraw) {
  const row = h("div");
  api("autostart_on").then((on) => {
    row.replaceChildren(toggleRow("Start with this computer", "Opens quietly in the tray.", on, async () => {
      try {
        await api("set_autostart", { on: !on });
      } catch (e) {
        toast(e);
      }
      redraw();
    }));
  }).catch(() => {});
  return row;
}

function tile(cls, onclick, description, ...kids) {
  return h(`button.tile${cls}`, { type: "button", onclick, "aria-label": description }, ...kids);
}

const greeting = (hour) => (hour < 5 ? "Still up" : hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening");

if (typeof module !== "undefined") module.exports = { Colour, Look, ACCENTS, normalizeCustomTheme };
