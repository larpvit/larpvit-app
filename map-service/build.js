import fs from 'node:fs'
import earcut from 'earcut'
import {Document,NodeIO} from '@gltf-transform/core'
import {createHash} from 'node:crypto'
const read=f=>JSON.parse(fs.readFileSync(f))
const features=read('source.geojson').features
const {categories}=read('../android/app/src/main/assets/campus-map/campus.json')
const dir='public/maps/chennai/1/'
fs.mkdirSync(dir,{recursive:true})
const meta={name:'VIT Chennai',center:[80.15643,12.84303],bounds:[[80.1507,12.8385],[80.1622,12.8476]],built:'2026-12-14',attribution:'© OpenStreetMap contributors (ODbL) https://www.openstreetmap.org/copyright',routing:false}
const geo=Object.fromEntries(['boundary','buildings','roads','paths','green','water','wall','rail','prp'].map(k=>[k,{type:'FeatureCollection',features:[]}]))
const pois=[]
const doc=new Document(),buf=doc.createBuffer(),scene=doc.createScene('VIT Chennai')
doc.getRoot().getAsset().copyright=meta.attribution
const mats=new Map()
const world=([x,y])=>[(x-meta.center[0])*108560,(meta.center[1]-y)*110630]
function mesh(name,parts){
 const obj=doc.createMesh(name)
 for(const [color,xyz] of Object.entries(parts)){
   if(!xyz.length)continue
   if(!mats.has(color))mats.set(color,doc.createMaterial(color).setDoubleSided(true).setBaseColorFactor([...color.match(/../g).map(v=>(parseInt(v,16)/255)**2.2),1]))
   obj.addPrimitive(doc.createPrimitive().setMaterial(mats.get(color)).setAttribute('POSITION',doc.createAccessor().setType('VEC3').setArray(new Float32Array(xyz)).setBuffer(buf)))
 }
 scene.addChild(doc.createNode(name).setMesh(obj))
}
function quad(a,b,c,d){return [...a,...b,...c,...a,...c,...d]}
for(const f of features){
 const p=f.properties,id='w'+p.osm_way,name=p.name||'',g=f.geometry
 const cat=/hostel/i.test(name)?'hostel':/admin/i.test(name)?'admin':/academic|delta|sigma|library/i.test(name)?'academic':/health/i.test(name)?'health':/bank/i.test(name)?'atm':/gazebo|domino|tea|square/i.test(name)?'canteen':p.leisure?'sports':'shop'
 const layer=p.building?'buildings':p.highway?(p.highway==='path'?'paths':'roads'):p.natural==='water'||p.leisure==='swimming_pool'?'water':p.leisure?'green':'boundary'
 const levels=Number(p['building:levels'])||null
 geo[layer].features.push({type:'Feature',geometry:g,properties:{name,cat,levels,hw:p.highway||'',kind:p.leisure||p.natural||'',surveyId:id,construction:false}})
 if(g.type==='LineString'){
   const road=[],w=layer==='roads'?2.6:1
   const pts=g.coordinates.map(world)
   for(let i=1;i<pts.length;i++){
     const [x,z]=pts[i-1],[u,v]=pts[i],l=Math.hypot(u-x,v-z)
     if(!l)continue
     const dx=(v-z)*w/l,dz=(x-u)*w/l
     road.push(...quad([x+dx,.12,z+dz],[u+dx,.12,v+dz],[u-dx,.12,v-dz],[x-dx,.12,z-dz]))
   }
   mesh(id,{b6b7b5:road});continue
 }
 const ring=g.coordinates[0].slice(0,-1),pts=ring.map(world),b=!!p.building
 if(name&&(b||p.leisure||p.natural)){
   const [lon,lat]=[0,1].map(i=>ring.reduce((a,q)=>a+q[i],0)/ring.length)
   const ab=name.match(/Academic Block (\d)/)
   pois.push({id,name,lon,lat,cat,src:'osm',osm:'way/'+p.osm_way,aliases:ab?['AB'+ab[1],'AB-'+ab[1]]:[]})
 }
 const h=b?(levels||({academic:4,hostel:6,admin:3}[cat]||1))*3.4:layer==='boundary'?0:.07
 const parts={},add=(color,arr)=>(parts[color]??=[]).push(...arr)
 const tris=earcut(pts.flat())
 for(let i=0;i<tris.length;i+=3){
  for(const j of [i,i+2,i+1]){const [x,z]=pts[tris[j]];add(b?'ddd7cc':layer==='water'?'78c6d9':layer==='green'?'94cba5':'eef0df',[x,h,z])}
 }
 if(b)pts.forEach(([x,z],i)=>{
    const [u,v]=pts[(i+1)%pts.length],len=Math.hypot(u-x,v-z)
    if(!len)return
    function panel(a,b,lo,hi,depth,color){
      const pt=(t,y)=>[x+t*(u-x)+(v-z)*depth/len,y,z+t*(v-z)-(u-x)*depth/len]
      add(color,quad(pt(a,lo),pt(b,lo),pt(b,hi),pt(a,hi)))
    }
    panel(0,1,0,h,0,cat==='hostel'?'dbab98':'eee5d7')
    if(id==='w1331630754'&&len>60){
      // Concept facade based on VIT's rear photo. Both sides are provisional.
      for(const side of [-1,1]){
        panel(0,1,9.9,16.9,side*.06,'b96c58')
        for(const t of [.05,.49,.94])panel(t,t+.026,0,h,side*.12,'326886')
        for(let floor=0;floor<7;floor++)for(let j=0;j<28;j++){
          let t=.09+j*.03
          if(t>.46&&t<.52)continue
          panel(t,t+.018,1+floor*3.4,2.65+floor*3.4,side*.16,'395e73')
        }
      }
    }
 })
 mesh(name||id,parts)
}
for(const [file,data] of Object.entries({'campus.json':{meta,categories,pois},'geo.json':geo}))fs.writeFileSync(dir+file,JSON.stringify(data))
await new NodeIO().write(dir+'campus.glb',doc)
const files=['geo.json','campus.json','campus.glb'].map(file=>({url:'/maps/chennai/1/'+file,sha256:createHash('sha256').update(fs.readFileSync(dir+file)).digest('hex')}))
fs.writeFileSync(dir+'../manifest.json',JSON.stringify({version:'1',stage:'preview',routing:false,files}))
console.log('Built',pois.length,'places,',geo.buildings.features.length,'buildings')
