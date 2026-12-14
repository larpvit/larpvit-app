import {SignJWT,importJWK} from 'jose'
import fs from 'node:fs'
import assert from 'node:assert/strict'
import {createHash,createPublicKey,verify} from 'node:crypto'
const origin='https://larpvit-map.sirmedrid.workers.dev'
async function check(path,expected=200,init={}){
 const res=await fetch(origin+path,init)
 console.log(path,res.status)
 assert.equal(res.status,expected)
 return res
}
await check('/')
const config=await (await check('/api/config')).json()
assert.ok(config.site&&!config.local)
await check('/admin/reports',403)
const key=await importJWK(JSON.parse(fs.readFileSync('.dev.vars.reviewer')),'ES256')
const jwt=await new SignJWT({}).setProtectedHeader({alg:'ES256'}).setAudience('larpvit-map').setSubject('reviewer').setIssuedAt().setExpirationTime('1m').sign(key)
await check('/admin/reports',200,{headers:{Authorization:'Bearer '+jwt}})
const data=new FormData()
for(const [k,v] of Object.entries({campus:'chennai',version:'1',lat:12.843,lon:80.156,kind:'path',detail:'Unauthenticated rejection test'}))data.set(k,v)
await check('/api/reports',403,{method:'POST',headers:{origin},body:data})
const m=await (await check('/maps/chennai/manifest.json')).json()
for(const f of m.files)assert.equal(createHash('sha256').update(Buffer.from(await (await check(f.url)).arrayBuffer())).digest('hex'),f.sha256)

const native='/maps/chennai/native/'
const {payload,signature}=await (await check(native+'manifest.json')).json()
const publicKey=createPublicKey({key:fs.readFileSync('../android/app/src/main/assets/campus-chennai/signing.der'),format:'der',type:'spki'})
assert.ok(verify('sha256',Buffer.from(payload),publicKey,Buffer.from(signature,'base64')))
const {campus,version,files}=JSON.parse(payload)
assert.equal(campus,'chennai')
assert.equal(version,JSON.parse(JSON.parse(fs.readFileSync('public'+native+'manifest.json')).payload).version)
assert.deepEqual(Object.keys(files).sort(),['campus.json','geo.json','structures.bin'])
for(const [name,digest] of Object.entries(files)){
 const response=await check(native+version+'/'+name)
 assert.equal(createHash('sha256').update(new Uint8Array(await response.arrayBuffer())).digest('hex'),digest)
}
