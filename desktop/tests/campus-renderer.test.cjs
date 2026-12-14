const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const {buildCampus,searchPlaces,resolveVenue,findRoute} = require("../ui/map.js");
const root = path.resolve(__dirname, "../../android/app/src/main/assets");
const asset = (campus,file) => fs.readFileSync(path.join(root,campus,file));
const json = (campus,file) => JSON.parse(asset(campus,file+".json"));
const chennai = buildCampus(json("campus-chennai","campus"),json("campus-chennai","geo"),null);
const vellore = buildCampus(...["campus","geo","graph"].map(name=>json("campus-map",name)));
test("Vellore routing and PRP remain separate from the Chennai preview",()=>{
 assert.ok(vellore.edges.length>100);
 assert.ok(resolveVenue(vellore,"PRP 327")?.block);
 assert.equal(chennai.edges.length,0);
 assert.equal(resolveVenue(chennai,"PRP 327"),null);
 assert.equal(findRoute(chennai,chennai.pois[0],chennai.pois[1],"Walk"),null);
 assert.equal(searchPlaces(chennai,"AB2").length,1);
 assert.equal(resolveVenue(chennai,"AB2-302").poi.name,"Academic Block 2");
 assert.equal(searchPlaces(chennai,"Gate 1")[0].title,"Main Gate 1");
 assert.ok(chennai.pois.every(p=>Math.abs(p.lon-chennai.fromX(p.x))<1e-7 && Math.abs(p.lat-chennai.fromY(p.y))<1e-7));
});
test("shared scenery contains four complete instance batches",()=>{
 const data=asset("campus-map","scenery.bin");
 let i=0;
 const counts=[];
 for(let k=0;k<4;k++){
  const n=data.readFloatLE(i),count=data.readFloatLE(i+4);
  assert.ok(n%3===0 && n>=3 && count>0);
  counts.push(count);
  i+=8+n*24+count*60;
 }
 assert.equal(i,data.length);
 assert.equal(counts[0],counts[1]);
 assert.equal(counts[0],counts[2]);
});
test("VIT3 Android assets align with desktop mesh offsets at all detail levels",()=>{
 for(const campus of ["campus-map","campus-chennai"]){
  const data=asset(campus,"structures.bin");
  const n=data.readUInt32LE(4);
  assert.equal(data.toString("ascii",0,4),"VIT3");
  assert.equal(n,json(campus,"geo").buildings.features.length);
  let vertices=0;
  for(let i=0;i<n;i++){
   const k=8+56*i;
   assert.equal(data.readUInt32LE(k+4),vertices);
   const levels=[12,32,36,8].map(offset=>data.readUInt32LE(k+offset));
   assert.ok(levels.every((count,index)=>count%3===0 && (!index||count>=levels[index-1])));
   vertices+=levels[3];
  }
  assert.equal(data.length,8+n*56+vertices*10);
 }
});
