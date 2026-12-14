// Bake the preview in the Android renderer's VIT3 coordinates. All non-OSM
// facade details are visual estimates, kept separate from surveyed map data.
import fs from 'node:fs'
import earcut from 'earcut'
const dir='../android/app/src/main/assets/campus-chennai/'
import {update} from './chennai-v3.js'
const src='public/maps/chennai/native/2/'
fs.mkdirSync(dir,{recursive:true})
const read=file=>JSON.parse(fs.readFileSync(src+file))
const campus=read('campus.json'), geo=read('geo.json')
const [lon,lat]=campus.meta.center
const project=([x,y])=>[(x-lon)*111320*Math.cos(lat*Math.PI/180),(y-lat)*110574]
update(campus,geo)
fs.writeFileSync(dir+'campus.json',JSON.stringify(campus))
fs.writeFileSync(dir+'geo.json',JSON.stringify(geo))
fs.writeFileSync(dir+'NOTICE.txt',campus.meta.attribution+'\n'+campus.meta.reference+'\nCampus preview, 14 December 2026. Footprints from OSM way 336095563 and surrounding features. Model heights and architectural details are estimates. No routing or indoor survey.\n')
const buildings=geo.buildings.features
const head=Buffer.alloc(8+buildings.length*56)
head.write('VIT3');head.writeUInt32LE(buildings.length,4)
let first=0
const parts=[head]
for(const [id,f] of buildings.entries()){
 const {name,cat,levels}=f.properties
 const poly=f.geometry.coordinates[0].slice(0,-1).map(project)
 const X=poly.map(p=>p[0]),Y=poly.map(p=>p[1])
 const x0=(Math.min(...X)+Math.max(...X))/2, y0=(Math.min(...Y)+Math.max(...Y))/2
 const w=Math.max(...X)-x0+4,d=Math.max(...Y)-y0+4
 const floors=levels||({hostel:6,academic:4,admin:3}[cat]||1),h=floors*3.3
 const area=poly.reduce((v,[x,y],i)=>{let [a,b]=poly[(i+1)%poly.length];return v+x*b-y*a},0)
 const sections=[[],[],[],[]]
 const add=(level,col,glaze,...points)=>{for(const xyz of points)sections[level].push([xyz,col,glaze])}
 const roof=earcut(poly.flat())
 for(const i of roof)add(0,0xe0d9cb,false,[...poly[i],h])
 const ab=name.match(/Academic Block (\d)/)?.[1], hostel=cat==='hostel', admin=cat==='admin'
 for(const [i,[x,y]] of poly.entries()){
  const [a,b]=poly[(i+1)%poly.length],len=Math.hypot(a-x,b-y)
  if(len<.1)continue
  const nx=Math.sign(area)*(b-y)/len,ny=Math.sign(area)*(x-a)/len
  const lum=.83+.13*nx+.06*ny
  function panel(l,c,s,t,lo,hi,distance=0,glass=false){
   const at=(r,z)=>[x+(a-x)*r/len+nx*distance,y+(b-y)*r/len+ny*distance,z]
   const color=[16,8,0].reduce((v,k)=>v+(Math.min(255,Math.round(((c>>k)&255)*lum))<<k),0)
   add(l,color,glass,at(s,lo),at(t,lo),at(t,hi),at(s,lo),at(t,hi),at(s,hi))
  }
  panel(0,hostel?0xf2dacf:0xf7efe1,0,len,0,h)
  panel(1,0xd4c5af,0,len,h-.25,h+.45,.035)
  panel(1,0x9e9182,0,len,0,.45,.035)
  if(len<3)continue
  const bays=Math.max(1,Math.round(len/(hostel?3.1:3.9))),step=len/bays
  if(ab==='2'||ab==='3')panel(1,0xb96750,0,len,ab==='2'?9.8:3.2,ab==='2'?16.5:h-2,.055)
  if(admin)panel(1,0xba6049,0,len*.26,0,h,.055)
  if(hostel)for(let j=0;j<bays;j+=5)panel(1,0xc27561,j*step,Math.min(len,(j+2)*step),0,h,.055)
  for(let j=0;j<bays;j++){
   const left=j*step
   if((ab==='2'||ab==='3'||admin)&&bays>=6&&(j===1||j===Math.floor(bays/2))){
    panel(1,0x376c89,left,left+step,0,h,.13,true)
    for(let k=1;k<floors;k++)panel(3,0x203f56,left,left+step,k*3.3,k*3.3+.1,.17)
    continue
   }
   if(ab==='1'&&bays>=4){
    panel(1,0x75695e,left,left+step,0,3.4,.08)
    panel(2,0xf8ead9,left,left+.48,0,3.5,.31)
   }
   for(let k=ab==='1'&&bays>=4?1:0;k<floors;k++){
    const lo=k*3.3+.92,hi=lo+(hostel?1.34:1.67),mid=left+step/2,bw=step*(admin?.44:hostel?.22:.31)
    panel(2,0x386076,mid-bw,mid+bw,lo,hi,.125,true)
    panel(3,0xe8dfd4,mid-.04,mid+.04,lo,hi,.155)
    panel(3,0xf7edda,mid-bw-.08,mid+bw+.08,lo-.10,lo,.155)
   }
  }
 }
 const vertices=sections.flat(),data=Buffer.alloc(vertices.length*10)
 for(const [j,[[x,y,z],c,glass]] of vertices.entries()){
  const v=j*10
  data.writeInt16LE(Math.round((x-x0)*160/1.00001),v)
  data.writeInt16LE(Math.round((y-y0)*160/.99348),v+2)
  data.writeInt16LE(Math.round(z*160),v+4)
  data.writeUIntBE(c,v+6,3);data[v+9]=glass?255:0
 }
 const k=8+56*id,n=sections.map(s=>s.length)
 ;[id,first,vertices.length,n[0]].forEach((v,i)=>head.writeUInt32LE(v,k+4*i))
 ;[x0,y0,Math.hypot(w,d),h+.45].forEach((v,i)=>head.writeFloatLE(v,k+16+4*i))
 head.writeUInt32LE(n[0]+n[1]+n[2],k+32);head.writeUInt32LE(n[0]+n[1]+n[2],k+36)
 head.writeFloatLE(w,k+48);head.writeFloatLE(d,k+52)
 first+=vertices.length;parts.push(data)
}
fs.writeFileSync(dir+'structures.bin',Buffer.concat(parts))
console.log(buildings.length,'models,',first/3,'triangles')
