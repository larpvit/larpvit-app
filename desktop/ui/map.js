// The Navigation screen: the campus in 2.5D on a canvas, with the phone app's data and rules.
// Search a place or a room, tap a building or pin, and get a walking or cycling route.
"use strict";

const CampusMap = {
  maps: new Map(),
  layers: new Map(),
  load(key = App.campus) {
    const chennai = key === "chennai", dir = chennai ? "data/chennai/" : "data/";
    if (!this.maps.has(key)) {
      const read = async name => {
        const res = await fetch(dir + name + ".json");
        if (!res.ok) throw Error("Missing campus data");
        return res.json();
      };
      const data = Promise.all([read("campus"),read("geo"),chennai ? null : read("graph")])
        .then(([campus,geo,graph]) => buildCampus(campus,geo,graph))
        .catch(error => { this.maps.delete(key); throw error; });
      this.maps.set(key,data);
    }
    return this.maps.get(key);
  },
};

const norm = (s) => (s || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
const fixName = (s) => (s || "").replace(/Perl Research/g, "Pearl Research");

// Most blocks have no floor count in OSM (it says 0). Guess like vit-map does, by the name, the
// places inside and the ground covered; the phone app's Storeys does the same.
const TOWERS = /\b(SJT|Silver Jubilee|Technology Tower|TT|SMV|Visvesvaraya|GDN|Naidu|MGB|Mahatma Gandhi|CDMM)\b/i;
const HALLS = /\b[A-Z] Block\b|Hostel/i;
function guessStoreys(name, cat, inside, area) {
  const cats = new Set([cat, ...inside.map((p) => p.cat)]);
  if (TOWERS.test([name, ...inside.map((p) => p.name)].join(" "))) return 8;
  if (cats.has("hostel") || HALLS.test(name)) return area > 600 ? 10 : 6;
  if (cats.has("academic") || cats.has("lecture")) return area > 1500 ? 6 : 4;
  if (["canteen", "shop", "atm", "laundry"].some((c) => cats.has(c))) return area > 800 ? 2 : 1;
  return area > 3000 ? 4 : area > 1200 ? 3 : area > 300 ? 2 : 1;
}
function storeys(b, all) {
  if (b.props.construction) return 1;
  if (b.props.levels > 0) return b.props.levels;
  const name = b.props.name || "";
  return guessStoreys(name, b.props.cat || "", all.filter((p) => inRing(b.rings[0], p.x, p.y)), ringArea(b.rings[0]));
}

/** Everything in metres east and north of the campus centre. */
const dayKey = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

function buildCampus(campus, geo, graph) {
  const [lon0, lat0] = campus.meta.center;
  const kx = 111320 * Math.cos((lat0 * Math.PI) / 180);
  const ky = 110574;
  const X = (lon) => (lon - lon0) * kx;
  const Y = (lat) => (lat - lat0) * ky;
  const shape = (ring) => ring.map(([a, b]) => [X(a), Y(b)]);
  const polys = (layer) => (geo[layer]?.features || []).flatMap((f) => (f.geometry.type === "Polygon" ? [f.geometry.coordinates] : f.geometry.type === "MultiPolygon" ? f.geometry.coordinates : []).map((rings) => ({ rings: rings.map(shape), props: f.properties || {} })));
  const lines = (layer) => (geo[layer]?.features || []).flatMap((f) => (f.geometry.type === "LineString" ? [f.geometry.coordinates] : f.geometry.type === "MultiLineString" ? f.geometry.coordinates : []).map((l) => ({ line: shape(l), props: f.properties || {} })));

  const seen = new Set();
  const spots = [...campus.pois, ...(campus.places?.items || [])].filter((p) => p.lat != null && p.lon != null && p.name && !seen.has(p.id) && seen.add(p.id)).map((p) => ({ name: p.name, cat: p.cat, x: X(p.lon), y: Y(p.lat), unnamed: p.unnamed }));
  seen.clear();
  const pois = [...campus.pois, ...(campus.places?.items || [])].filter((p) => p.name && !p.unnamed && !seen.has(p.id) && seen.add(p.id)).map((p) => ({ ...p, name: fixName(p.name), x: X(p.lon), y: Y(p.lat), aliases: (p.aliases || []).map(fixName) }));
  const blocks = (campus.prp?.blocks || []).map((b) => ({ ...b, name: fixName(b.name), shape: shape(b.ring) }));
  const solids = [
    ...polys("buildings").filter((b) => (!b.props.construction || b.rings[0].length) && !(blocks.length && b.props.cat === "prp")).map((b) => ({ shape: b.rings[0], holes: b.rings.slice(1), name: fixName(b.props.name), cat: b.props.cat, levels: storeys(b, spots), prp: null })).map((b) => ({ ...b, height: b.levels * 3.3 })),
    ...blocks.map((b) => ({ shape: b.shape, holes: [], name: b.name, cat: "prp", height: Math.max(1, b.floors?.length || 0) * 3.3, prp: b })),
  ];
  for (const s of solids) {
    const n = s.shape.length;
    s.cx = s.shape.reduce((t, p) => t + p[0], 0) / n;
    s.cy = s.shape.reduce((t, p) => t + p[1], 0) / n;
  }
  const chennai = campus.meta.name === "VIT Chennai";
  graph ??= {lat:[],lon:[],edges:[]};
  const nodes = graph.lat.map((lat, i) => [X(graph.lon[i]), Y(lat)]);
  const adj = nodes.map(() => []);
  graph.edges.forEach((e, i) => {
    adj[e[0]].push([e[1], i]);
    adj[e[1]].push([e[0], i]);
  });
  const codes = [...new Set([...pois.flatMap((p) => [p.name, ...p.aliases]), ...Object.keys(ROOM_CODES)].map(norm).filter((c) => c.length >= 2 && c.length <= 8 && /^[A-Z]/.test(c)))].sort((a, b) => b.length - a.length);
  const green = polys("green");
  const water = polys("water");
  const roads = lines("roads"), paths = lines("paths"), walls = lines("wall"), rail = lines("rail");
  const all = solids.flatMap((s) => s.shape);
  return {
    categories: campus.categories,
    mess: campus.mess,
    toX: X,
    toY: Y,
    pois, blocks, solids, codes, nodes, adj, edges: graph.edges,
    chennai, fromX: x => lon0+x/kx, fromY: y => lat0+y/ky, green, water, boundary: polys("boundary"),
    roads, paths, walls, rail,
    bounds: { minX: Math.min(...all.map((p) => p[0])), maxX: Math.max(...all.map((p) => p[0])), minY: Math.min(...all.map((p) => p[1])), maxY: Math.max(...all.map((p) => p[1])) },
  };
}

// ---- rooms -------------------------------------------------------------------------------------------

const ROOM_CODES = { MB: "Main Building", MGR: "MGB", MGB: "MGB", CDMR: "CDMM", GDN: "GDN", SJT: "SJT", TT: "TT", SMV: "SMV", PRP: "PRP", LIB: "EV Periyar Library", ANNA: "Anna Auditorium" };

function roomInRange(range, room) {
  if (!range || !range.trim()) return false;
  const r = room.trim().toUpperCase();
  const ground = r.startsWith("G");
  const n = Number(r.replace(/^G/, ""));
  if (!Number.isInteger(n) || /^g/i.test(range.trim()) !== ground) return false;
  const nums = (range.match(/\d+/g) || []).map(Number);
  return nums.length === 0 ? false : nums.length === 1 ? nums[0] === n : n >= nums[0] && n <= nums[1];
}

function floorOf(room) {
  const r = room.trim().toUpperCase();
  if (r.startsWith("G")) return "Ground floor";
  const digits = (/^\d+/.exec(r) || [""])[0];
  const f = digits.length === 3 ? +digits[0] : digits.length === 4 ? +digits.slice(0, 2) : null;
  if (f == null) return null;
  return f === 0 ? "Ground floor" : f === 1 ? "1st floor" : f === 2 ? "2nd floor" : f === 3 ? "3rd floor" : `${f}th floor`;
}

function findPoi(map, name) {
  const n = norm(name);
  const hits = map.pois.filter((p) => norm(p.name) === n || p.aliases.some((a) => norm(a) === n));
  const rank = ["academic", "prp", "lecture", "admin"];
  const place = (p) => (rank.indexOf(p.cat) < 0 ? rank.length : rank.indexOf(p.cat));
  return [...hits].sort((a, b) => place(a) - place(b))[0] || (n.length >= 3 ? map.pois.find((p) => norm(p.name).startsWith(n)) : null) || null;
}

/** A venue like "PRP 327" or "SJT-401": the place, room and floor, as the phone resolves them. */
function resolveVenue(map, venue) {
  const compact = norm(venue);
  if (!compact) return null;
  const code = map.codes.find((c) => compact.startsWith(c) && (compact.length === c.length || /[0-9G]/.test(compact[c.length])));
  if (!code) return null;
  const room = (/^(G?\d+)/.exec(compact.slice(code.length)) || [""])[0];
  const target = map.chennai ? code : ROOM_CODES[code] || code;
  if (target === "PRP" && room) {
    for (const b of map.blocks) {
      const floor = (b.floors || []).find((f) => roomInRange(f.rooms, room));
      if (floor) {
        const n = b.shape.length;
        return { x: b.shape.reduce((t, p) => t + p[0], 0) / n, y: b.shape.reduce((t, p) => t + p[1], 0) / n, title: `${b.name} · room ${room}`, building: b.name, room, floor: floor.label, block: b, poi: map.pois.find((p) => p.cat === "prp" && (p.letter || "").toUpperCase() === (b.letter || "").toUpperCase()) || null };
      }
    }
  }
  const poi = findPoi(map, target);
  if (!poi) return null;
  return { x: poi.x, y: poi.y, title: room ? `${poi.name} ${room}` : poi.name, building: poi.name, room, floor: room ? floorOf(room) : null, poi, block: null };
}

function searchPlaces(map, q) {
  const needle = norm(q);
  if (needle.length < 2) return [];
  const out = [];
  const venue = /\d/.test(q) ? resolveVenue(map, q) : null;
  if (venue) out.push({ ...venue, score: -1, note: venue.floor || "" });
  for (const p of map.pois) {
    const names = [p.name, ...p.aliases].map(norm);
    const score = names.some((n) => n === needle) ? 0 : names.some((n) => n.startsWith(needle)) ? 1 : names.some((n) => n.includes(needle)) ? 2 : -9;
    if (score >= 0 && venue?.title !== p.name) out.push({ x: p.x, y: p.y, title: p.name, poi: p, block: null, score, note: map.categories[p.cat]?.label || "" });
  }
  for (const s of map.solids) {
    if (s.name && norm(s.name).includes(needle) && !out.some((o) => norm(o.title) === norm(s.name))) out.push({ x: s.cx, y: s.cy, title: s.name, solid: s, block: s.prp, score: 3, note: "Building" });
  }
  return out.sort((a, b) => a.score - b.score || a.title.localeCompare(b.title)).slice(0, 8);
}

function inRing(ring, x, y) {
  let inside = false;
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    if (ring[i][1] > y !== ring[j][1] > y && x < ((ring[j][0] - ring[i][0]) * (y - ring[i][1])) / (ring[j][1] - ring[i][1]) + ring[i][0]) inside = !inside;
  }
  return inside;
}

const buildingAt = (map, x, y) => map.solids.filter((s) => inRing(s.shape, x, y)).sort((a, b) => ringArea(a.shape) - ringArea(b.shape))[0] || null;

function ringArea(r) {
  let s = 0;
  for (let i = 0; i < r.length; i++) {
    const j = (i + 1) % r.length;
    s += r[i][0] * r[j][1] - r[j][0] * r[i][1];
  }
  return Math.abs(s) / 2;
}

// ---- routes ------------------------------------------------------------------------------------------

function nearestNode(map, x, y) {
  let best = 0;
  let d = Infinity;
  map.nodes.forEach((n, i) => {
    if (!map.adj[i].length) return;
    const v = (n[0] - x) ** 2 + (n[1] - y) ** 2;
    if (v < d) {
      d = v;
      best = i;
    }
  });
  return best;
}

/** The quickest way along the campus network; cycling keeps off what bikes can't use. */
function findRoute(map, from, to, mode) {
  if (!map.nodes.length) return null;
  const cost = mode === "Cycle" ? 4 : 3;
  const start = nearestNode(map, from.x, from.y);
  const goal = nearestNode(map, to.x, to.y);
  const dist = new Float64Array(map.nodes.length).fill(Infinity);
  const prev = new Int32Array(map.nodes.length).fill(-1);
  const via = new Int32Array(map.nodes.length).fill(-1);
  const heap = [[0, start]];
  dist[start] = 0;
  const push = (item) => {
    heap.push(item);
    let i = heap.length - 1;
    while (i > 0) {
      const p = (i - 1) >> 1;
      if (heap[p][0] <= heap[i][0]) break;
      [heap[p], heap[i]] = [heap[i], heap[p]];
      i = p;
    }
  };
  const pop = () => {
    const top = heap[0];
    const last = heap.pop();
    if (heap.length) {
      heap[0] = last;
      let i = 0;
      for (;;) {
        const l = 2 * i + 1;
        const r = l + 1;
        let m = i;
        if (l < heap.length && heap[l][0] < heap[m][0]) m = l;
        if (r < heap.length && heap[r][0] < heap[m][0]) m = r;
        if (m === i) break;
        [heap[m], heap[i]] = [heap[i], heap[m]];
        i = m;
      }
    }
    return top;
  };
  while (heap.length) {
    const [d, n] = pop();
    if (d > dist[n]) continue;
    if (n === goal) break;
    for (const [to2, e] of map.adj[n]) {
      const c = map.edges[e][cost];
      if (c < 0) continue;
      if (d + c < dist[to2]) {
        dist[to2] = d + c;
        prev[to2] = n;
        via[to2] = e;
        push([d + c, to2]);
      }
    }
  }
  if (dist[goal] === Infinity) return null;
  const pts = [];
  let metres = 0;
  let flags = 0;
  for (let n = goal; n !== -1; n = prev[n]) {
    pts.unshift(map.nodes[n]);
    if (via[n] !== -1) {
      metres += map.edges[via[n]][2];
      flags |= map.edges[via[n]][5];
    }
  }
  const hop = (a, b) => Math.hypot(a.x - b[0], a.y - b[1]);
  const seconds = dist[goal] + (hop(from, pts[0]) + hop(to, pts.at(-1))) / (mode === "Cycle" ? 4 : 1.3);
  return { pts: [[from.x, from.y], ...pts, [to.x, to.y]], metres: Math.round(metres + hop(from, pts[0]) + hop(to, pts.at(-1))), seconds, steps: !!(flags & 1), indoor: !!(flags & 2), unpaved: !!(flags & 8) };
}

/** A route's changes of direction: kinks under 30° aren't turns, and very short legs are looked past. */
function routeTurns(pts) {
  const legs = [];
  for (let i = 1; i < pts.length; i++) {
    const m = Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]);
    if (m >= 4) legs.push({ m, bearing: Math.atan2(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]) });
    else if (legs.length) legs.at(-1).m += m;
  }
  const out = [];
  let run = 0;
  for (let i = 0; i < legs.length; i++) {
    run += legs[i].m;
    if (i + 1 === legs.length) break;
    let d = ((legs[i + 1].bearing - legs[i].bearing) * 180) / Math.PI;
    while (d > 180) d -= 360;
    while (d <= -180) d += 360;
    if (Math.abs(d) < 30) continue;
    const side = d > 0 ? "right" : "left";
    const a = Math.abs(d);
    out.push({ metres: Math.round(run), words: a <= 55 ? `Slight ${side}` : a <= 130 ? `Turn ${side}` : `Sharp ${side}` });
    run = 0;
  }
  return { turns: out, last: Math.round(run) };
}

const walkTime = (s) => (s < 90 ? `${Math.max(1, Math.round(s / 60))} min` : s < 3600 ? `${Math.round(s / 60)} min` : `${Math.floor(s / 3600)} h ${Math.round((s % 3600) / 60)} min`);
const distance = (m) => (m < 1000 ? `${m} m` : `${(m / 1000).toFixed(1)} km`);

// ---- the screen --------------------------------------------------------------------------------------

const CHIPS = [["Classes", ["academic", "lecture", "prp", "admin"]], ["Food", ["mess", "canteen", "shop", "vending"]], ["Hostels", ["hostel"]], ["Gates", ["gate", "transport", "subway"]], ["ATMs", ["atm"]], ["Print", ["print"]], ["Laundry", ["laundry"]], ["Health", ["health", "toilet"]], ["Sports", ["sports", "green"]], ["Bikes", ["cycle", "parking"]]];

function screenMap(s, args = {}) {
  const canvas = h("canvas", { tabindex: "0", "aria-label": "Campus map. Drag to move, scroll to zoom, right-drag to turn." });
  const field = h("input.field", { placeholder: App.campus === "chennai" ? "Search Chennai · AB2, library, hostel…" : "Search places, rooms (PRP 327)…", "aria-label": "Search the map", value: args.find || "" });
  const results = h("div.mapresults", { hidden: true, role: "listbox" });
  const chips = h("div.chips.mapchips");
  const buttons = h("div.mapbuttons");
  const cards = h("div.mapcards");
  const page = h("div.mappage", null, canvas, h("div.maptop", null, h("div", { style: { position: "relative" } }, field, results), chips), buttons, cards, h("div.mapcredit", null, "© OpenStreetMap contributors"));
  CampusMap.load().then((map) => mapScreen(map, s, args, { page, canvas, field, results, chips, buttons, cards }), () => cards.replaceChildren(h("div.card", null, "Couldn't open the map.")));
  return page;
}

// Draw the same packed meshes as Android into a transparent layer. The canvas
// renderer stays usable during loading and on devices without WebGL 2.
// The same four instanced meshes and lighting used by Android. Instance
// transforms are static. Upload once and let the GPU clip offscreen geometry.
async function loadScenery(gl) {
  const response = await fetch("data/scenery.bin");
  if (!response.ok) throw Error("Missing scenery");
  const values = new Float32Array(await response.arrayBuffer());
  const program = gl.createProgram();
  function attach(type, source) {
    const shader = gl.createShader(type);
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(shader));
    gl.attachShader(program, shader);
    gl.deleteShader(shader);
  }
  attach(gl.VERTEX_SHADER, `#version 300 es
layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec4 east;
layout(location=3) in vec4 north;
layout(location=4) in vec4 up;
layout(location=5) in vec3 paint;
uniform mat4 uM;
uniform float uNight;
out vec3 tint;
void main() {
    vec4 p = vec4(position, 1.0);
    gl_Position = uM * vec4(dot(east,p), dot(north,p), dot(up,p), 1.);
    // The preview uses a warm hemisphere and a sun from the southwest.
    mat3 m = transpose(mat3(east.xyz, north.xyz, up.xyz));
    vec3 n = normalize(m * (normal / vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2]))));
    float sun = max(0.,dot(n,normalize(vec3(-125.,-120.,215.))));
    vec3 ambient = mix(vec3(1.,.86,.75),vec3(1.),.5+.5*n.z);
    vec3 light = ambient * mix(2.15,.65,uNight) + sun * mix(1.7,.39,uNight);
    tint = pow(paint * light / 3.14159, vec3(.455));
}`);
  attach(gl.FRAGMENT_SHADER, `#version 300 es
precision highp float;
in vec3 tint;
out vec4 o;
void main() { o = vec4(tint, 1.); }
`);
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(program));
  let cursor = 0;
  const batches = Array.from({length: 4}, () => {
    const vertices = values[cursor++], count = values[cursor++];
    if (!(vertices >= 3 && vertices <= 1024 && vertices % 3 === 0 && Number.isInteger(count) && count > 0 && count <= 10000)) throw Error("Invalid scenery");
    const vao = gl.createVertexArray();
    gl.bindVertexArray(vao);
    function upload(size) {
      gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
      gl.bufferData(gl.ARRAY_BUFFER, values.subarray(cursor, cursor + size), gl.STATIC_DRAW);
      cursor += size;
    }
    upload(vertices * 6);
    for (let i=0; i<2; i++) {
      gl.enableVertexAttribArray(i);
      gl.vertexAttribPointer(i,3,gl.FLOAT,false,24,i*12);
    }
    upload(count * 15);
    for (let i=2; i<6; i++) {
      gl.enableVertexAttribArray(i);
      gl.vertexAttribPointer(i,i===5?3:4,gl.FLOAT,false,60,(i-2)*16);
      gl.vertexAttribDivisor(i,1);
    }
    return {vao, vertices, count};
  });
  gl.bindVertexArray(null);
  if (cursor !== values.length) throw Error("Inconsistent scenery size");
  const matrix = gl.getUniformLocation(program,"uM"), night = gl.getUniformLocation(program,"uNight");
  return (projection, dark, scale) => {
    gl.useProgram(program);
    gl.uniformMatrix4fv(matrix,false,projection);
    gl.uniform1f(night,dark ? 1 : 0);
    batches.forEach(({vao,vertices,count},i) => {
      if ((i===1 || i===2) && scale < .45) return;
      gl.bindVertexArray(vao);
      gl.drawArraysInstanced(gl.TRIANGLES,0,vertices,count);
    });
    gl.bindVertexArray(null);
  };
}

async function campusLayer(chennai) {
  const layer = document.createElement("canvas");
  const gl = layer.getContext("webgl2", { antialias: true });
  if (!gl) return null;
  const response = await fetch(chennai ? "data/chennai/structures.bin" : "data/structures.bin");
  if (!response.ok) return null;
  const buffer = await response.arrayBuffer();
  const view = new DataView(buffer);
  const n = view.getUint32(4, true);
  if (view.getUint32(0, true) !== 0x33544956 || n > 1024) return null;
  const parts = Array.from({length: n}, (_, i) => {
    const k = 8 + 56 * i;
    return { first: view.getUint32(k+4, true), count: view.getUint32(k+8, true),
      coarse: view.getUint32(k+12, true), x: view.getFloat32(k+16, true),
      y: view.getFloat32(k+20, true), height: view.getFloat32(k+28, true),
      medium: view.getUint32(k+32,true), fine: view.getUint32(k+36,true),
      ox: view.getFloat32(k+40,true), oy: view.getFloat32(k+44,true),
      hw: view.getFloat32(k+48,true), hd: view.getFloat32(k+52,true) };
  });
  const scenery = chennai ? null : await loadScenery(gl).catch(e => { console.warn(e); return null; });
  layer.className = "map-models";
  const program = gl.createProgram();
  function shader(type, text) {
    const shader = gl.createShader(type);
    gl.shaderSource(shader, text);
    gl.compileShader(shader);
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(shader));
    gl.attachShader(program, shader);
    gl.deleteShader(shader);
  }
  shader(gl.VERTEX_SHADER, `#version 300 es
precision highp float;
layout(location=0) in vec3 aPosition;
layout(location=1) in vec4 aPaint;
uniform mat4 uM;
uniform vec3 uOrigin;
uniform float uNight;
uniform vec4 uAccent;
out vec3 vPaint;
void main() {
    vec3 p = aPosition / 160.0;
    p.xy = p.xy * vec2(1.00001, 0.99348) + uOrigin.xy;
    vec3 evening = aPaint.rgb * vec3(0.34,0.31,0.28) + vec3(0.043,0.036,0.032);
    float rooms = fract(sin(dot(floor((p + vec3(1.4,1.4,0.05)) / vec3(3.8,3.8,3.65)),vec3(6.13,43.87,19.7)) + uOrigin.x) * 4375.82);
    evening = mix(evening, vec3(0.99,0.76,0.42), aPaint.a * (rooms > 0.68 ? 0.8 : 0.025));
    vPaint = mix(mix(aPaint.rgb, evening, uNight), uAccent.rgb, uOrigin.z * 0.42);
    gl_Position = uM * vec4(p,1.0);
}
`);
  shader(gl.FRAGMENT_SHADER, `#version 300 es
precision highp float;
in vec3 vPaint;
out vec4 o;
void main() { o = vec4(vPaint,1.0); }
`);
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(program));
  gl.useProgram(program);
  gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
  gl.bufferData(gl.ARRAY_BUFFER, new Uint8Array(buffer, 8 + 56*n), gl.STATIC_DRAW);
  gl.enableVertexAttribArray(0);
  gl.vertexAttribPointer(0, 3, gl.SHORT, false, 10, 0);
  gl.enableVertexAttribArray(1);
  gl.vertexAttribPointer(1, 4, gl.UNSIGNED_BYTE, true, 10, 6);
  gl.enable(gl.DEPTH_TEST);
  const loc = name => gl.getUniformLocation(program, name);
  const origin = loc("uOrigin"), night = loc("uNight"), matrix = loc("uM");
  const accentLocation = loc("uAccent");
  return (cam, width, height, dark, selected, ratio, accent) => {
    if (gl.isContextLost()) { layer.hidden = true; return null; }
    gl.useProgram(program);
    const w = Math.round(width * ratio), h = Math.round(height * ratio);
    if (layer.width !== w || layer.height !== h) { layer.width = w; layer.height = h; }
    gl.viewport(0, 0, w, h);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    const c = Math.cos(cam.rot), s = Math.sin(cam.rot), k = 1 - 0.4 * cam.tilt, z = 0.85 * cam.tilt;
    const a = cam.scale * 2 / width, b = cam.scale * 2 / height;
    const dx = -cam.x*c + cam.y*s, dy = -cam.x*s - cam.y*c;
    const projection = [
      c*a, s*k*b, s*z/4096, 0, -s*a, c*k*b, c*z/4096, 0,
      0, z*b, -k/4096, 0, dx*a, dy*k*b, dy*z/4096, 1,
    ];
    gl.uniformMatrix4fv(matrix, false, projection);
    gl.uniform1f(night, dark ? 1 : 0);
    if (dark) {
      const rgb = /^#[0-9a-f]{6}$/i.test(accent) ? accent : "#d44a3f";
      gl.uniform4f(accentLocation, ...[1, 3, 5].map(i => parseInt(rgb.slice(i, i + 2), 16) / 255), 1);
    } else gl.uniform4f(accentLocation, 0.08, 0.67, 0.71, 1);
    for (const part of parts) {
      const {x, y, ox, oy, hw, hd} = part;
      if (Math.abs((x+ox)*c-(y+oy)*s+dx) > 1/a+Math.abs(c)*hw+Math.abs(s)*hd) continue;
      const cy = ((x+ox)*s+(y+oy)*c+dy)*k;
      const limit = 1/b + (Math.abs(s)*hw+Math.abs(c)*hd)*k + 1;
      if (cy > limit || cy+z*part.height < -limit) continue;
      const active = selected?.shape && inRing(selected.shape, x, y);
      gl.uniform3f(origin, x, y, active ? 1 : 0);
      const count = active || cam.scale >= 1.9 ? part.count : cam.scale >= 1.15 ? part.fine :
        cam.scale >= 0.6 || part.coarse < 12 ? part.medium : part.coarse;
      gl.drawArrays(gl.TRIANGLES, part.first, count);
    }
    scenery?.(projection, dark, cam.scale);
    return layer;
  };
}

function mapScreen(map, s, args, ui) {
  const { canvas, field, results, chips, buttons, cards } = ui;
  const land = document.createElement("canvas");
  land.className = "map-ground";
  ui.page.prepend(land);
  canvas.className = "map-overlay";
  const base = land.getContext("2d", {alpha:false}), hud = canvas.getContext("2d");
  let ctx = base, models;
  const key = map.chennai ? "chennai" : "vellore";
  if (!CampusMap.layers.has(key)) CampusMap.layers.set(key, campusLayer(map.chennai).catch(e => { console.warn(e); return null; }));
  CampusMap.layer = CampusMap.layers.get(key);
  CampusMap.layer.then(layer => { models = layer; request(); });
  const roadGroups = [[map.roads.filter(r => r.props.hw === 'service'), 3.8], [map.roads.filter(r => r.props.hw !== 'service'), 5.6]];
  const namedBuildings = map.solids.filter((b) => b.name).sort((a, b) => ringArea(b.shape) - ringArea(a.shape));
  let w = 1;
  let h_ = 1;
  const cam = { x: 0, y: 0, scale: 0.4, rot: 0, tilt: localStore.get("mapFlat", "0") === "1" ? 0 : 1 };
  CampusMap.cam = cam;
  let chip = null;
  let flat = cam.tilt === 0;
  let me = null;
  let meNote = "";
  let picked = null;
  let route = null;
  let routing = null;
  let mode = "Walk";
  let flight = null;
  let dirty = true;

  const palette = () => {
    const css = getComputedStyle(document.documentElement);
    const v = (n) => css.getPropertyValue(n).trim();
    const night = document.documentElement.dataset.theme === "dark";
    const c = (n, d) => (night ? n : d);
    return {
      night, screens: document.documentElement.dataset.contrast !== "1",
      paper: v("--paper"), ink: v("--ink"), rule: v("--rule"), muted: v("--muted"), accent: v("--accent"), second: v("--second"), on: v("--on"),
      outside: c("#0A0A0B", "#DCD3C1"), land: c("#191817", "#EFE8DA"), grass: c("#293329", "#D3D9B4"), wood: c("#20291E", "#BCC89B"),
      water: c("#24484A", "#86A9AE"), shore: c("#45706B", "#5E8890"), road: c("#484440", "#FBF7EE"), casing: c("#100F0F", "#C9BFA9"),
      footway: c("#6B5547", "#B98670"), railInk: c("#514B47", "#8C8A82"), roof: c("#342F2B", "#E6E2DA"), roofClass: c("#403A34", "#DCD7CD"), paint: c("#3A352C", "#DCCDB0"),
      wallLit: c("#443F3B", "#E6E0D3"), wallShade: c("#242120", "#B9B2A3"), windowInk: c("#F0C674", "#57554F"), edge: c("#59534E", "#8F8A7E"),
      crown: c("#2A4628", "#557A40"), crownLit: c("#3B5F35", "#729A56"), shadow: c("rgba(0,0,0,.5)", "rgba(47,53,40,.2)"),
      hostel: v("--hostel"), food: v("--food"),
    };
  };
  // A halftone screen as a pattern, made once a colour.
  const screens = new Map();
  const dots = (color, cell = 5, r = 0.9) => {
    const k = `${color}|${cell}`;
    if (!screens.has(k)) {
      const t = document.createElement("canvas");
      t.width = t.height = cell * 2;
      const x = t.getContext("2d");
      x.fillStyle = color;
      for (const [a, b] of [[0.5, 0.5], [1.5, 1.5]]) { x.beginPath(); x.arc(a * cell, b * cell, r, 0, 7); x.fill(); }
      screens.set(k, ctx.createPattern(t, "repeat"));
    }
    return screens.get(k);
  };
  const mix = (a, b, t) => {
    const p = (hx) => [1, 3, 5].map((i) => parseInt(hx.slice(i, i + 2), 16));
    if (!/^#[0-9a-f]{6}$/i.test(a) || !/^#[0-9a-f]{6}$/i.test(b)) return a;
    const [x, y] = [p(a), p(b)];
    return `rgb(${x.map((v, i) => Math.round(v + (y[i] - v) * t)).join(",")})`;
  };

  const squash = () => 1 - 0.4 * cam.tilt;
  const lift = () => 0.85 * cam.tilt;
  const px = (x, y) => {
    const dx = x - cam.x;
    const dy = y - cam.y;
    return w / 2 + (dx * Math.cos(cam.rot) - dy * Math.sin(cam.rot)) * cam.scale;
  };
  const py = (x, y, z = 0) => {
    const dx = x - cam.x;
    const dy = y - cam.y;
    return h_ / 2 - ((dx * Math.sin(cam.rot) + dy * Math.cos(cam.rot)) * squash() + z * lift()) * cam.scale;
  };
  const ground = (sx, sy) => {
    const rx = (sx - w / 2) / cam.scale;
    const ry = (h_ / 2 - sy) / (cam.scale * squash());
    return [cam.x + rx * Math.cos(cam.rot) + ry * Math.sin(cam.rot), cam.y - rx * Math.sin(cam.rot) + ry * Math.cos(cam.rot)];
  };
  const fitScale = () => Math.min((w - 78) / (map.bounds.maxX - map.bounds.minX),
    (h_ - 132) / ((map.bounds.maxY - map.bounds.minY) * squash() + 60 * cam.tilt)) * .95;
  const fitY = () => (map.bounds.minY + map.bounds.maxY) / 2 + (34 / fitScale() + 26 * cam.tilt) / squash();
  const clampScale = (v) => Math.min(9, Math.max(fitScale() * 0.6, v));
  const clampPan = () => {
    cam.x = Math.min(map.bounds.maxX + 150, Math.max(map.bounds.minX - 150, cam.x));
    cam.y = Math.min(map.bounds.maxY + 150, Math.max(map.bounds.minY - 150, cam.y));
  };
  const request = () => {
    if (!dirty) {
      dirty = true;
      requestAnimationFrame(frame);
    }
  };

  const fly = (to) => {
    const from = { ...cam };
    const start = performance.now();
    flight = (now) => {
      const t = Math.min(1, (now - start) / 380);
      const e = 1 - (1 - t) ** 3;
      for (const k of Object.keys(to)) cam[k] = from[k] + (to[k] - from[k]) * e;
      if (t >= 1) flight = null;
    };
    request();
  };

  const path = (ring, z = 0) => {
    ring.forEach((p, i) => (i ? ctx.lineTo(px(p[0], p[1]), py(p[0], p[1], z)) : ctx.moveTo(px(p[0], p[1]), py(p[0], p[1], z))));
  };

  function frame(now) {
    dirty = false;
    if (!canvas.isConnected) return;
    if (flight) flight(now);
    if (inertia) stepInertia();
    ctx = base;
    const c = palette();
    const ratio = Math.min(2, devicePixelRatio || 1);
    ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
    ctx.fillStyle = c.outside;
    ctx.fillRect(0, 0, w, h_);
    ctx.lineJoin = "round";
    ctx.lineCap = "round";
    const fill = (list, color) => {
      ctx.fillStyle = color;
      ctx.beginPath();
      for (const a of list) a.rings.forEach((r) => { path(r); ctx.closePath(); });
      ctx.fill("evenodd");
    };
    fill(map.boundary, c.land);
    fill(map.green.filter((g) => !/wood|scrub|forest/.test(g.props.kind || "")), c.grass);
    fill(map.green.filter((g) => /wood|scrub|forest/.test(g.props.kind || "")), c.wood);
    // Water: the fill, a screen of dots, ripples across it, a firm shore.
    fill(map.water, c.water);
    if (c.screens && map.water.length) {
      ctx.save();
      ctx.beginPath();
      for (const a of map.water) a.rings.forEach((r) => { path(r); ctx.closePath(); });
      ctx.clip("evenodd");
      ctx.globalAlpha = c.night ? 0.22 : 0.16;
      ctx.fillStyle = dots(c.shore, 5, 1);
      ctx.fillRect(0, 0, w, h_);
      ctx.globalAlpha = 0.55;
      ctx.strokeStyle = c.shore;
      ctx.lineWidth = 1;
      ctx.setLineDash([10, 14]);
      for (const a of map.water) {
        const ys = a.rings[0].map((p) => p[1]);
        const xs = a.rings[0].map((p) => p[0]);
        for (let y = Math.min(...ys) + 6; y < Math.max(...ys); y += 9) {
          ctx.beginPath();
          ctx.moveTo(px(Math.min(...xs) - 20, y), py(Math.min(...xs) - 20, y));
          ctx.lineTo(px(Math.max(...xs) + 20, y), py(Math.max(...xs) + 20, y));
          ctx.stroke();
        }
      }
      ctx.setLineDash([]);
      ctx.restore();
    }
    ctx.strokeStyle = c.shore;
    ctx.lineWidth = 1.2;
    ctx.beginPath();
    for (const a of map.water) a.rings.forEach((r) => { path(r); ctx.closePath(); });
    ctx.stroke();
    const stroke = (list, color, width, dash) => {
      ctx.strokeStyle = color;
      ctx.lineWidth = width;
      ctx.setLineDash(dash || []);
      ctx.beginPath();
      for (const a of list) path(a.line);
      ctx.stroke();
      ctx.setLineDash([]);
    };
    stroke(map.walls, c.wallShade, 1);
    stroke(map.rail, c.railInk, Math.max(2, cam.scale * 2.6));
    stroke(map.rail, c.land, Math.max(1, cam.scale * 1.2), [2, Math.max(3, cam.scale * 3)]);
    if (cam.scale > 0.55) stroke(map.paths, c.footway, Math.max(0.8, cam.scale * 1.1), [Math.max(2, cam.scale * 2), Math.max(3, cam.scale * 3)]);
    for (const border of [true, false]) {
      for (const [roads, metres] of roadGroups) {
        stroke(roads, border ? c.casing : c.road, Math.max(1.6, cam.scale * metres) + (border ? 0.9 : 0));
      }
    }
    ctx.strokeStyle = c.edge;
    ctx.lineWidth = 1.2;
    ctx.beginPath();
    for (const b of map.boundary) { path(b.rings[0]); ctx.closePath(); }
    ctx.stroke();
    ctx.setLineDash([]);

    if (route) {
      ctx.strokeStyle = c.casing;
      ctx.lineWidth = Math.max(6, cam.scale * 6);
      ctx.beginPath();
      path(route.pts);
      ctx.stroke();
      ctx.strokeStyle = c.accent;
      ctx.lineWidth = Math.max(3.4, cam.scale * 3.6);
      ctx.stroke();
    }

    const raised = cam.tilt > 0.02;
    const onScreen = (b) => {
      const x = px(b.cx, b.cy);
      const y = py(b.cx, b.cy);
      const r = 260 * cam.scale;
      return x > -r && x < w + r && y > -r && y < h_ + r;
    };
    // Shadows on the ground, to the north east, before anything stands up.
    if (raised) {
      ctx.fillStyle = c.shadow;
      ctx.beginPath();
      for (const b of map.solids) {
        if (!onScreen(b)) continue;
        const k = b.height * 0.55 * cam.tilt;
        b.shape.forEach((p, i) => (i ? ctx.lineTo(px(p[0] + k, p[1] + k * 0.6), py(p[0] + k, p[1] + k * 0.6)) : ctx.moveTo(px(p[0] + k, p[1] + k * 0.6), py(p[0] + k, p[1] + k * 0.6))));
        ctx.closePath();
      }
      ctx.fill();
    }

    // Use depth sorting only for the Canvas fallback.
    const depth = (x, y) => x * Math.sin(cam.rot) + y * Math.cos(cam.rot);
    const layer = models?.(cam, w, h_, c.night, picked?.solid || picked?.block, Math.min(2, ratio), c.accent);
    const things = [];
    if (!layer) for (const b of map.solids) if (onScreen(b)) things.push([depth(b.cx, b.cy), b]);
    things.sort((a, b) => b[0] - a[0]);
    const windowsOn = raised && cam.scale > (c.night ? 0.45 : 0.8);
    for (const [, b] of things) {
      const selected = picked && (picked.solid === b || (picked.block && b.prp === picked.block));
      const hall = b.cat === "hostel" ? c.paint : null;
      if (raised) {
        const n = b.shape.length;
        // Which way the ring turns on screen, so each wall knows which side is out.
        let turn = 0;
        for (let i = 0; i < n; i++) {
          const p = b.shape[i], q = b.shape[(i + 1) % n];
          turn += px(p[0], p[1]) * py(q[0], q[1]) - px(q[0], q[1]) * py(p[0], p[1]);
        }
        for (let i = 0; i < n; i++) {
          const p = b.shape[i];
          const q = b.shape[(i + 1) % n];
          const ax = px(p[0], p[1]), ay = py(p[0], p[1]), bx = px(q[0], q[1]), by = py(q[0], q[1]);
          const len = Math.hypot(bx - ax, by - ay) || 1;
          // Outward normal on screen; a wall facing away from you is hidden behind the roof.
          const nx = (turn > 0 ? 1 : -1) * (by - ay) / len;
          const ny = (turn > 0 ? -1 : 1) * (bx - ax) / len;
          if (ny < -0.05) continue;
          const lit = Math.max(0, Math.min(1, 0.55 - 0.45 * nx + 0.1 * ny));
          let wall = mix(c.wallShade, c.wallLit, lit);
          if (hall) wall = mix(wall, hall, 0.18);
          ctx.fillStyle = selected ? mix(c.accent, "#000000", 0.35) : wall;
          ctx.beginPath();
          ctx.moveTo(ax, ay);
          ctx.lineTo(bx, by);
          ctx.lineTo(bx, py(q[0], q[1], b.height));
          ctx.lineTo(ax, py(p[0], p[1], b.height));
          ctx.closePath();
          ctx.fill();
          if (c.screens && lit < 0.5 && !selected) {
            ctx.globalAlpha = (0.5 - lit) * (c.night ? 0.5 : 0.9);
            ctx.fillStyle = dots(c.night ? "#000000" : "#4A453B", 4, 0.8);
            ctx.fill();
            ctx.globalAlpha = 1;
          }
          ctx.strokeStyle = c.edge;
          ctx.globalAlpha = 0.45;
          ctx.lineWidth = 0.8;
          ctx.stroke();
          ctx.globalAlpha = 1;
          // Rows of windows, a storey every 3.3 m. At night only some are lit.
          if (windowsOn && !selected && len > 6) {
            ctx.strokeStyle = c.windowInk;
            ctx.globalAlpha = c.night ? 0.62 : 0.42 - 0.15 * lit;
            ctx.lineWidth = Math.max(1, cam.scale * 0.9);
            ctx.setLineDash(c.night ? [2.4, 1.6, 2.4, 4.5, 2.4, 1.6, 2.4, 7].map((x) => x * Math.max(0.8, cam.scale * 0.7)) : [3, 2.2].map((x) => x * Math.max(0.8, cam.scale * 0.7)));
            const inset = 0.12;
            for (let z = 1.9; z < b.height - 0.8; z += 3.3) {
              ctx.beginPath();
              ctx.moveTo(ax + (bx - ax) * inset, py(p[0], p[1], z) + (by - ay) * inset);
              ctx.lineTo(bx - (bx - ax) * inset, py(q[0], q[1], z) - (by - ay) * inset);
              ctx.stroke();
            }
            ctx.setLineDash([]);
            ctx.globalAlpha = 1;
          }
        }
      }
      const roof = selected ? c.accent : b.cat === "academic" || b.cat === "prp" ? c.roofClass : hall ? mix(c.roof, hall, 0.35) : c.roof;
      ctx.fillStyle = roof;
      ctx.strokeStyle = selected ? c.ink : c.edge;
      ctx.lineWidth = selected ? 2 : 1;
      ctx.beginPath();
      path(b.shape, raised ? b.height : 0);
      ctx.closePath();
      for (const hole of b.holes) { path(hole, raised ? b.height : 0); ctx.closePath(); }
      ctx.fill("evenodd");
      ctx.stroke();
    }
    if (layer) {
      if (layer.parentNode !== ui.page) ui.page.insertBefore(layer, canvas);
      layer.hidden = false;
    }
    ctx = hud;
    ctx.setTransform(ratio,0,0,ratio,0,0);
    ctx.clearRect(0,0,w,h_);
    ctx.lineJoin = "round";
    ctx.lineCap = "round";
    drawPins(c);
    if (me) mark([me.x, me.y], c.second, null, c);
    drawLabels(c);
    if (route) {
      mark(route.pts[0], c.ink, "A", c);
      mark(route.pts.at(-1), c.accent, "B", c);
    } else if (picked) {
      mark([picked.x, picked.y], c.accent, "", c);
    }
    if (flight || inertia) request();
  }

  function mark(p, color, letter, c) {
    const x = px(p[0], p[1]);
    const y = py(p[0], p[1]);
    ctx.fillStyle = color;
    ctx.strokeStyle = c.paper;
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.arc(x, y, 9, 0, 7);
    ctx.fill();
    ctx.stroke();
    if (letter) {
      ctx.fillStyle = color === c.ink ? c.paper : c.on;
      ctx.font = "11px 'Syne Mono', monospace";
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText(letter, x, y + 0.5);
    }
  }

  const pinsNow = () => {
    if (chip) return map.pois.filter((p) => chip.includes(p.cat));
    return [];
  };

  function drawPins(c) {
    for (const p of pinsNow()) {
      const x = px(p.x, p.y);
      const y = py(p.x, p.y);
      if (x < -10 || y < -10 || x > w + 10 || y > h_ + 10) continue;
      ctx.fillStyle = map.categories[p.cat]?.color || c.second;
      ctx.strokeStyle = c.paper;
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.arc(x, y, 6, 0, 7);
      ctx.fill();
      ctx.stroke();
    }
  }

  const labelWidths = new Map();
  function drawLabels(c) {
    ctx.font = "600 12.5px 'Segoe UI', Roboto, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.lineWidth = 3.5;
    ctx.strokeStyle = c.land;
    const taken = [];
    const put = (text, x, y) => {
      if ((y < 100 && x < 750) || (x > w - 80 && y < 330)) return;
      if (!labelWidths.has(text)) labelWidths.set(text,ctx.measureText(text).width/2+3);
      const tw = labelWidths.get(text);
      if (x < tw || x > w - tw || y < 0 || y > h_) return;
      if (taken.some((t) => Math.abs(t[0] - x) < t[2] + tw && Math.abs(t[1] - y) < 15)) return;
      taken.push([x, y, tw]);
      ctx.fillStyle = c.ink;
      ctx.strokeText(text, x, y);
      ctx.fillText(text, x, y);
    };
    if (picked) put(picked.title, px(picked.x, picked.y), py(picked.x, picked.y) - 20);
    if (chip) for (const p of pinsNow()) if (cam.scale > 0.75) put(p.name, px(p.x, p.y), py(p.x, p.y) - 13);
    if (cam.scale > 0.32) {
      const limit = Math.min(namedBuildings.length, cam.scale > 1.1 ? 150 : 40);
      for (let i = 0; i < limit; i++) {
        const b = namedBuildings[i];
        if (picked?.solid === b || picked?.title === b.name) continue;
        put(b.name, px(b.cx, b.cy), py(b.cx, b.cy, raisedHeight(b)));
      }
    }
  }
  const raisedHeight = (b) => (cam.tilt > 0.02 ? b.height : 0);

  // ---- moving around ----------------------------------------------------------------------------------

  let drag = null;
  let inertia = null;
  const stepInertia = () => {
    inertia.vx *= 0.92;
    inertia.vy *= 0.92;
    const [a, b] = ground(w / 2 - inertia.vx, h_ / 2 - inertia.vy);
    cam.x = a;
    cam.y = b;
    clampPan();
    if (Math.hypot(inertia.vx, inertia.vy) < 0.25) inertia = null;
  };
  canvas.addEventListener("contextmenu", (e) => e.preventDefault());
  canvas.addEventListener("pointerdown", (e) => {
    canvas.focus({ preventScroll: true });
    canvas.setPointerCapture(e.pointerId);
    flight = null;
    inertia = null;
    drag = { x: e.clientX, y: e.clientY, moved: 0, turn: e.button === 2 || e.shiftKey, vx: 0, vy: 0, t: performance.now() };
    results.hidden = true;
  });
  canvas.addEventListener("pointermove", (e) => {
    if (!drag) return;
    const dx = e.clientX - drag.x;
    const dy = e.clientY - drag.y;
    drag.moved += Math.abs(dx) + Math.abs(dy);
    drag.x = e.clientX;
    drag.y = e.clientY;
    if (drag.turn) {
      cam.rot += dx * 0.006;
    } else {
      const [a, b] = ground(w / 2 - dx, h_ / 2 - dy);
      cam.x = a;
      cam.y = b;
      clampPan();
      const now = performance.now();
      const dt = Math.max(1, now - drag.t);
      drag.vx = (dx / dt) * 16;
      drag.vy = (dy / dt) * 16;
      drag.t = now;
    }
    request();
  });
  const release = (e) => {
    if (!drag) return;
    const wasDrag = drag.moved > 5;
    if (wasDrag && !drag.turn && performance.now() - drag.t < 60 && Math.hypot(drag.vx, drag.vy) > 1) {
      inertia = { vx: drag.vx, vy: drag.vy };
      request();
    }
    drag = null;
    if (!wasDrag && e.type === "pointerup" && e.button === 0) tap(e);
  };
  canvas.addEventListener("pointerup", release);
  canvas.addEventListener("pointercancel", release);

  const zoomAt = (sx, sy, factor) => {
    const [a, b] = ground(sx, sy);
    cam.scale = clampScale(cam.scale * factor);
    const [c, d] = ground(sx, sy);
    cam.x += a - c;
    cam.y += b - d;
    clampPan();
    request();
  };
  const local = (e) => {
    const r = canvas.getBoundingClientRect();
    return [e.clientX - r.left, e.clientY - r.top];
  };
  canvas.addEventListener("wheel", (e) => {
    e.preventDefault();
    flight = null;
    inertia = null;
    const [sx, sy] = local(e);
    // A trackpad's two fingers move the map; a mouse wheel or a pinch zooms.
    if (!e.ctrlKey && Math.abs(e.deltaX) > 0.5 && e.deltaMode === 0) {
      const [a, b] = ground(w / 2 + e.deltaX, h_ / 2 + e.deltaY);
      cam.x = a;
      cam.y = b;
      clampPan();
      request();
      return;
    }
    zoomAt(sx, sy, Math.exp(-e.deltaY * (e.ctrlKey ? 0.012 : 0.0016)));
  }, { passive: false });
  canvas.addEventListener("dblclick", (e) => {
    const [sx, sy] = local(e);
    zoomAt(sx, sy, e.shiftKey ? 0.6 : 1.7);
  });
  canvas.addEventListener("keydown", (e) => {
    const step = 90;
    const moves = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] };
    if (moves[e.key]) {
      e.preventDefault();
      const [a, b] = ground(w / 2 + moves[e.key][0], h_ / 2 + moves[e.key][1]);
      fly({ x: a, y: b });
    } else if (e.key === "+" || e.key === "=") {
      zoomAt(w / 2, h_ / 2, 1.3);
    } else if (e.key === "-") {
      zoomAt(w / 2, h_ / 2, 0.77);
    } else if (e.key === "Escape") {
      picked = null;
      route = null;
      routing = null;
      drawCards();
      request();
    }
  });

  function fit() {
    fly({ x: (map.bounds.minX + map.bounds.maxX) / 2, y: fitY(), scale: fitScale(), rot: 0 });
  }

  function tap(e) {
    const [sx, sy] = local(e);
    let hit = null;
    let best = 14;
    for (const p of pinsNow()) {
      const d = Math.hypot(px(p.x, p.y) - sx, py(p.x, p.y) - sy);
      if (d < best) {
        best = d;
        hit = { x: p.x, y: p.y, title: p.name, poi: p, block: null };
      }
    }
    if (!hit) {
      // The roof first where it stands in front of the ground under the pointer.
      const near = [...map.solids].sort((a, b) => (b.cx * Math.sin(cam.rot) + b.cy * Math.cos(cam.rot)) - (a.cx * Math.sin(cam.rot) + a.cy * Math.cos(cam.rot))).reverse();
      for (const b of near) {
        const lifted = (raisedHeight(b) * lift() * cam.scale);
        const [gx, gy] = ground(sx, sy + lifted);
        if (inRing(b.shape, gx, gy)) {
          const poi = findPoi(map, b.name || "") || map.pois.find((p) => inRing(b.shape, p.x, p.y)) || null;
          if (!b.name && !poi) break;
          hit = { x: b.cx, y: b.cy, title: b.name || poi.name, solid: b, block: b.prp, poi };
          break;
        }
      }
    }
    if (!hit && map.chennai) {
      const [x,y] = ground(sx,sy);
      if (map.boundary.some(b => inRing(b.rings[0],x,y))) hit = {x,y,title:"Dropped pin"};
    }
    if (hit) choose(hit, false);
    else if (!routing) {
      picked = null;
      drawCards();
      request();
    }
  }

  function choose(spot, flyThere = true) {
    results.hidden = true;
    if (routing && !routing.from) {
      routing.from = spot;
      makeRoute();
      return;
    }
    route = null;
    routing = null;
    picked = spot;
    if (!spot.solid) spot.solid = buildingAt(map, spot.x, spot.y);
    if (flyThere) fly({ x: spot.x, y: spot.y, scale: Math.max(cam.scale, 1.3) });
    drawCards();
    request();
  }

  function makeRoute() {
    route = findRoute(map, routing.from, routing.to, mode);
    if (route) {
      const xs = route.pts.map((p) => p[0]);
      const ys = route.pts.map((p) => p[1]);
      const span = Math.max(Math.max(...xs) - Math.min(...xs), (Math.max(...ys) - Math.min(...ys)) * 1.1, 60);
      fly({ x: (Math.min(...xs) + Math.max(...xs)) / 2, y: (Math.min(...ys) + Math.max(...ys)) / 2, scale: clampScale(Math.min(w, h_) / (span * 1.5)), rot: 0 });
    }
    drawCards();
    request();
  }

  // ---- what's around the map --------------------------------------------------------------------------

  function drawChips() {
    chips.replaceChildren(...CHIPS.filter(([,cats]) => !map.chennai || map.pois.some(p => cats.includes(p.cat))).map(([name, cats]) => h("button.chip", { type: "button", class: chip === cats ? "on" : "", "aria-pressed": chip === cats, onclick: () => { chip = chip === cats ? null : cats; drawChips(); request(); } }, name)));
  }

  /** A computer's location is usually Wi-Fi's guess, so it says how far off it may be. */
  function findMe() {
    const say = (t) => { meNote = t; drawCards(); };
    if (!navigator.geolocation) { say("This computer can't say where it is. Search for a place instead."); return; }
    say("Finding you…");
    navigator.geolocation.getCurrentPosition((at) => {
      me = { x: map.toX(at.coords.longitude), y: map.toY(at.coords.latitude) };
      const off = Math.round(at.coords.accuracy || 0);
      say(off > 100 ? `That's a rough guess, within about ${off} m. Computers have no GPS.` : "");
      fly({ x: me.x, y: me.y, scale: Math.max(cam.scale, 1.2) });
      request();
    }, () => say("This computer won't say where it is. Turn on location in its settings, or search for a place instead."), { enableHighAccuracy: true, timeout: 12000 });
  }

  function drawButtons() {
    const round = (text, title, onclick) => h("button.mapbtn", { type: "button", title, "aria-label": title, onclick }, text);
    const needle = round("N", "North up", () => fly({ rot: 0 }));
    buttons.replaceChildren(
      round("+", "Zoom in", () => zoomAt(w / 2, h_ / 2, 1.4)),
      round("−", "Zoom out", () => zoomAt(w / 2, h_ / 2, 0.71)),
      needle,
      round(flat ? "3D" : "2D", flat ? "Show in 2.5D" : "Show flat", () => {
        flat = !flat;
        localStore.set("mapFlat", flat ? "1" : "0");
        fly({ tilt: flat ? 0 : 1 });
        drawButtons();
      }),
      round("⛶", "Fit the whole campus", fit),
      round("◎", "Find me", findMe),
    );
  }

  const classCard = () => {
    if (!s) return null;
    const now = new Date();
    const week = weekOf(s, App.slots);
    const plan = planFor(week, now, calendarOf(s.calendar));
    const slot = plan.now || plan.next;
    if (!slot?.course.venue) return null;
    const spot = resolveVenue(map, slot.course.venue);
    if (!spot) return null;
    const when = plan.now ? "Now" : plan.inDays === 0 ? `Next · ${Dates.clock(slot.meeting.start)}` : `${plan.inDays === 1 ? "Tomorrow" : Dates.dayName(Dates.weekday(plan.nextDate))} · ${Dates.clock(slot.meeting.start)}`;
    return h("div.card", null, h("div.row", null, h("div.grow", null, label(when), h("div.strong.clip", null, slot.course.courseName), small([spot.title, spot.floor].filter(Boolean).join(" · "))), button("Show", () => choose(spot), "solid")));
  };

  function drawCards() {
    cards.replaceChildren(...[meNote ? h("div.card", null, small(meNote)) : null, routeCard(), !routing && picked ? placeCard(picked) : null, !routing && !picked ? classCard() : null, map.chennai && !picked ? h("div.card", null, label("Chennai preview"), small("Directions are being checked. Select a building or a point to report a correction.")) : null].filter(Boolean));
  }

  function placeCard(p) {
    const poi = p.poi;
    const block = p.block;
    const floors = block?.floors || poi?.floors || [];
    const room = p.room;
    const shell = p.block || p.solid;
    const inside = shell ? map.pois.filter((q) => !q.unnamed && q.id !== poi?.id && inRing(shell.shape, q.x, q.y)) : [];
    return h("div.card.placecard", null,
      h("div.row", null, h("div.grow", null, h("div.strong", null, p.title), small([p.floor, map.categories[poi?.cat || p.solid?.cat]?.label].filter(Boolean).join(" · "))), button("Close", () => { picked = null; drawCards(); request(); })),
      poi?.desc && !/OSM|OpenStreetMap/.test(poi.desc) ? small(poi.desc) : null,
      poi?.hours ? small(`Open ${poi.hours}`) : null,
      poi?.id === "n14023756609" || p.title === "Just Bake" ? button("View menu", () => {
        const dialog = document.createElement("dialog");
        dialog.setAttribute("aria-label", "Just Bake menu");
        dialog.style.cssText = "padding:10px;border:0;border-radius:14px;width:min(640px,90vw);background:Canvas;color:CanvasText";
        const frame = document.createElement("iframe");
        frame.setAttribute("sandbox", "");
        frame.title = "Just Bake menu";
        frame.src = "data/just-bake/index.html";
        frame.style.cssText = "display:block;border:0;width:100%;height:78vh;margin-top:8px";
        dialog.append(button("Close menu", () => dialog.close()), frame);
        dialog.onclose = () => dialog.remove();
        document.body.append(dialog);
        dialog.showModal();
      }) : null,
      inside.length ? [h("div.label", { style: { marginTop: "8px" } }, p.block ? "Inside" : "Also in this building"), inside.slice(0, 10).map((q) => h("button.linkrow", { type: "button", onclick: () => choose({ x: q.x, y: q.y, title: q.name, poi: q, block: null }) }, h("div.row", null, h("span.small.strong.grow", null, q.name), q.cat !== poi?.cat ? small(map.categories[q.cat]?.label || "") : null))), inside.length > 10 ? small(`+ ${inside.length - 10} more`) : null] : null,
      floors.length ? [h("div.label", { style: { marginTop: "6px" } }, "Floors"), h("div.chips", null, floors.map((f) => h("span.badge", { class: p.floor === f.label ? "on" : "" }, `${/^ground/i.test(f.label) ? "G" : parseInt(f.label, 10) || f.level} · ${f.rooms || "–"}`)))] : null,
      h("div.row", { style: { marginTop: "9px" } }, map.chennai ? button("Report correction ↗", () => {
        const point = p.poi || p;
        const pin = map.fromY(point.y).toFixed(6) + "," + map.fromX(point.x).toFixed(6);
        api("open_link", {url:"https://larpvit-map.sirmedrid.workers.dev/#pin="+pin+"&v=3"});
      }, "solid") : button("Route here", () => { routing = { to: p, from: null }; route = null; drawCards(); }, "solid")));
  }

  function routeCard() {
    if (!routing) return null;
    const close = button("End", () => { routing = null; route = null; drawCards(); request(); });
    if (!routing.from) {
      const starts = [["Gate 1", findPoi(map, "Gate 1")], ["Main Building", findPoi(map, "Main Building")]].filter((x) => x[1]);
      return h("div.card.classes", null,
        h("div.row", null, h("div.grow", null, label("Route to"), h("div.strong", null, routing.to.title)), close),
        small("Where are you starting? Click a place on the map or search for one."),
        h("div.chips", { style: { marginTop: "6px" } }, starts.map(([t, p]) => h("button.chip", { type: "button", onclick: () => choose({ x: p.x, y: p.y, title: p.name, poi: p }) }, t))));
    }
    const modes = h("div.chips", null, ["Walk", "Cycle"].map((m) => h("button.chip", { type: "button", class: m === mode ? "on" : "", onclick: () => { mode = m; makeRoute(); } }, m)));
    if (!route) return h("div.card.classes", null, h("div.row", null, h("div.grow.strong", null, "No route found"), close), modes, small("Try the other way of getting there."));
    const notes = [route.steps && "has steps", route.indoor && "goes indoors", route.unpaved && "unpaved shortcut"].filter(Boolean).join(", ");
    const { turns, last } = routeTurns(route.pts);
    return h("div.card.classes.routecard", null,
      h("div.row", null, h("div.grow", null, label(`${routing.from.title} to ${routing.to.title}`), h("div.big", null, walkTime(route.seconds)), small(`${distance(route.metres)}${notes ? ` · ${notes}` : ""}`)), close),
      modes,
      h("hr.hair"),
      h("div.routesteps", null, turns.map((t) => h("div.row", null, h("span.grow.strong", null, t.words), h("span.small", null, `in ${distance(t.metres)}`))), h("div.row", null, h("span.grow.strong", null, routing.to.floor ? `Arrive, ${routing.to.floor}` : "Arrive"), h("span.small", null, `in ${distance(last)}`))));
  }

  let timer;
  const runSearch = () => {
    const found = searchPlaces(map, field.value);
    results.replaceChildren(...found.map((f) => h("button.mapresult", { type: "button", role: "option", onclick: () => { field.value = f.title; choose(f); } }, h("span.strong", null, f.title), f.note ? h("span.small", null, f.note) : null)));
    results.hidden = !found.length;
    if (field.value.trim().length >= 2 && !found.length) {
      results.replaceChildren(h("div.empty", { style: { padding: "6px 10px" } }, `Nothing called "${field.value}" on the map.`));
      results.hidden = false;
    }
  };
  field.addEventListener("input", () => { clearTimeout(timer); timer = setTimeout(runSearch, 90); });
  field.addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      const f = searchPlaces(map, field.value)[0];
      if (f) { field.value = f.title; choose(f); }
    } else if (e.key === "Escape") {
      results.hidden = true;
    }
  });

  const sized = () => {
    const box = canvas.parentElement.getBoundingClientRect();
    if (!box.width || !box.height) return;
    const first = w === 1;
    w = box.width;
    h_ = box.height;
    const ratio = Math.min(2, devicePixelRatio || 1);
    land.width = canvas.width = Math.round(w * ratio);
    land.height = canvas.height = Math.round(h_ * ratio);
    canvas.style.width = `${w}px`;
    canvas.style.height = `${h_}px`;
    if (first) {
      cam.x = (map.bounds.minX + map.bounds.maxX) / 2;
      cam.y = fitY();
      cam.scale = fitScale();
    }
    dirty = false;
    frame(performance.now());
  };
  const watcher = new ResizeObserver(() => { if (canvas.isConnected) sized(); else watcher.disconnect(); });
  watcher.observe(canvas.parentElement);
  sized();
  drawChips();
  drawButtons();
  drawCards();
  if (args.find) {
    const spot = resolveVenue(map, args.find) || searchPlaces(map, args.find)[0];
    if (spot) choose(spot);
    else {
      field.focus();
      runSearch();
    }
  }
  document.fonts?.ready.then(request);
}

if (typeof module !== "undefined") module.exports = { buildCampus, resolveVenue, searchPlaces, findRoute, routeTurns, roomInRange, floorOf, findPoi, inRing };

/** The campus in a tile: the ground, the roads, every block standing up, your class's in the accent. */
function miniMap(canvas, venue, onSpot) {
  CampusMap.load().then((map) => {
    const rect = canvas.getBoundingClientRect();
    const dpr = devicePixelRatio || 1;
    const W = Math.max(1, rect.width), H = Math.max(1, rect.height);
    canvas.width = Math.round(W * dpr);
    canvas.height = Math.round(H * dpr);
    const x = canvas.getContext("2d");
    x.setTransform(dpr, 0, 0, dpr, 0, 0);
    const night = document.documentElement.dataset.theme === "dark";
    const css = getComputedStyle(document.documentElement);
    const accent = css.getPropertyValue("--accent").trim();
    const spot = venue ? resolveVenue(map, venue) : null;
    const target = spot ? map.solids.filter((b) => inRing(b.shape, spot.x, spot.y)).sort((a, b) => ringArea(a.shape) - ringArea(b.shape))[0] : null;
    const cx = spot ? spot.x : (map.bounds.minX + map.bounds.maxX) / 2;
    const cy = spot ? spot.y : (map.bounds.minY + map.bounds.maxY) / 2;
    const k = W / (spot ? 300 : (map.bounds.maxX - map.bounds.minX) * 0.8);
    const X = (p) => W / 2 + (p[0] - cx) * k;
    const Y = (p, z = 0) => H * 0.42 - (p[1] - cy + z) * k;
    const ring = (r, z) => r.forEach((p, i) => (i ? x.lineTo(X(p), Y(p, z)) : x.moveTo(X(p), Y(p, z))));
    x.fillStyle = night ? "#191817" : "#EFE8DA";
    x.fillRect(0, 0, W, H);
    const fill = (list, col) => { x.fillStyle = col; x.beginPath(); for (const a of list) { ring(a.rings[0]); x.closePath(); } x.fill(); };
    fill(map.green, night ? "#293329" : "#D3D9B4");
    fill(map.water, night ? "#24484A" : "#86A9AE");
    x.strokeStyle = night ? "#484440" : "#FBF7EE";
    x.lineWidth = 6 * k;
    x.lineCap = "round";
    x.beginPath();
    for (const r of map.roads) ring(r.line);
    x.stroke();
    for (const b of [...map.solids].sort((p, q) => q.cy - p.cy)) {
      const mine = b === target;
      const lift = b.height * 1.1;
      for (let i = 0; i < 6; i++) {
        x.fillStyle = mine ? accent : night ? (i === 5 ? "#2C2E33" : "#202125") : i === 5 ? "#D6CFBF" : "#B9B2A3";
        x.beginPath();
        ring(b.shape, (lift * i) / 6);
        x.closePath();
        x.fill();
        if (mine) { x.fillStyle = "rgba(0,0,0,.35)"; x.fill(); }
      }
      x.fillStyle = mine ? accent : night ? "#3A3C42" : "#F6F1E6";
      x.beginPath();
      ring(b.shape, lift);
      x.closePath();
      x.fill();
    }
    onSpot?.(spot);
  }).catch(() => {});
}
