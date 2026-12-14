import fs from 'node:fs'
import assert from 'node:assert/strict'
const origin='http://127.0.0.1:8792'
const data=new FormData()
for(const [k,v] of Object.entries({campus:'chennai',version:'1',lat:12.843,lon:80.156,kind:'path',detail:'Local test with synthetic photo'})) data.set(k,v)
const image=fs.readFileSync('test/sample.jpg')
data.set('photo',new Blob([image.subarray(0,2),new Uint8Array([255,225,0,6,71,80,83,65]),image.subarray(2)],{type:'image/jpeg'}),'sample.jpg')
const res=await fetch(origin+'/api/reports',{method:'POST',headers:{origin},body:data})
const ans=await res.json()
console.log(res.status,ans.error)
assert.equal(res.status,201)
const url=origin+'/admin/reports/'+ans.id
const photo=await fetch(url)
const b=Buffer.from(await photo.arrayBuffer())
assert.equal(photo.status,200);assert.equal(b.includes('GPSA'),false)
assert.equal(b[0],255)
const patch=()=>fetch(url,{method:'PATCH',headers:{origin},body:JSON.stringify({status:'resolved',from:'pending'})})
assert.equal((await patch()).status,200);assert.equal((await patch()).status,409)
console.log('Upload, metadata removal, retrieval, update and conflict checks passed')
