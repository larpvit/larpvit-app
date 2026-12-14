// Sign only immutable Android data, never executable code.
import fs from 'node:fs'
import {generateKeyPairSync,createHash,sign} from 'node:crypto'
const key='.dev.vars.map-signing.pem'
const base='../android/app/src/main/assets/campus-chennai/'
if(process.argv.includes('--init')){
 const pair=generateKeyPairSync('ec',{namedCurve:'prime256v1'})
 fs.writeFileSync(key,pair.privateKey.export({type:'pkcs8',format:'pem'}),{flag:'wx',mode:0o600})
 fs.writeFileSync(base+'signing.der',pair.publicKey.export({type:'spki',format:'der'}),{flag:'wx'})
}
const version=Number(process.argv[2])
if(!Number.isSafeInteger(version)||version<1)throw Error('Provide an integer version')
const dir='public/maps/chennai/native/'
const target=dir+version+'/'
fs.mkdirSync(target,{recursive:true})
if(JSON.parse(fs.readFileSync(base+'campus.json')).meta.version!==version)throw Error('Unexpected map version')
const files={}
for(const f of ['campus.json','geo.json','structures.bin']){
 const data=fs.readFileSync(base+f)
 if(fs.existsSync(target+f)&&!fs.readFileSync(target+f).equals(data))throw Error('Increment the version')
 fs.writeFileSync(target+f,data)
 files[f]=createHash('sha256').update(data).digest('hex')
}
const payload=JSON.stringify({campus:'chennai',version,files})
const signature=sign('sha256',Buffer.from(payload),fs.readFileSync(key)).toString('base64')
fs.writeFileSync(dir+'manifest.json',JSON.stringify({payload,signature}))
