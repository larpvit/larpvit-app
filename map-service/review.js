import { generateKeyPair,exportJWK,importJWK,SignJWT } from 'jose'
import fs from 'node:fs'
import {execFileSync} from 'node:child_process'
const name='.dev.vars.reviewer'
if(process.argv.includes('--init')){
 const {privateKey,publicKey}=await generateKeyPair('ES256',{extractable:true})
 fs.writeFileSync(name,JSON.stringify(await exportJWK(privateKey)),{flag:'wx',mode:0o600})
 const {sitekey,secret}=JSON.parse(fs.readFileSync('.dev.vars.widget'))
 fs.writeFileSync('.dev.vars.deploy.json',JSON.stringify({REVIEW_KEY:JSON.stringify(await exportJWK(publicKey)),TURNSTILE_SECRET:secret,TURNSTILE_SITE:sitekey}),{flag:'wx'})
}else{
 const key=await importJWK(JSON.parse(fs.readFileSync(name)),'ES256')
 const token=await new SignJWT({}).setProtectedHeader({alg:'ES256'}).setSubject('reviewer').setAudience('larpvit-map').setIssuedAt().setExpirationTime('15m').sign(key)
 const url='https://larpvit-map.sirmedrid.workers.dev/admin/#'+token
 execFileSync('rundll32.exe',['url.dll,FileProtocolHandler',url])
}
