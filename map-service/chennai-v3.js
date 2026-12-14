// Apply reviewed naming changes to the immutable v2 data. Coordinates use WGS84.
// Cross-reference https://github.com/ultranova33/vit_chennai_osm_3D and VIT's virtual tour.
// Community locations are approximate. They never produce a routing edge.
export function update(campus,geo){
 const {pois}=campus
 const add=(id,name,cat,lon,lat,aliases=[],short='')=>{
   const osm=/^[nw]\d+$/.test(id)
   pois.push({id,name,cat,lon,lat,aliases,short,src:osm?'osm':'community',
     ...(osm?{osm:(id[0]==='n'?'node/':'way/')+id.slice(1)}:{estimated:true})})
 }
 function rename(id,name,short,extra=[],cat){
   const p=pois.find(p=>p.id===id)
   if(!p)throw Error('Missing '+id)
   p.aliases=[...new Set([short,...extra,...p.aliases,p.name])].filter(a=>a&&a!==name)
   Object.assign(p,{name,short,cat:cat||p.cat})
 }
 for(const [i,id] of ['303615097','1331630754','1307421325','1331630757'].entries()){
   rename('w'+id,'Academic Block '+(i+1),'AB'+(i+1))
 }
 for(const [letter,id,old] of [['A',304851801],['B',1331630755],['C',1264109380],['D',1264107708,'D1'],['E',1264107709,'D2']]){
   const women='BC'.includes(letter),code=women?'LH':'MH'
   rename('w'+id,(women?"Ladies'":"Men's")+' Hostel '+letter+' Block',code+' '+letter,
    [letter+' Block',code+'-'+letter,'Hostel '+letter,(women?'Girls':'Boys')+' Hostel '+letter,...(old?[old,old+' Block','MH '+old,'Hostel '+old]:[])])
 }
 rename('w304851802','Library Block','Library',['LIB','Central Library'])
 rename('w1307421337','Administrative Block','Admin',['Admin Block','ADB'])
 rename('w1307421340','Health Centre','Health',['Health Center','Clinic'],'health')
 rename('w1307421341','Delta Block','Delta')
 rename('w1371839861','Sigma Block','Sigma')
 rename('w1307421328',"Domino's Pizza",'',['Dominos'],'canteen')
 rename('w336098037','VMART Supermarket','',['V-Mart','Supermarket'])
 rename('w1307421326','North Square','North Sq',['North Square food court'],'canteen')
 rename('w1307421329','Salon','',['Barber'])
 rename('w1307421330','Indian Bank','',['ATM','Bank'])
 rename('w1428292794','Jarvinia Tea Kadai','',['Tea shop','Tea Kadai'],'canteen')
 rename('w1307536233','Guest House','Guest House')
 rename('w1264114368','MG Auditorium','MG Hall')
 rename('w1264114370','Running Ground','Track')
 rename('w1307421336','Cricket Ground','Cricket')
 rename('w1331630766','Swimming Pool','Pool')
 rename('w1371839863','Football Court','')
 rename('w336098039','Basketball Court','')
 for(const id of ['w1307421333','w1371839862'])rename(id,'Volleyball Court','')
 for(const id of ['w1307536231','w1307536232'])rename(id,'Sewage Treatment Plant','',['STP'])
 rename('n12108610360','Faculty Parking','',['Staff parking'])
 add('w1307536236','Student Parking','parking',80.153215,12.841861,['Student parking lot'])
 add('w1331630768','Parking near Administration','parking',80.155439,12.840865)
 add('n12107717707','Parking near Main Gate','parking',80.1531038,12.8411978)
 add('n7801063050','Gate near Main Gate (north)','gate',80.1531569,12.8407375)
 add('n13294508649','Gate near Main Gate (east)','gate',80.1532471,12.8406584)
 for(const [id,name,x,y,aliases] of [
  ['gazebo1','Gazebo 1',15451,84166,['Gazebo One']],
  ['gazebo2','Gazebo 2',15468,84156,['Gazebo Two']],
  ['dakshin','Dakshin',15491,84151,[]],
  ['lassi','Lassi House',15519,84155,[]],
  ['sris',"Sri's",15410,84403,['Sris']],
  ['tea','Tea Cafe',15424,84418,[]],
  ['alpha',"Alpha's",15408,84431,['Alphas']],
  ['georgia',"Georgia's Cafe",15393,84418,['Georgias Cafe']]
 ])add('cc-'+id,name,'canteen',80+x/1e5,12+y/1e5,aliases)
 // Independently construct approximate footprints from centre, dimensions and bearing.
 function block(id,name,cat,lon,lat,w,d,angle,levels,aliases,short){
   add(id,name,cat,lon,lat,aliases,short)
   const a=angle*Math.PI/180,c=Math.cos(a),s=Math.sin(a)
   const ring=[[-1,-1],[1,-1],[1,1],[-1,1],[-1,-1]].map(([u,v])=>
     [lon+(w*u*c-d*v*s)/217100,lat+(w*u*s+d*v*c)/221148])
   geo.buildings.features.push({type:'Feature',geometry:{type:'Polygon',coordinates:[ring]},
     properties:{surveyId:id,name,cat,levels,estimated:true,construction:false,hw:'',kind:''}})
 }
 block('cc-amul','Amul Stall','canteen',80.15619,12.84190,8,5,0,1,['Amul','Amul parlour','Ice cream'],'Amul')
 block('cc-mhf',"Men's Hostel F Block",'hostel',80.15883,12.84619,39,81,-17,null,
   ['MH F','MH-F','F Block','Hostel F','Freshers Hostel','First Year Hostel','Boys Hostel F Block'],'MH F')
 geo.paths.features.push({type:'Feature',geometry:{type:'LineString',coordinates:[[80.15859,12.84543],[80.15872,12.84585]]},
  properties:{surveyId:'cc-f-walk',name:'F Block approach',hw:'path',kind:'',estimated:true}})
 for(const layer of Object.values(geo))for(const f of layer.features){
   const p=pois.find(p=>p.id===f.properties.surveyId)
   if(p)Object.assign(f.properties,{name:p.name,cat:p.cat})
   if(p?.id==='w1331630757')Object.assign(f.properties,{levels:7,estimated:true})
 }
 campus.meta.version=3
 campus.meta.reference='Community place names and approximate locations cross-checked with VITCosm (ultranova33/vit_chennai_osm_3D).'
}
