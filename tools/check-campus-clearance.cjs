// Reject packed facade or column intersections with the mapped centrelines at torso height.
const fs=require('node:fs'),path=require('node:path')
const dir=path.resolve(__dirname,'../android/app/src/main/assets/campus-map')
const geo=require(path.join(dir,'geo.json')),buf=fs.readFileSync(path.join(dir,'structures.bin'))
const a={roads:geo.roads.features.map(f=>f.geometry.coordinates),paths:geo.paths.features.map(f=>f.geometry.coordinates)}
const height=Number(process.argv[2]??1.4)
if(!(height>0&&height<10))throw Error('Expected height in metres')
const slice=Math.round(height*160)
const xy=([x,y])=>[(x-79.16066)*111320*Math.cos(12.96975*Math.PI/180),(y-12.96975)*110574]
const segments=[],g=require(path.join(dir,'graph.json'))
for(const [name,paths] of [['road',a.roads],['path',a.paths],['graph',g.edges.map(([i,j])=>[[g.lon[i],g.lat[i]],[g.lon[j],g.lat[j]]])]])for(const path of paths)for(let i=1;i<path.length;i++)segments.push([name,...xy(path[i-1]),...xy(path[i])])
if(buf.toString('ascii',0,4)!=='VIT3') throw Error('Expected a VIT3 mesh')
const total=buf.readInt32LE(4),base=8+56*total
const issues=[]
for(let i=0;i<total;i++){
 const k=8+i*56,id=buf.readInt32LE(k),start=buf.readInt32LE(k+4),size=buf.readInt32LE(k+8),x=buf.readFloatLE(k+16),y=buf.readFloatLE(k+20)
 const u={n:geo.buildings.features[id].properties.name},ox=x,oy=y
 const hits=new Map(),r=buf.readFloatLE(k+24)+1
 const ways=segments.filter(([t,A,B,C,D])=>Math.min(A,C)<ox+r&&Math.max(A,C)>ox-r&&Math.min(B,D)<oy+r&&Math.max(B,D)>oy-r)
 for(let m=0;m<size;m+=3){
 const p=base+10*(start+m)
 const z=[buf.readInt16LE(p+4),buf.readInt16LE(p+14),buf.readInt16LE(p+24)]
 if(Math.min(...z)>slice||Math.max(...z)<slice)continue
 const pair=[]
 for(let j=0;j<3;j++){
 const n=(j+1)%3
 if((z[j]<slice)===(z[n]<slice))continue
 const f=(slice-z[j])/(z[n]-z[j])
 for(let c=0;c<4;c+=2)pair.push((c?y:x)+(buf.readInt16LE(p+10*j+c)*(1-f)+buf.readInt16LE(p+10*n+c)*f)/160)
 }
 if(pair.length!==4)continue
 const [a1,b1,a2,b2]=pair,dx=a2-a1,dy=b2-b1
 for(const [t,A,B,C,D] of ways){
 const ex=C-A,ey=D-B,det=dx*ey-dy*ex
 if(!det)continue
 const l=((A-a1)*ey-(B-b1)*ex)/det,s=((A-a1)*dy-(B-b1)*dx)/det
 if(l<0||s<0||l>1||s>1)continue
 let ix=Math.round(a1+l*dx-ox),iy=Math.round(b1+l*dy-oy)
 hits.set(ix+','+iy,t)
 }
 }
 if(hits.size){issues.push([id,u.n,[...hits]]);console.log(id,u.n,hits.size,[...hits.keys()].slice(0,10).join(' '))}
}
console.log({total,segments:segments.length,height,intersections:issues.length})
if(issues.length)process.exitCode=1
