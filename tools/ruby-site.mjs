// Add to the B151 scene before mini/build.mjs computes bounds and packs vertices.
// Survey 032 shows two flat-top cranes. Heights and bearings are illustrative.
export function addRubySite(T, scene) {
  const steel = 0xffb327, shadow = 0xde7815, slate = 0x39424a
  const cube = new T.BoxGeometry(), materials = new Map()
  function box(parent, x, y, z, w, h, d, color) {
    if (!materials.has(color)) materials.set(color, new T.MeshBasicMaterial({color}))
    const mesh = new T.Mesh(cube, materials.get(color))
    mesh.position.set(x,y,z)
    mesh.scale.set(w,h,d)
    parent.add(mesh)
    return mesh
  }
  function crane(x,z,h,bearing,reach) {
    const frame = new T.Group()
    frame.position.set(x,0,z)
    frame.rotation.y = bearing
    scene.add(frame)
    function beam(a,b,width,color=steel) {
      const delta = new T.Vector3(...b).sub(new T.Vector3(...a))
      const mid = new T.Vector3(...a).addScaledVector(delta,.5)
      const bar = box(frame,...mid.toArray(),width,delta.length(),width,color)
      bar.quaternion.setFromUnitVectors(new T.Vector3(0,1,0),delta.normalize())
    }
    box(frame,0,.85,0,4.8,1.2,4.8,0x97928a)
    for (const side of [-1,1]) {
      for (const edge of [-1,1]) box(frame,side,h/2,edge,.34,h,.34,steel)
      for (let i=0;i<h/3;i++) {
        const v = i%2 ? -1 : 1, y = i*3
        beam([v,y,side],[-v,y+3,side],.18,shadow)
        beam([side,y,v],[side,y+3,-v],.18,shadow)
      }
      box(frame,reach/2-5,h,side*.93,reach+10,.36,.33,steel)
      for (let i=-10;i<reach;i+=4) {
        beam([i,h,side*.93],[i+2,h+2,0],.18)
        beam([i+2,h+2,0],[i+4,h,side*.93],.18)
      }
    }
    box(frame,reach/2-5,h+2,0,reach+10,.32,.32,steel)
    box(frame,0,h-1.5,0,4.2,.55,3.6,shadow)
    box(frame,1.35,h-.5,1.6,1.7,1.8,1.45,0x344e60)
    box(frame,1.35,h+.48,1.6,1.95,.23,1.7,0xfff1ce)
    box(frame,-8.4,h-.65,0,3.3,2.6,2.5,0x77777a)
    box(frame,-5.5,h+.67,0,2.25,1.35,2.1,slate)
    box(frame,reach,h+.2,0,.65,.8,2.3,0xd34528)
    const trolley = reach*.72
    box(frame,trolley,h-.32,0,2,.55,2.3,shadow)
    for (const side of [-1,1]) beam([trolley+side*.55,h,0],[trolley,h-13,0],.105,slate)
    box(frame,trolley,h-13,0,1.1,1.3,.8,steel)
    box(frame,trolley,h-14,0,.35,.85,.4,slate)
  }
  crane(-13,29,39,.64,38)
  crane(22,-17,30,3.95,34)
  // Partial concrete decks leave the existing starter bars exposed above them.
  for (const [x,z,w,d] of [[-13.5,-24,30,27],[13.5,12,30,27],[-18,18,21,15]]) {
    box(scene,x,2.82,z,w,.42,d,0xb2aaa0)
    box(scene,x,2.47,z,w,.32,d-.4,0x706053)
  }
}
