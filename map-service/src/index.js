import {importJWK,jwtVerify} from 'jose'
import {cleanJPEG} from './jpeg.js'
const json=(body,status=200)=>Response.json(body,{status})
const error=(status,error)=>json({error},status)
const statuses=['pending','reviewing','resolved','dismissed']
const bounds={chennai:[80.1507,12.8385,80.1622,12.8476],vellore:[79.1489,12.9639,79.1716,12.9800]}
const local=(env,url)=>env.LOCAL_TEST==='yes' && ['127.0.0.1','localhost'].includes(url.hostname)
async function admin(req,env,url){
  if(local(env,url)) return true
  try{
    const key=await importJWK(JSON.parse(env.REVIEW_KEY),'ES256')
    const token=req.headers.get('Authorization')?.match(/^Bearer (.+)$/)?.[1]
    await jwtVerify(token,key,{algorithms:['ES256'],audience:'larpvit-map',subject:'reviewer',maxTokenAge:'15m',requiredClaims:['exp']})
    return true
  }catch{return false}
}
export function valid(r){
  if(!Object.hasOwn(bounds,r.campus))return false
  const [w,s,e,n]=bounds[r.campus]
  return ['location','building','path','access','missing','name','indoor','closed','other'].includes(r.kind)
    && Number.isFinite(r.lat)&&Number.isFinite(r.lon)&&r.lat>=s&&r.lat<=n&&r.lon>=w&&r.lon<=e
    && typeof r.detail==='string'&&r.detail.trim().length>=5&&r.detail.length<=1000
    && /^[a-zA-Z0-9._-]{1,40}$/.test(r.version||'') && (!r.feature || /^[a-zA-Z0-9._:-]{1,64}$/.test(r.feature))
}
async function submit(req,env,url){
  if(!local(env,url)){
    if(!env.TURNSTILE_SECRET || !env.TURNSTILE_SITE || !env.REVIEW_KEY)return error(503,'Reporting is offline')
    if(!(await env.LIMIT.limit({key:req.headers.get('CF-Connecting-IP')||'unknown'})).success)return error(429,'Try again in a minute')
  }
  const size=Number(req.headers.get('content-length'))
  if(!size || size>1020000)return error(413,'Request too large or missing length')
  const form=await req.formData().catch(()=>null)
  if(!form)return error(400,'Expected form data')
  const r=Object.fromEntries(form)
  if(!r.lat||!r.lon)return error(400,'Missing pin')
  r.lat=Number(r.lat);r.lon=Number(r.lon)
  if(!valid(r))return error(400,'Check the selected campus, pin and description')
  if(!local(env,url)){
    const result=await fetch('https://challenges.cloudflare.com/turnstile/v0/siteverify',{method:'POST',signal:AbortSignal.timeout(8000),body:new URLSearchParams({secret:env.TURNSTILE_SECRET,response:r['cf-turnstile-response']||''})}).then(res=>res.json())
    if(!result.success||result.hostname!==url.hostname||result.action!=='report')return error(403,'Please complete verification again')
  }
  const id=crypto.randomUUID()
  if(r.photo){
    if(!(r.photo instanceof File))return error(400,'Invalid photo')
    const photo=cleanJPEG(new Uint8Array(await r.photo.arrayBuffer()))
    if(!photo)return error(400,'Use a baseline JPEG under 1 MB and 2048 px')
    await env.PHOTOS.put(id,await photo.arrayBuffer(),{httpMetadata:{contentType:'image/jpeg'}})
  }
  try{
    await env.DB.prepare('INSERT INTO reports(id,campus,version,kind,detail,lat,lon,feature,photo,created) VALUES(?,?,?,?,?,?,?,?,?,?)')
      .bind(id,r.campus,r.version,r.kind,r.detail.trim(),+r.lat.toFixed(6),+r.lon.toFixed(6),r.feature||null,r.photo?1:0,Date.now()).run()
  }catch(e){if(r.photo) await env.PHOTOS.delete(id); throw e}
  return json({id},201)
}
async function route(req,env){
  const u=new URL(req.url),p=u.pathname
  // Older apps put the pin in the fragment. Browsers carry it across this redirect.
  if(p==='/' && u.hostname==='larpvit-map.sirmedrid.workers.dev' && ['GET','HEAD'].includes(req.method))
    return Response.redirect('https://map.larpvit.me/'+u.search,302)
  if(req.method!=='GET' && req.headers.get('Origin')!==u.origin)return error(403,'Origin mismatch')
  if(p.startsWith('/admin/reports')){
    if(!(await admin(req,env,u)))return error(403,'Access required')
    if(p==='/admin/reports' && req.method==='GET'){
      const status=u.searchParams.get('status')||'pending'
      if(!statuses.includes(status))return error(400,'Invalid status')
      const offset=Number(u.searchParams.get('offset')||0)
      if(!Number.isSafeInteger(offset)||offset<0||offset>100000)return error(400,'Invalid offset')
      return json((await env.DB.prepare('SELECT * FROM reports WHERE status=? ORDER BY created DESC,id LIMIT 50 OFFSET ?').bind(status,offset).all()).results)
    }
    const id=p.match(/^\/admin\/reports\/([0-9a-f-]{36})$/)?.[1]
    if(id&&req.method==='GET'){
      const obj=await env.PHOTOS.get(id)
      return obj?new Response(obj.body,{headers:{'Content-Type':'image/jpeg'}}):error(404,'No photo')
    }
    if(id&&req.method==='PATCH'){
      const data=await req.json().catch(()=>null)
      if(!statuses.includes(data?.status)||!statuses.includes(data?.from))return error(400,'Invalid status')
      const r=await env.DB.prepare('UPDATE reports SET status=? WHERE id=? AND status=?').bind(data.status,id,data.from).run()
      return r.meta.changes?json({ok:true}):error(409,'Refresh the queue')
    }
  }
  if(p==='/api/reports'&&req.method==='POST')return submit(req,env,u)
  if(req.method!=='GET'&&req.method!=='HEAD')return error(405,'Method not allowed')
  if(p==='/api/config')return json({local:local(env,u),site:env.TURNSTILE_SITE||null})
  if(p==='/api/health')return json({ok:true})
  return env.ASSETS.fetch(req)
}
export default {
 async fetch(req,env){
  let res
  try{res=await route(req,env)}catch{res=error(503,'Service unavailable. Please try again later.')}
  const out=new Response(res.body,res)
  out.headers.set('Cache-Control','private, no-store')
  out.headers.set('X-Content-Type-Options','nosniff')
  out.headers.set('Referrer-Policy','no-referrer')
  out.headers.set('Content-Security-Policy',"default-src 'self'; img-src 'self' blob:; script-src 'self' https://challenges.cloudflare.com; frame-src https://challenges.cloudflare.com; frame-ancestors 'none'; base-uri 'none'; form-action 'self'; object-src 'none'")
  return out
 },
 async scheduled(_,env){
  const old=Date.now()-90*86400000
  const rows=(await env.DB.prepare('SELECT id,photo FROM reports WHERE created<? LIMIT 500').bind(old).all()).results
  const photos=rows.filter(r=>r.photo).map(r=>r.id)
  if(photos.length)await env.PHOTOS.delete(photos)
  if(rows.length)await env.DB.batch(rows.map(r=>env.DB.prepare('DELETE FROM reports WHERE id=?').bind(r.id)))
 }
}
