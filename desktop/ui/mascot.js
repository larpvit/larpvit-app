// Your mascot: the same parts, code and drawing as the Android app (assets/mascot/parts.json,
// copied to data/mascot.json), as SVG. A code made on one draws the same face on the other.
"use strict";

const Mascot = {
  parts: null,
  ready: null,
  FIELDS: ["head", "ears", "skin", "eyes", "brows", "mouth", "cheeks", "hair", "hairColor", "hat", "hatColor", "face", "outfit", "outfitColor", "outfit2Color", "bg", "bgColor", "bg2Color", "print", "tilt", "grain"],
  DEFAULT: { head: 0, ears: 0, skin: 1, eyes: 0, brows: 2, mouth: 0, cheeks: 1, hair: 8, hairColor: 4, hat: 0, hatColor: 0, face: 0, outfit: 1, outfitColor: 0, outfit2Color: 9, bg: 1, bgColor: 3, bg2Color: 1, print: 1, tilt: 0, grain: true },
  FULL: [0, 0, 100, 100],
  BUST: [12, 6, 76, 76],
  FACE: [24, 18, 52, 52],
  TOP: [20, 40, 60, 60],

  /** Reads the parts once; every mascot drawn before then is filled in when they arrive. */
  load() {
    this.ready ||= fetch("data/mascot.json").then((r) => r.json()).then((p) => { this.parts = p; this.paintAll(); return p; }).catch(() => null);
    return this.ready;
  },

  mine() { return this.parse(localStore.get("mascot", "")); },
  setMine(m) { localStore.set("mascot", this.encode(m)); this.paintAll(); },

  encode(m) {
    return "v1:" + this.FIELDS.map((f) => (f === "tilt" ? m.tilt + 8 : f === "grain" ? (m.grain ? 1 : 0) : m[f])).join(".");
  },

  parse(code) {
    if (!code || !String(code).startsWith("v1:")) return { ...this.DEFAULT };
    const n = String(code).slice(3).split(".").map((x) => (/^-?\d+$/.test(x) ? +x : null));
    const m = { ...this.DEFAULT };
    this.FIELDS.forEach((f, i) => {
      if (n[i] == null) return;
      m[f] = f === "tilt" ? n[i] - 8 : f === "grain" ? n[i] === 1 : n[i];
    });
    return m;
  },

  /** Every index inside its list, so a code from anywhere draws. */
  fit(m) {
    const p = this.parts;
    if (!p) return m;
    const of = (v, len) => (len <= 0 || !(v >= 0 && v < len) ? 0 : v);
    const P = p.parts, c = p.colors.length;
    return {
      ...m,
      head: of(m.head, P.head.length), ears: of(m.ears, P.ears.length), skin: of(m.skin, p.skins.length), eyes: of(m.eyes, P.eyes.length),
      brows: of(m.brows, P.brows.length), mouth: of(m.mouth, P.mouth.length), cheeks: of(m.cheeks, P.cheeks.length), hair: of(m.hair, P.hair.length),
      hairColor: of(m.hairColor, c), hat: of(m.hat, P.hat.length), hatColor: of(m.hatColor, c), face: of(m.face, P.face.length),
      outfit: of(m.outfit, P.outfit.length), outfitColor: of(m.outfitColor, c), outfit2Color: of(m.outfit2Color, c), bg: of(m.bg, P.bg.length),
      bgColor: of(m.bgColor, c), bg2Color: of(m.bg2Color, c), print: of(m.print, p.prints.length), tilt: Math.max(-8, Math.min(8, m.tilt | 0)),
    };
  },

  /** A new face that still looks put together; the rarer pieces come up less often. */
  shuffle() {
    const p = this.parts, P = p.parts, c = p.colors.length;
    const pick = (n) => Math.floor(Math.random() * n);
    const sometimes = (n, chance) => (Math.random() < chance ? pick(n) : 0);
    const outfitColor = pick(c);
    let bgColor = pick(c);
    if (bgColor === outfitColor) bgColor = (bgColor + 3) % c;
    return {
      head: pick(P.head.length), ears: sometimes(P.ears.length, 0.35), skin: pick(p.skins.length), eyes: pick(P.eyes.length), brows: pick(P.brows.length),
      mouth: pick(P.mouth.length), cheeks: pick(P.cheeks.length), hair: pick(P.hair.length), hairColor: pick(c), hat: sometimes(P.hat.length, 0.4),
      hatColor: pick(c), face: sometimes(P.face.length, 0.35), outfit: pick(P.outfit.length), outfitColor, outfit2Color: pick(c), bg: pick(P.bg.length),
      bgColor, bg2Color: pick(c), print: pick(p.prints.length), tilt: pick(11) - 5, grain: Math.random() < 0.5,
    };
  },

  /** A CSS colour as #rrggbb, through the canvas, so theme variables and names all come out the same. */
  hex(css) {
    const ctx = (this._ctx ||= document.createElement("canvas").getContext("2d"));
    ctx.fillStyle = "#000";
    ctx.fillStyle = css;
    return ctx.fillStyle;
  },
  rgb(hex) { const n = parseInt(hex.slice(1), 16); return [(n >> 16) & 255, (n >> 8) & 255, n & 255]; },
  mix(hex, to, t) { const a = this.rgb(hex), b = this.rgb(to); return "#" + a.map((v, i) => Math.round(v + (b[i] - v) * t).toString(16).padStart(2, "0")).join(""); },

  /** The colours the roles take, for the theme on screen now. */
  palette(m) {
    const p = this.parts, css = getComputedStyle(document.documentElement);
    const theme = { a: css.getPropertyValue("--accent"), b: css.getPropertyValue("--second"), text: css.getPropertyValue("--ink"), raised: css.getPropertyValue("--raised") };
    const pick = (i) => { const v = p.colors[i]?.[1] || "theme:text"; return this.hex(v.startsWith("theme:") ? theme[v.slice(6)] : v); };
    const shade = (c) => this.mix(c, "#000000", 0.16);
    const skin = this.hex(p.skins[m.skin]?.[1] || "#F1D9C0");
    const [r, g, b] = this.rgb(skin).map((v) => v / 255);
    const lin = (v) => (v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4);
    const lum = 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
    const hat = pick(m.hatColor), outfit = pick(m.outfitColor);
    return {
      skin, skinShade: shade(skin), ink: lum > 0.33 ? "#1C1C1F" : "#F7F4EE", paper: "#F7F4EE", a: this.hex(theme.a), b: this.hex(theme.b),
      hair: pick(m.hairColor), hat, hatShade: shade(hat), outfit, outfitShade: shade(outfit), outfit2: pick(m.outfit2Color), bg: pick(m.bgColor), bg2: pick(m.bg2Color),
    };
  },

  /** The SVG for [m]: [view] is the part of the 100 × 100 box to show, [circle] cuts it round. */
  svg(m, { view = this.FULL, circle = false } = {}) {
    if (!this.parts) return "";
    m = this.fit(m);
    const P = this.parts.parts, pal = this.palette(m);
    const id = "m" + (Mascot._n = (Mascot._n || 0) + 1);
    const layer = (l, over, clip) => {
      if (l.dots) {
        if (over) return "";
        let out = "", row = 0;
        for (let y = 3; y < 100; y += 5.2, row++) for (let x = row % 2 ? 6 : 3; x < 100; x += 6) out += `<circle cx="${x}" cy="${y.toFixed(1)}" r=".9"/>`;
        return `<g fill="${pal[l.dots]}" fill-opacity="${l.a ?? 1}">${out}</g>`;
      }
      const a = over ? 1 : l.a ?? 1;
      const cp = clip ? ` clip-path="url(#${clip})"` : "";
      if (l.fill) return `<path d="${l.d}" fill="${over || pal[l.fill]}" fill-opacity="${a}"${cp}/>`;
      if (l.stroke) return `<path d="${l.d}" fill="none" stroke="${over || pal[l.stroke]}" stroke-opacity="${a}" stroke-width="${l.w ?? 2.2}" stroke-linecap="round" stroke-linejoin="round"${cp}/>`;
      return "";
    };
    const hair = P.hair[m.hair], outfit = P.outfit[m.outfit];
    const base = outfit?.layers.find((l) => l.base);
    let defs = base ? `<clipPath id="${id}o"><path d="${base.d}"/></clipPath>` : "";
    const figure = (over) => [
      ...(hair?.back || []).map((l) => layer(l, over)),
      ...P.ears[m.ears].layers.map((l) => layer(l, over)),
      layer({ d: "M44 58h12v16h-12Z", fill: "skinShade" }, over),
      ...(outfit?.layers || []).map((l) => layer(l, over, l.clip ? `${id}o` : null)),
      ...P.head[m.head].layers.map((l) => layer(l, over)),
      ...(over ? [] : ["cheeks", "eyes", "brows", "mouth", "face"].flatMap((k) => P[k][m[k]].layers.map((l) => layer(l, null)))),
      ...(hair?.front || []).map((l) => layer(l, over)),
      ...P.hat[m.hat].layers.map((l) => layer(l, over)),
    ].join("");
    const riso = m.print === 2 || m.print === 3, cut = m.print === 1 || m.print === 3;
    let fig = "";
    if (riso) fig += `<g transform="translate(-2.2 1.4)" opacity=".75">${figure(pal.b)}</g>`;
    if (cut) fig += `<g transform="translate(1.6 2.2)" opacity=".24">${figure("#000000")}</g>`;
    fig += figure(null);
    let grain = "";
    if (m.grain) {
      let s = 7;
      const rnd = () => { s = (s * 1103515245 + 12345) % 2147483648; return s / 2147483648; };
      for (let i = 0; i < 140; i++) grain += `<circle cx="${(rnd() * 100).toFixed(1)}" cy="${(rnd() * 100).toFixed(1)}" r="${(0.25 + rnd() * 0.35).toFixed(2)}"/>`;
      grain = `<g fill="${pal.ink}" fill-opacity=".13">${grain}</g>`;
    }
    const [vx, vy, vw, vh] = view;
    if (circle) defs += `<clipPath id="${id}c"><circle cx="${vx + vw / 2}" cy="${vy + vh / 2}" r="${vw / 2}"/></clipPath>`;
    const body = P.bg[m.bg].layers.map((l) => layer(l, null)).join("") + `<g transform="rotate(${m.tilt} 50 70)">${fig}</g>` + grain;
    return `<svg viewBox="${vx} ${vy} ${vw} ${vh}" width="100%" height="100%" aria-hidden="true"><defs>${defs}</defs>${circle ? `<g clip-path="url(#${id}c)">${body}</g>` : body}</svg>`;
  },

  /** Repaints every avatar of yours on the page, after a change or once the parts arrive. */
  paintAll() {
    document.querySelectorAll("[data-mascot-mine]").forEach((el) => { el.innerHTML = this.svg(this.mine(), { view: this.BUST, circle: true }); });
  },

  // ---- making it -------------------------------------------------------------------------------

  edit() {
    if (!this.parts) { this.load().then(() => this.parts && this.edit()); return; }
    const start = this.fit(this.mine());
    let m = { ...start }, tab = 0;
    const P = this.parts.parts;
    const preview = h("div.mascotbig");
    const body = h("div.mascotbody");
    const tabs = h("div.mascottabs", { role: "tablist" });
    const set = (next) => {
      m = next;
      this.setMine(m);
      preview.innerHTML = this.svg(m);
      preview.classList.remove("pop"); void preview.offsetWidth; preview.classList.add("pop");
      draw();
    };
    const label = (t) => h("div.label.mascotlabel", null, t);
    const options = (title, count, key, view = this.FULL, names = null) => {
      const row = h("div.mascotrow", { role: "radiogroup", "aria-label": title });
      for (let i = 0; i < count; i++) {
        const on = m[key] === i;
        const b = h("button.mascotopt" + (on ? ".on" : ""), { type: "button", role: "radio", "aria-checked": on ? "true" : "false", "aria-label": `${title} ${i + 1}${names ? ", " + names[i] : ""}`, onclick: () => set({ ...m, [key]: i }) });
        b.innerHTML = this.svg({ ...m, [key]: i }, { view });
        row.append(names ? h("div.mascotnamed", null, b, h("div.label" + (on ? ".on" : ""), null, names[i])) : b);
      }
      return [label(title), row];
    };
    const swatches = (title, colours, names, key, themed = 0) => {
      const row = h("div.mascotrow", { role: "radiogroup", "aria-label": title });
      colours.forEach((c, i) => {
        const on = m[key] === i;
        row.append(h("button.mascotswatch" + (on ? ".on" : "") + (i < themed ? ".themed" : ""), { type: "button", role: "radio", "aria-checked": on ? "true" : "false", "aria-label": names[i] + (i < themed ? ", follows your theme" : ""), title: names[i], style: `--c: ${c}`, onclick: () => set({ ...m, [key]: i }) }));
      });
      return [label(title), row];
    };
    const colours = () => {
      const css = getComputedStyle(document.documentElement);
      const theme = { a: "--accent", b: "--second", text: "--ink", raised: "--raised" };
      return this.parts.colors.map(([, v]) => (v.startsWith("theme:") ? css.getPropertyValue(theme[v.slice(6)]) : v));
    };
    const colourRow = (title, key) => swatches(title, colours(), this.parts.colors.map((c) => c[0]), key, 4);
    const draw = () => {
      tabs.replaceChildren(...["Face", "Hair", "Wear", "Back", "Print"].map((t, i) => h("button.seg" + (i === tab ? ".on" : ""), { type: "button", role: "tab", "aria-selected": i === tab ? "true" : "false", onclick: () => { tab = i; draw(); } }, t)));
      const parts = [
        () => [options("Head", P.head.length, "head", this.BUST), swatches("Skin", this.parts.skins.map((s) => s[1]), this.parts.skins.map((s) => s[0]), "skin"),
          options("Eyes", P.eyes.length, "eyes", this.FACE), options("Brows", P.brows.length, "brows", this.FACE), options("Mouth", P.mouth.length, "mouth", this.FACE),
          options("Cheeks", P.cheeks.length, "cheeks", this.FACE), options("Ears", P.ears.length, "ears"), options("Extras", P.face.length, "face", this.FACE)],
        () => [options("Hair", P.hair.length, "hair"), colourRow("Hair colour", "hairColor"), options("Hat", P.hat.length, "hat"), colourRow("Hat colour", "hatColor")],
        () => [options("Top", P.outfit.length, "outfit", this.TOP), colourRow("Colour", "outfitColor"), colourRow("Trim", "outfit2Color")],
        () => [options("Background", P.bg.length, "bg"), colourRow("Colour", "bgColor"), colourRow("Pattern", "bg2Color")],
        () => [options("Print", this.parts.prints.length, "print", this.BUST, this.parts.prints), label("Lean"),
          h("div.row", null, iconButton("minus", "Lean left", () => set({ ...m, tilt: Math.max(-8, m.tilt - 1) })),
            h("span.strong", { style: { minWidth: "96px", textAlign: "center" } }, m.tilt === 0 ? "Upright" : `${Math.abs(m.tilt)}° ${m.tilt < 0 ? "left" : "right"}`),
            iconButton("plus", "Lean right", () => set({ ...m, tilt: Math.min(8, m.tilt + 1) }))),
          toggleRow("Grain", "A speckle in the ink, like a real print.", m.grain, () => set({ ...m, grain: !m.grain }))],
      ];
      const scroll = body.scrollTop;
      body.replaceChildren(...parts[tab]().flat(Infinity));
      body.scrollTop = scroll;
    };
    const close = () => { wrap.remove(); document.removeEventListener("keydown", esc); };
    const esc = (e) => { if (e.key === "Escape") close(); };
    const wrap = h("div.palette", { onclick: (e) => { if (e.target === wrap) close(); } },
      h("div.box.mascotbox", { role: "dialog", "aria-label": "Your mascot" },
        h("div.row", null, h("div.grow.strong", { style: { fontSize: "1.15rem" } }, "Mascot"),
          iconButton("undo", "Back to how it was", () => set({ ...start })),
          iconButton("shuffle", "Shuffle", () => set(this.shuffle())),
          iconButton("close", "Close", close)),
        h("div.mascotmain", null, preview, h("div.mascotside", null, tabs, body))));
    preview.innerHTML = this.svg(m);
    document.body.append(wrap);
    document.addEventListener("keydown", esc);
    draw();
  },
};

/** You, round: your mascot, opening [onclick] when given. */
function avatar(size = 40, onclick) {
  const el = h(onclick ? "button.avatar.mascot" : "span.avatar.mascot", { type: onclick ? "button" : null, onclick, "aria-label": onclick ? "You and settings" : "Your mascot", "data-mascot-mine": "", style: { width: `${size}px`, height: `${size}px` } });
  el.innerHTML = Mascot.svg(Mascot.mine(), { view: Mascot.BUST, circle: true });
  Mascot.load();
  return el;
}
const mascotAvatar = (_, size, onclick) => avatar(size, onclick);
