// Export the same VIT3 geometry used by the app, in metres with glTF's Y-up axis.
import {Document,NodeIO} from '@gltf-transform/core'
import fs from 'node:fs'
import assert from 'node:assert/strict'

const output=process.argv[2]
assert.ok(output?.endsWith('.glb'),'Use node export-glb.js output.glb')
const dir='public/maps/chennai/native/3/'
const geo=JSON.parse(fs.readFileSync(dir+'geo.json'))
const {meta}=JSON.parse(fs.readFileSync(dir+'campus.json'))
const buildings=geo.buildings.features.map(f=>f.properties)
const io=new NodeIO()
const base=await io.read('public/maps/chennai/1/campus.glb')
const doc=new Document(),buffer=doc.createBuffer(),scene=doc.createScene('VIT Chennai · Preview')
doc.getRoot().getAsset().copyright=meta.attribution
scene.setExtras({center:meta.center,stage:'Provisional heights and facades',version:3})
const vec=array=>doc.createAccessor().setType('VEC3').setArray(array).setBuffer(buffer)
function add(name,primitive,extras={}){
 const mesh=doc.createMesh(name).addPrimitive(primitive)
 scene.addChild(doc.createNode(name).setMesh(mesh).setExtras(extras))
}
const surface=doc.createMaterial('Campus').setDoubleSided(true).setMetallicFactor(0)
const names=new Set(JSON.parse(fs.readFileSync("public/maps/chennai/1/geo.json")).buildings.features.map(p=>p.name||p.surveyId))
for(const node of base.getRoot().listNodes()){
 if(names.has(node.getName()))continue
 for(const primitive of node.getMesh().listPrimitives()){
  const coords=primitive.getAttribute('POSITION').getArray().slice()
  const rgb=primitive.getMaterial().getBaseColorFactor().slice(0,3)
  const colors=new Float32Array(coords.length)
  for(let i=0;i<coords.length;i+=3){
   coords[i]*=111320*Math.cos(meta.center[1]*Math.PI/180)/108560
   coords[i+2]*=110574/110630
   colors.set(rgb,i)
  }
  add(node.getName(),doc.createPrimitive().setAttribute('POSITION',vec(coords)).setAttribute('COLOR_0',vec(colors)).setMaterial(surface))
 }
}
const data=fs.readFileSync(dir+'structures.bin')
assert.equal(data.toString('ascii',0,4),'VIT3')
assert.equal(data.readUInt32LE(4),buildings.length)
const offset=8+56*buildings.length
let total=0
for(let i=0;i<buildings.length;i++){
 const k=8+i*56, props=buildings[data.readUInt32LE(k)]
 const start=data.readUInt32LE(k+4),count=data.readUInt32LE(k+8)
 assert.equal(start,total)
 assert.equal(count%3,0)
 const east=data.readFloatLE(k+16),north=data.readFloatLE(k+20)
 const coords=new Float32Array(count*3),colors=new Float32Array(count*3)
 for(let j=0;j<count;j++){
  const v=offset+10*(start+j)
  coords[j*3]=east+data.readInt16LE(v)*1.00001/160
  coords[j*3+1]=data.readInt16LE(v+4)/160
  coords[j*3+2]=-north-data.readInt16LE(v+2)*.99348/160
  for(let a=0;a<3;a++)colors[3*j+a]=(data[v+6+a]/255)**2.2
 }
 add(props.name||props.surveyId,doc.createPrimitive().setAttribute('POSITION',vec(coords)).setAttribute('COLOR_0',vec(colors)).setMaterial(surface),props)
 total+=count
}
assert.equal(offset+total*10,data.length)
await io.write(output,doc)
console.log(buildings.length,'buildings,',total/3,'building triangles')
