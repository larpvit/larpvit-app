// Compare the actual desktop router with an independent all-pairs shortest-time oracle.
const fs = require('node:fs'), path = require('node:path'), assert = require('node:assert/strict')
const {buildCampus,findRoute} = require('../desktop/ui/map.js')
const root = path.resolve(__dirname,'../android/app/src/main/assets/campus-map')
const read = (name,dir=root)=>JSON.parse(fs.readFileSync(path.join(dir,name+'.json'),'utf8'))
const graph=read('graph'), campus=read('campus'), geo=read('geo')
const reference=process.argv[2] ? read('graph',process.argv[2]) : graph
assert.deepEqual(graph,reference)
const map=buildCampus(campus,geo,graph), n=map.nodes.length
const nodes=map.nodes.map(([x,y])=>({x,y}))
const near=map.pois.map(({x,y})=>{
 let d=Infinity,id
 nodes.forEach((p,i)=>{
  if(!map.adj[i].length)return
  const delta=Math.hypot(x-p.x,y-p.y)
  if(delta<d){id=i;d=delta}
 })
 assert(Number.isFinite(d))
 return {d,id}
})
for(const mode of ['Walk','Cycle']){
 const cost=mode==='Walk'?3:4
 const times=nodes.map((_,i)=>{const row=new Float64Array(n).fill(Infinity);row[i]=0;return row})
 for(const edge of reference.edges){
  const [a,b]=edge
  if(edge[cost]>=0) times[a][b]=times[b][a]=Math.min(edge[cost],times[a][b])
 }
 for(let k=0;k<n;k++)for(let i=0;i<n;i++){
  const row=times[i],mid=times[k],prefix=row[k]
  if(!Number.isFinite(prefix))continue
  for(let j=0;j<n;j++)if(prefix+mid[j]<row[j])row[j]=prefix+mid[j]
 }
 let disconnected=0,checked=0
 for(const [a,from] of map.pois.entries())for(const [b,to] of map.pois.entries()){
  if(a===b)continue
  const route=findRoute(map,from,to,mode)
  const seconds=times[near[a].id][near[b].id]+(near[a].d+near[b].d)/(mode==='Walk'?1.3:4)
  if(!isFinite(seconds)){assert.equal(route,null);disconnected++}
  else assert(route&&route.metres>=0&&Math.abs(route.seconds-seconds)<1e-5,from.name+' to '+to.name)
  checked++
 }
 console.log({mode,checked,disconnected,places:map.pois.length,nodes:n,edges:graph.edges.length})
}
