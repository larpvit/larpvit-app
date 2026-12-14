import { valid } from '../src/index.js'
import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import { parseHTML } from 'linkedom'
import fs from 'node:fs'
import { verify, createHash, createPublicKey } from 'node:crypto'
const publicFile=path=>fs.readFileSync('public'+path)
const initialize=new (Object.getPrototypeOf(async function(){}).constructor)(
 'document','location','history','fetch','ResizeObserver','FormData',
 publicFile('/map.js').toString()
)
for(const [hash,name,version] of [
 ['#pin=12.842781,80.156554&v=1','Academic Block 2','1'],
 ['#pin=12.840532,80.153034&v=2','Main Gate 1','2'],
 ['#pin=12.843300,80.156850','Dropped pin','1'],
 ["#pin=12.846190,80.158830&v=3","Men's Hostel F Block","3"],
 ['#pin=12.841510,80.154910&v=3','Dakshin','3'],
 ['#pin=55.200000,80.156550','',null]
]){
 test('pin handoff '+hash,async()=>{
  const {document}=parseHTML(publicFile('/index.html').toString())
  const $=id=>document.getElementById(id)
  let body
  const fetch=async (url,init)=>{
   if(init){body=init.body;return {ok:true}}
   return {json:()=>url==='/api/config'?{local:true}:JSON.parse(publicFile(url))}
  }
  $('search').value=''
  await initialize(document,{hash,pathname:'/'},{replaceState(){}},fetch,class {observe(){}},class extends FormData {constructor(){super()}})
  assert.equal($('name').textContent,name)
  assert.equal($('report').hidden,!version)
  assert.equal($('places').children.length,54)
  if(!version)return
  Object.defineProperty($('photo'),'files',{value:[]})
  $('report').reset=()=>{}
  await $('report').onsubmit({preventDefault(){}})
  assert.equal(body.get('version'),version)
  assert.equal($('done').hidden,false)
 })
}
test('production Android manifest and all published native hashes',()=>{
 const {payload,signature}=JSON.parse(publicFile('/maps/chennai/native/manifest.json'))
 const key=createPublicKey({key:fs.readFileSync('../android/app/src/main/assets/campus-chennai/signing.der'),format:'der',type:'spki'})
 assert.ok(verify('sha256',Buffer.from(payload),key,Buffer.from(signature,'base64')))
 assert.ok(!verify('sha256',Buffer.from(payload+' '),key,Buffer.from(signature,'base64')))
 const {version,files}=JSON.parse(payload)
 for(const [name,digest] of Object.entries(files)){
   assert.equal(createHash('sha256').update(publicFile('/maps/chennai/native/'+version+'/'+name)).digest('hex'),digest)
 }
})

test('all 54 map places support every category in the published form',()=>{
 const {document}=parseHTML(publicFile('/index.html').toString())
 const kinds=[...document.querySelectorAll('select[name=kind] option')].map(o=>o.getAttribute('value'))
 assert.equal(kinds.length,9)
 const {pois}=JSON.parse(publicFile('/maps/chennai/native/3/campus.json'))
 assert.equal(new Set(pois.map(p=>p.id)).size,54)
 for(const {id,lat,lon} of pois)for(const kind of kinds)
   assert.ok(valid({campus:'chennai',version:'3',feature:id,lat,lon,detail:'Map correction',kind}),id+' '+kind)
})
