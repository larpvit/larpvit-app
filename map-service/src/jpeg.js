// Accept a single baseline scan. Remove all application, comment and trailing data.
export function cleanJPEG(data) {
  if(data.length>1000000 || data[0]!==255 || data[1]!==216) return null
  const out=[data.subarray(0,2)]
  let i=2, frame=false, tables=false, codes=false
  while(i+4<data.length && out.length<64) {
    if(data[i]!==255) return null
    const k=data[i+1], n=data[i+2]*256+data[i+3], end=i+2+n
    if(n<2 || end>data.length) return null
    if(k===192){
      const h=data[i+5]*256+data[i+6], w=data[i+7]*256+data[i+8]
      if(frame || n<11 || data[i+4]!==8 || !h || !w || Math.max(w,h)>2048) return null
      frame=true
    }
    if(k===219) tables=true
    if(k===196) codes=true
    if([192,196,219,221,218].includes(k)) out.push(data.subarray(i,end))
    else if(k!==254 && (k<224 || k>239)) return null
    i=end
    if(k===218 && frame && tables && codes){
      for(let j=i;j<data.length-1;j++) if(data[j]===255){
        const marker=data[++j]
        if(marker===217 && j>i+1) return new Blob([...out,data.subarray(i,j+1)],{type:'image/jpeg'})
        if(marker!==0 && !(marker>=208 && marker<=215)) return null
      }
      return null
    }
  }
  return null
}
