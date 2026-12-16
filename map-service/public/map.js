const $=id=>document.getElementById(id)
const read=async p=>(await fetch(p)).json()
const root='/maps/chennai/native/3/'
const [geo,{pois},config]=await Promise.all([read(root+'geo.json'),read(root+'campus.json'),read('/api/config')])
const svg=$('map'),form=$('report'),aside=document.querySelector('aside')
function shape(tag,attrs){
 const el=document.createElementNS(svg.namespaceURI,tag)
 for(const [k,v] of Object.entries(attrs))el.setAttribute(k,v)
 svg.append(el);return el
}
const point=([x,y])=>[(x-80.1507)*108560,(12.8476-y)*110630]
const byId=new Map(pois.map(p=>[p.id,p]))
for(const [key,fill,stroke,width] of [['boundary','#1e1e20','#444348',1.5],['green','#304537','#527055',1],['water','#264550','#42707a',1],['roads','none','#414043',6],['paths','none','#625b51',2],['buildings','#514e5a','#ffffff38',1]]){
 for(const {properties:p,geometry:g} of geo[key].features){
  const line=g.type==='LineString'
  const color=key==='buildings'?({academic:'#96564b',admin:'#96564b',hostel:'#415e81',canteen:'#896236'}[p.cat]||fill):fill
  const el=shape(line?'polyline':'polygon',{points:(line?g.coordinates:g.coordinates[0]).map(point).join(' '),fill:color,stroke,'stroke-width':width,'stroke-linejoin':'round'})
  if(byId.has(p.surveyId))el.dataset.id=p.surveyId
 }
}
for(const p of pois){
 const title=p.short||({'n12108610361':'Gate 1','n6611636035':'MGR','w1264114369':'Gazebo'})[p.id]
 if(!title)continue
 const [x,y]=point([p.lon,p.lat])
 const label=shape('text',{x,y:y+6+(title==='MH E'?-18:title==='MH D'?12:0),'font-size':21});label.textContent=title;label.dataset.place=p.id
}
const dot=shape('circle',{cx:0,cy:0,r:12,fill:'#ed463a',stroke:'#fff4df','stroke-width':4,'pointer-events':'none',visibility:'hidden'})
let pin,view,drag,widget,busy=false
function draw(){
 svg.setAttribute('viewBox',view.join(' '))
 const scale=Math.min(svg.clientWidth/view[2],svg.clientHeight/view[3])||1
 const size=Math.min(16,Math.max(11,scale*18))/scale
 const placed=[]
 for(const el of svg.querySelectorAll('text')){
   el.setAttribute('font-size',size)
   el.setAttribute('stroke-width',size/4)
   const x=+el.getAttribute('x'),y=+el.getAttribute('y'),w=size*(.32*el.textContent.length+.4)
   const hide=(!form.hidden&&el.dataset.place===pin?.id)||placed.some(b=>Math.abs(x-b.x)<w+b.w&&Math.abs(y-b.y)<1.25*size)
   if(!hide)placed.push({x,y,w})
   el.setAttribute('visibility',hide?'hidden':'visible')
 }
 dot.setAttribute('r',10/scale);dot.setAttribute('stroke-width',3/scale)
}
new ResizeObserver(draw).observe(svg)
function reset(){view=[25,60,980,910];draw()}
function zoom(k){
 const [x,y,w,h]=view
 if(w*k<110||w*k>1450)return
 view=[x+w*(1-k)/2,y+h*(1-k)/2,w*k,h*k];draw()
}
reset()
$('plus').onclick=()=>zoom(.7);$('minus').onclick=()=>zoom(1/.7);$('reset').onclick=()=>{view=[-20,-20,1290,1050];draw()}
const local=e=>new DOMPoint(e.clientX,e.clientY).matrixTransform(svg.getScreenCTM().inverse())
svg.onpointerdown=e=>{drag={x:e.clientX,y:e.clientY,start:view,unit:1/svg.getScreenCTM().a,id:e.target.dataset.id};svg.setPointerCapture(e.pointerId)}
svg.onpointercancel=()=>drag=null
svg.onpointermove=e=>{
 if(!drag)return
 let x=e.clientX-drag.x,y=e.clientY-drag.y
 if(Math.hypot(x,y)>5)drag.moved=true
 if(drag.moved){let [a,b,w,h]=drag.start;view=[a-x*drag.unit,b-y*drag.unit,w,h];draw()}
}
svg.onpointerup=e=>{
 if(!drag)return
 const d=drag;drag=null
 if(d.moved||busy||!form.hidden||!$('done').hidden)return
 const {x,y}=local(e),place=byId.get(d.id)
 if(place)return select(place)
 if(x>=0&&x<=1248&&y>=0&&y<=1006)select({lon:x/108560+80.1507,lat:12.8476-y/110630,name:'Dropped pin'})
}
function screen(id){
 for(const k of ['pick','report','done'])$(k).hidden=k!==id
 document.querySelector('main').classList.toggle('edit',id==='report');aside.scrollTop=0
 for(const el of svg.querySelectorAll('polygon[data-id]'))el.classList.toggle('selected',id==='report'&&el.dataset.id===pin?.id)
}
function select(p){
 pin=p;const [x,y]=point([p.lon,p.lat])
 dot.setAttribute('cx',x);dot.setAttribute('cy',y);dot.setAttribute('visibility','visible')
 view=[x-205,y-165,410,330]
 $('name').textContent=display(p);$('pin').textContent=p.lat.toFixed(5)+'° N · '+p.lon.toFixed(5)+'° E'
 screen('report');draw()
 if(!config.local&&config.site&&widget===undefined&&window.turnstile)verify()
}
function display(p){
 let name=p.name.replace(/^VIT (Chennai )?/,'').replace(/^./,c=>c.toUpperCase())
 if(name==='Sewage Treatment Plant')name+=p.lon<80.156?' (west)':' (east)'
 if(name.toLowerCase()==='volleyball court')name='Volleyball court '+(p.lon<80.154?'(west)':'(east)')
 return name
}
function list(){
 const q=$('search').value.toLowerCase().trim()
 $('places').replaceChildren()
 for(const p of [...pois].sort((a,b)=>Number(!!b.aliases.length)-Number(!!a.aliases.length)||a.name.localeCompare(b.name))){
 if(![p.name,...p.aliases].join(' ').toLowerCase().includes(q))continue
 const btn=document.createElement('button');btn.textContent=display(p);btn.dataset.category=p.cat;btn.onclick=()=>select(p);$('places').append(btn)
 }
 if(!$('places').children.length)$('places').textContent='No matches. Tap the map to add a missing place.'
}
list();$('search').oninput=list
$('back').onclick=$('again').onclick=()=>{if(!busy){screen('pick');dot.setAttribute('visibility','hidden');form.reset();reset();$('error').textContent=''}}
function verify(){widget=window.turnstile.render('#verify',{sitekey:config.site,action:'report',size:'flexible',theme:'dark'})}
if(!config.local&&config.site){
 const script=document.createElement('script');script.src='https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'
 script.onload=()=>{if(!form.hidden)verify()};script.onerror=()=>$('error').textContent='Verification could not load. Refresh to try again.'
 document.head.append(script)
}
async function compress(file){
 if(file.size>12000000)throw Error('Choose an image smaller than 12 MB.')
 const img=await createImageBitmap(file).catch(()=>{throw Error('Choose a valid JPEG, PNG or WebP image.')})
 const c=document.createElement('canvas'),scale=Math.min(1,1440/Math.max(img.width,img.height))
 c.width=img.width*scale;c.height=img.height*scale;c.getContext('2d').drawImage(img,0,0,c.width,c.height);img.close()
 const blob=await new Promise(resolve=>c.toBlob(resolve,'image/jpeg',.76))
 if(!blob||blob.size>1000000)throw Error('Choose a smaller or less detailed image.')
 return blob
}
form.onsubmit=async e=>{
 e.preventDefault();if(busy)return
 busy=true;$('send').disabled=true;$('error').textContent=''
 try{
 const body=new FormData(form)
 if(!config.local&&!body.get('cf-turnstile-response'))throw Error('Complete verification before sending.')
 for(const [k,v] of Object.entries({campus:'chennai',version:reportVersion,lat:pin.lat,lon:pin.lon,feature:pin.id||''}))body.set(k,v)
 if($('photo').files[0])body.set('photo',await compress($('photo').files[0]),'photo.jpg')
 const res=await fetch('/api/reports',{method:'POST',body})
 if(!res.ok)throw Error((await res.json()).error)
 form.reset();screen('done')
 }catch(err){$('error').textContent=err.message||'Unable to send. Try again.'}
 finally{busy=false;$('send').disabled=false;if(widget!==undefined)window.turnstile.reset(widget)}
}

// Android puts only a chosen map position in the fragment, never in the HTTP URL.
let reportVersion="3"
const match=location.hash.match(/^#pin=(\d{1,2}\.\d{1,6}),(\d{1,3}\.\d{1,6})(?:&v=([1-9]\d{0,8}))?$/)
if(match){
 reportVersion=match[3]||"1"
 const lat=Number(match[1]),lon=Number(match[2])
 history.replaceState(null,'',location.pathname)
 if(lat>=12.8385&&lat<=12.8476&&lon>=80.1507&&lon<=80.1622){
  const place=pois.find(p=>Math.hypot(p.lon-lon,p.lat-lat)<.000008)
  select(place||{lat,lon,name:'Dropped pin'})
 }
}
