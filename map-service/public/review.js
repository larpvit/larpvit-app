const token=location.hash.slice(1)
history.replaceState(null,'',location.pathname)
const $=id=>document.getElementById(id)
const request=(path='',init={})=>fetch('/admin/reports'+path,{...init,headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'}})
const say=text=>$('notice').textContent=text
const names=new Map((await fetch('/maps/chennai/native/3/campus.json').then(r=>r.json())).pois.map(p=>[p.id,p.name]))
let offset=0,revision=0
async function refresh(){
 const rev=++revision
 $('rows').replaceChildren();say('Loading corrections…')
 try{
 const res=await request('?status='+$('status').value+'&offset='+offset)
 if(!res.ok)throw Error(res.status===403?'Open a fresh reviewer link on the authorized PC.':'Service temporarily unavailable. Try Refresh.')
 const rows=await res.json()
 if(rev!==revision)return
 $('prev').hidden=!offset;$('next').hidden=rows.length<50
 say(rows.length?'Showing '+(offset+1)+'–'+(offset+rows.length)+' · Status changes do not edit the map.':'No corrections in this queue.')
 for(const row of rows){
  const card=document.createElement('article')
  function append(tag,text){const el=document.createElement(tag);el.textContent=text;card.append(el);return el}
  append('small',row.campus+' · v'+row.version+' · '+row.kind)
  append('h3',row.campus==='chennai'&&names.get(row.feature)||row.feature||'Dropped pin');append('p',row.detail)
  append('p',[row.feature,row.lat+', '+row.lon,new Date(row.created).toLocaleString()].filter(Boolean).join(' · '))
  if(row.photo){
   const button=append('button','View photo')
   button.onclick=async()=>{const res=await request('/'+row.id);if(!res.ok)return say('Photo unavailable. Check reviewer access.')
    const image=append('img','');image.alt='Submitted reference';image.src=URL.createObjectURL(await res.blob());image.onload=()=>URL.revokeObjectURL(image.src);button.remove()}
  }
  const select=$('status').cloneNode(true);select.removeAttribute('id');select.setAttribute('aria-label','Change review status');select.value=row.status
  select.onchange=async()=>{
   select.disabled=true
   try{const res=await request('/'+row.id,{method:'PATCH',body:JSON.stringify({status:select.value,from:row.status})})
   if(!res.ok)throw Error()
   await refresh()}catch{select.value=row.status;select.disabled=false;say('Could not save. Refresh or open a new reviewer link.')}
  }
  card.append(select);$('rows').append(card)
 }
 }catch(err){say(err.message)}
}
$('refresh').onclick=refresh
$('status').onchange=()=>{offset=0;refresh()}
$('prev').onclick=()=>{offset=Math.max(0,offset-50);refresh()}
$('next').onclick=()=>{offset+=50;refresh()}
refresh()
