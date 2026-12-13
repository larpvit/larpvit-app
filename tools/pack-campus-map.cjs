// Bake world normals and flat sRGB colours for the on-device campus renderer.
const fs=require('node:fs'),zip=require('node:zlib')
// Run with the campus kit's mini/public directory and the target structures.bin path.
const path=require('node:path')
const input=path.resolve(process.argv[2]||'mini/public')
const units=require(path.join(input,'campus.json')).units.filter(u=>u.origin)
const header=Buffer.alloc(8+units.length*56)
header.write('VIT3');header.writeUInt32LE(units.length,4)
let offset=0
const buffers=[header]
for(const [i,u] of units.entries()){
 const data=zip.gunzipSync(fs.readFileSync(path.join(input,u.id+'.bin.gz')))
 const nv=data.readUInt32LE(),ni=data.readUInt32LE(4),opaque=data.readUInt32LE(8)
 const inds=new Uint32Array(data.buffer,data.byteOffset+12+16*nv,ni)
 // PRP's original road cut removed the ground-floor facade without closing
 // its returns. Keep these repairs in the first prefix at every zoom.
 const {panels,remove}=u.id==='B099'?JSON.parse(require('node:child_process').execFileSync(
   'uv',['run','--with','shapely==2.2.0','python',path.join(__dirname,'prp-ground.py'),input],
   {encoding:'utf8',maxBuffer:8*1024*1024})): {panels:[],remove:[]}
 const replaced=new Set(remove)
 // Columns and railings are skinny, so area alone would leave roofs floating.
 const openStructure = u.open || /walkway|covered seating|gate|subway/i.test(u.n)
 const part=[[],[],[],[]],full=u.evidence?.length>0||!!u.review
 for(let j=0;j<ni;j+=3){
  if(replaced.size && replaced.has(inds[j]))continue
  const a=12+16*inds[j],b=12+16*inds[j+1],c=12+16*inds[j+2]
  const x=data.readInt16LE(b)-data.readInt16LE(a),y=data.readInt16LE(b+2)-data.readInt16LE(a+2),z=data.readInt16LE(b+4)-data.readInt16LE(a+4)
  const X=data.readInt16LE(c)-data.readInt16LE(a),Y=data.readInt16LE(c+2)-data.readInt16LE(a+2),Z=data.readInt16LE(c+4)-data.readInt16LE(a+4)
  const area=Math.hypot(y*Z-z*Y,z*X-x*Z,x*Y-y*X)/51200
  // Just Bake has a see-through shopfront. Omit transparent panes in the opaque mobile pass.
  const storefront=u.id==='B090'||u.id==='B091'||u.id==='B178'
  if(u.id==='B090' && j>=opaque)continue
  const base = data.readInt16LE(a+2)
  const post = Math.min(0,y,Y)+base <= 160 && Math.max(0,y,Y)+base > 320
  const structural = openStructure || (post && j < opaque && area >= .08)
  if(area<(storefront?.00012:structural?.006:full?.052:.23)||data.readInt8(a+13)<-109)continue
  // Retain windows from the neighbourhood view. Keep tiny sites and open structures intact.
  const small=storefront||ni<1500 || openStructure || (structural && area >= .32) || +u.id.slice(1)>=154 || ['B126','B127'].includes(u.id)
  part[small || area>5 ? 0 : j>=opaque || area>=0.8 ? 1 : area>=0.29 ? 2 : 3].push(j)
 }
 const buf=Buffer.alloc((part.reduce((n,p)=>n+p.length,0)+panels.length*2)*30)
 let xmin=Infinity,xmax=-Infinity,ymin=Infinity,ymax=-Infinity
 let n=0
 for(const [a,b,lo,hi,color] of panels){
  for(const [[x,y],z] of [[a,lo],[b,lo],[b,hi],[a,lo],[b,hi],[a,hi]]){
   buf.writeInt16LE(Math.round(x*160),n)
   buf.writeInt16LE(Math.round(y*160),n+2)
   buf.writeInt16LE(Math.round(z*160),n+4)
   buf.set(color,n+6); n+=10
  }
 }
 const extra=n/10
 for(const set of part)for(const j of set){
  const v=12+16*inds[j]
  const light=.62+.14*data.readInt8(v+13)/127+.57*Math.max(0,(-.453*data.readInt8(v+12)+.778*data.readInt8(v+13)+.436*data.readInt8(v+14))/127)
  const color=[6,8,10].map(k=>Math.min(255,Math.round(255*(data.readUInt16LE(v+k)*light/65535)**.455)))
  for(let h=0;h<3;h++){
   const k=12+16*inds[j+h]
   buf.writeInt16LE(data.readInt16LE(k),n);buf.writeInt16LE(-data.readInt16LE(k+4),n+2);buf.writeInt16LE(data.readInt16LE(k+2),n+4)
   const x=buf.readInt16LE(n)/160*1.00001, y=buf.readInt16LE(n+2)/160*.99348
   xmin=Math.min(xmin,x);xmax=Math.max(xmax,x);ymin=Math.min(ymin,y);ymax=Math.max(ymax,y)
   buf.set(color,n+6);buf[n+9]=j>=opaque?255:0;n+=10
  }
 }
 const k=8+56*i
 header.writeInt32LE(+u.id.slice(1),k);header.writeInt32LE(offset,k+4)
 header.writeInt32LE(n/10,k+8);header.writeInt32LE(extra+part[0].length*3,k+12)
 header.writeFloatLE((u.origin[0]-79.16066)*111320*Math.cos(12.96975*Math.PI/180),k+16)
 header.writeFloatLE((u.origin[1]-12.96975)*110574,k+20)
 header.writeFloatLE(Math.hypot(...u.extents)+Math.hypot(...u.pivot),k+24)
 header.writeFloatLE(u.height,k+28)
 header.writeInt32LE(extra+(part[0].length+part[1].length)*3,k+32)
 header.writeInt32LE(extra+(part[0].length+part[1].length+part[2].length)*3,k+36)
 header.writeFloatLE((xmin+xmax)/2,k+40);header.writeFloatLE((ymin+ymax)/2,k+44)
 header.writeFloatLE((xmax-xmin)/2+.1,k+48);header.writeFloatLE((ymax-ymin)/2+.1,k+52)
 if(!n)throw Error(u.id)
 buffers.push(buf);offset+=n/10
}
fs.writeFileSync(process.argv[3]||'data/structures.bin',Buffer.concat(buffers))
console.log('triangles',offset/3,'size',offset*10)
