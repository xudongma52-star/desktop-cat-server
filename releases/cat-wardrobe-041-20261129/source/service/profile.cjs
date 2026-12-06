const fs = require('node:fs')
const path = require('node:path')
/** Carry forward local history that the previous client stores as plain JSON.
 * Auth and offline records stay in their own protected stores. */
function importLocalHistory(previous, current) {
  fs.mkdirSync(current,{recursive:true})
  for(const name of ['companion-state.json','cat-profile.json','window-state.json','reminder-cache.json']){
    const from=path.join(previous,name), to=path.join(current,name)
    if(fs.existsSync(to)||!fs.existsSync(from))continue
    const text=fs.readFileSync(from,'utf8')
    JSON.parse(text)
    const tmp=to+'.import'
    fs.writeFileSync(tmp,text)
    fs.renameSync(tmp,to)
  }
}
module.exports={importLocalHistory}
