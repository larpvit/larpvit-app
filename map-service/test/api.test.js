import {test} from 'node:test'
import assert from 'node:assert/strict'
import {generateKeyPair,exportJWK,SignJWT} from 'jose'
import worker,{valid} from '../src/index.js'
import {cleanJPEG} from '../src/jpeg.js'
import fs from 'node:fs'
import {NodeIO} from '@gltf-transform/core'
const r={campus:'chennai',version:'1',lat:12.843,lon:80.156,kind:'path',detail:'Synthetic test correction'}
const origin='https://map.example.org'
test('legacy report links redirect while installed apps still fetch native maps directly',async()=>{
 const legacy='https://larpvit-map.sirmedrid.workers.dev'
 const res=await worker.fetch(new Request(legacy+'/?v=3'),{})
 assert.equal(res.status,302)
 assert.equal(res.headers.get('location'),'https://map.larpvit.me/?v=3')
 const assets={ASSETS:{fetch:()=>new Response('asset')}}
 for(const url of [legacy+'/maps/chennai/native/manifest.json','https://map.larpvit.me/'])
  assert.equal(await (await worker.fetch(new Request(url),assets)).text(),'asset')
})
const request=(path,init={},env={})=>worker.fetch(new Request(origin+path,init),env)
test('campus, description, ID and coordinates',()=>{
 assert.ok(valid(r))
 for(const p of [{detail:' '},{feature:'<script>'},{lon:79},{lat:Infinity},{kind:'sql'},{campus:'constructor'},{detail:'x'.repeat(1001)}])assert.ok(!valid({...r,...p}))
})
test('no unauthenticated API even with local flag on an external host',async()=>{
 for(const path of ['/admin/reports','/admin/reports/'+crypto.randomUUID()])assert.equal((await request(path,{}, {LOCAL_TEST:'yes'})).status,403)
 assert.equal((await request('/api/reports',{method:'POST'})).status,403)
 assert.equal((await request('/api/reports',{method:'POST',headers:{origin}})).status,503)
})
test('rate limited requests stop before verification or storage',async()=>{
 const env={LIMIT:{limit:()=>({success:false})},REVIEW_KEY:'key',TURNSTILE_SECRET:'secret',TURNSTILE_SITE:'site'}
 assert.equal((await request('/api/reports',{method:'POST',headers:{origin}},env)).status,429)
})
test('reject forged or expired reviewer tokens',async()=>{
 const {privateKey,publicKey}=await generateKeyPair('ES256')
 const env={REVIEW_KEY:JSON.stringify(await exportJWK(publicKey))}
 for(const [aud,exp,status] of [['larpvit-map','1m',400],['another','1m',403],['larpvit-map',1,403]]){
 const jwt=await new SignJWT({}).setProtectedHeader({alg:'ES256'}).setAudience(aud).setSubject('reviewer').setIssuedAt().setExpirationTime(exp).sign(privateKey)
 assert.equal((await request('/admin/reports?status=bad',{headers:{Authorization:'Bearer '+jwt}},env)).status,status)
 }
})
test('malformed or excessive image data rejected',()=>{
 for(const a of [[],[255,216,255,217],new Uint8Array(1000001)])assert.equal(cleanJPEG(new Uint8Array(a)),null)
})
test('3D preview has finite coordinates and all 27 buildings',async()=>{
 const doc=await new NodeIO().read('public/maps/chennai/1/campus.glb')
 const root=doc.getRoot()
 for(const acc of root.listAccessors())assert.ok(acc.getArray().every(Number.isFinite))
 const buildings=JSON.parse(fs.readFileSync('public/maps/chennai/1/geo.json')).buildings.features
 assert.equal(buildings.length,27)
 for(const b of buildings)assert.ok(root.listNodes().some(n=>n.getName()===(b.properties.name||b.properties.surveyId)))
})
test('cleanup deletes photo before database record',async()=>{
 const deleted=[]
 const env={PHOTOS:{delete:ids=>deleted.push(...ids)},DB:{prepare:()=>({bind:()=>({all:()=>({results:[{id:'photo',photo:1}]})})}),batch:()=>deleted.push('record')}}
 await worker.scheduled(null,env)
 assert.deepEqual(deleted,['photo','record'])
})
