// Run from the survey kit with node /path/to/tools/pack-scenery.cjs <destination>.
// Execute the same Three.js placement pass as the preview, including its canvas
// exclusion mask. Only mesh templates and instance transforms go into the app.
const fs = require('node:fs'), path = require('node:path'), os = require('node:os')
const {execFileSync} = require('node:child_process')
const modules = path.resolve('../../viewer-src/node_modules')
const esbuild = require(path.join(modules, 'esbuild'))
const src = fs.readFileSync('mini/main.js', 'utf8')
const end = src.indexOf('const matte=')
if (end < 0) throw Error('Missing preview scene')
const scene = src.slice(0, end).replace(/^import .*routing.js.*$/m, '')
  .replace("await (await fetch('campus.json')).json()", () => fs.readFileSync('mini/public/campus.json','utf8'))
  .replace(/const graph=await[\s\S]*?(?=const scene=)/, '')
  .replace('new T.WebGLRenderer({canvas,antialias:true})','{}')
  .replace('new OrbitControls(cam,canvas)','{mouseButtons:{},touches:{}}')
function exportScene(trees, tips, trunks, walls) {
  const values = []
  // Local metres: x east, y north, z up. Instance rows also include translation.
  const east = 111320 * Math.cos(12.96975*Math.PI/180)/108480, north = 110574/111300
  for (const mesh of [trees, tips, trunks, walls]) {
    const g = mesh.geometry.index ? mesh.geometry.toNonIndexed() : mesh.geometry
    const {position, normal} = g.attributes
    values.push(position.count, mesh.count)
    for (let i=0; i<position.count; i++) {
      values.push(...position.array.subarray(i*3,i*3+3), ...normal.array.subarray(i*3,i*3+3))
    }
    for (let i=0; i<mesh.count; i++) {
      const a = mesh.instanceMatrix.array.subarray(i*16,i*16+16)
      values.push(a[0],a[4],a[8],a[12]*east, -a[2],-a[6],-a[10],-a[14]*north, a[1],a[5],a[9],a[13])
      const colors = mesh.instanceColor?.array.subarray(i*3,i*3+3) || mesh.material.color.toArray()
      values.push(...colors)
    }
  }
  let raw = ''
  const bytes = new Uint8Array(new Float32Array(values).buffer)
  for(let i=0;i<bytes.length;i+=4096) raw+=String.fromCharCode(...bytes.subarray(i,i+4096))
  document.body.textContent='VIT_SCENE:'+btoa(raw)
}
const js = esbuild.buildSync({stdin:{contents:scene+';\n('+exportScene.toString()+')(trees,tips,trunks,walls)',resolveDir:path.resolve('mini')},nodePaths:[modules],bundle:true,write:false}).outputFiles[0].text
const dir = fs.mkdtempSync(path.join(os.tmpdir(),'campus-scene-'))
const html = path.join(dir,'scene.html')
fs.writeFileSync(html,'<body><canvas></canvas><script>window.onerror=m=>document.body.textContent=m;</script><script>'+js.replaceAll('</script','<\\/script')+'</script>')
const dump = execFileSync(process.env.CHROME || 'C:/Program Files/Google/Chrome/Application/chrome.exe',
  ['--headless','--no-first-run','--user-data-dir='+dir,'--dump-dom',require('node:url').pathToFileURL(html).href],
  {maxBuffer:8*1024*1024,encoding:'utf8',windowsHide:true})
const encoded = dump.match(/<body>VIT_SCENE:([a-zA-Z0-9+/=]+)/)
if(!encoded) throw Error(dump.slice(0,160))
fs.writeFileSync(process.argv[2],Buffer.from(encoded[1],'base64'))
