const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const read = name => fs.readFileSync(path.resolve(__dirname,"../ui",name),"utf8");

test("the campus preview switches theme inks with the ground on both campuses", () => {
  const elements = Object.fromEntries(["mode","vellore","chennai"].map(k => [k,{setAttribute(){}}]));
  const variables = new Map();
  const root = {dataset:{},style:{setProperty:(name,value)=>variables.set(name,value)}};
  const context = vm.createContext({
    document:{
      documentElement:root,
      getElementById:id=>elements[id],
      querySelector:s=>s==="main"?{replaceChildren(){}}:null,
    },
    localStorage:new Map(),
    matchMedia:()=>({matches:true}),
    screenMap:()=>({}),
  });
  context.localStorage.getItem = context.localStorage.get;
  context.localStorage.setItem = context.localStorage.set;
  const scripts = Array.from(read("map-preview.html").matchAll(/<script src="([^"]+)"/g),m=>m[1]);
  for (const file of scripts) {
    if (file === "map.js") continue; // Stub screenMap to isolate theme changes from GPU rendering.
    vm.runInContext(read(file),context,{filename:file});
  }
  for (const campus of ["vellore","chennai"]) {
    elements[campus].onclick();
    for (const theme of ["dark","light"]) {
      assert.equal(root.dataset.theme,theme);
      assert.equal(variables.get("--ink"),theme==="light"?"#141311":"#ECEAE4");
      assert.equal(variables.get("--paper"),theme==="light"?"#EFE8DA":"#111112");
      elements.mode.onclick();
    }
  }
});
