'use strict'
const { EventEmitter } = require('node:events')
const { spawnSync } = require('node:child_process')
const { join, resolve } = require('node:path')
const { createInterface } = require('node:readline')
const { validExternalUrl, workAreaFor } = require('./host-policy.cjs')
const { mkdirSync } = require('node:fs')
const profile = process.env.BINGGAN_PROFILE
if (!profile) throw new Error('桌面数据目录缺失')
mkdirSync(profile, { recursive: true })
require("./profile.cjs").importLocalHistory(join(profile,"..","desktop"),profile)
process.resourcesPath = resolve(__dirname, '..')
const output = msg => process.stdout.write(JSON.stringify(msg)+'\n')
for(const level of ['log','info','debug']) console[level]=console.error
const app = new EventEmitter()
const screen = new EventEmitter()
const powerMonitor = new EventEmitter()
const ipcMain = new EventEmitter()
const handlers = new Map()
ipcMain.handle = (name, callback) => handlers.set(name, callback)
let ready
const readyPromise = new Promise(resolve => {ready=resolve})
app.whenReady = () => readyPromise
app.isPackaged = true
app.getVersion = () => '0.4.1'
app.getPath = name => { if(name!=='userData') throw new Error('未知数据目录');return profile }
app.quit = () => {app.emit('before-quit'); output({type:'quit'});process.exitCode=0;process.stdin.destroy()}
let areas = []
const wrap = workArea => ({workArea})
screen.getAllDisplays = () => areas.map(wrap)
screen.getPrimaryDisplay = () => wrap(areas[0])
screen.getDisplayNearestPoint = p => wrap(workAreaFor(areas,p))
screen.getDisplayMatching = b => screen.getDisplayNearestPoint({x:b.x+b.width/2,y:b.y+b.height/2})
const windows = new Map()
class DesktopWindow extends EventEmitter {
  constructor(options) {
    super()
    this.id=options.transparent ? 'cat' : 'listening'
    this.bounds={x:options.x??60,y:options.y??60,width:options.width,height:options.height}
    this.visible=options.show!==false
    this.webContents=new EventEmitter()
    this.webContents.isLoading=()=>!this.loaded
    this.webContents.send=(channel,value)=>output({type:'event',window:this.id,channel,value})
    windows.set(this.id,this)
    this.act('create',{bounds:this.bounds,title:options.title})
  }
  static fromWebContents(sender){return [...windows.values()].find(w=>w.webContents===sender)}
  act(action,fields={}){output({type:'window',window:this.id,action,...fields})}
  isDestroyed(){return !windows.has(this.id)}
  isVisible(){return this.visible}
  getBounds(){return {...this.bounds}}
  getPosition(){return [this.bounds.x,this.bounds.y]}
  setBounds(bounds){this.bounds={...bounds};this.act('bounds',{bounds});this.emit('moved')}
  setPosition(x,y){this.setBounds({...this.bounds,x,y})}
  hide(){this.visible=false;this.act('hide')}
  show(){this.visible=true;this.act('show')}
  showInactive(){this.show()}
  moveTop(){this.act('raise')}
  focus(){this.act('focus')}
  setIgnoreMouseEvents(ignore){this.act('ignore',{ignore})}
}
let tray
class DesktopTray extends EventEmitter {
  constructor(){super();tray=this}
  isDestroyed(){return false}
  setContextMenu(items){
    this.items=items
    output({type:'tray',items:items.map(({type,label,enabled})=>({type,label,enabled:enabled!==false}))})
  }
  displayBalloon({title,content}){output({type:'notice',title,content})}
}
const shell={async openExternal(url){if(!validExternalUrl(url)) throw new Error('外部地址无效');output({type:'external',url})}}
function protect(action,input){
  const result=spawnSync(process.env.BINGGAN_HOST,[action],{input,windowsHide:true,maxBuffer:64*1024*1024})
  if(result.error)throw result.error
  if(result.status!==0)throw new Error('Windows 用户数据保护失败，原数据已保留')
  return result.stdout
}
const safeStorage={isEncryptionAvailable:()=>true,encryptString:value=>protect('--protect',Buffer.from(value)),decryptString:bytes=>protect('--unprotect',bytes).toString('utf8')}
async function receive(msg){
  const win=windows.get(msg.window)
  switch(msg.type){
    case 'init': areas=msg.areas;ready();break
    case 'display': areas=msg.areas;screen.emit('display-metrics-changed');break
    case 'resume': powerMonitor.emit('resume');break
    case 'ready': if(win){win.loaded=true;win.emit('ready-to-show')}break
    case 'closed': if(win){windows.delete(win.id);win.emit('closed')}break
    case 'close': if(win && win.id==='cat')win.hide();break
    case 'quit': app.quit();break
    case 'activate': app.emit('second-instance',null,msg.reconnect?['desktop-cat://reconnect']:[]);break
    case 'tray': if(msg.index===-1)tray?.emit('click');else if(tray?.items[msg.index]?.enabled!==false)tray?.items[msg.index]?.click?.();break
    case 'ipc': {
      if(!win || !msg.channel.startsWith('desktop-cat:') || !Array.isArray(msg.args))return
      try {
        if(msg.channel==='desktop-cat:create-capture' && msg.args[1]?.data64){
          const img=msg.args[1]
          if(img.data64.length>14_000_000)throw new Error('图片过大')
          img.bytes=new Uint8Array(Buffer.from(img.data64,'base64'));delete img.data64
        }
        const event={sender:win.webContents}
        if(msg.id==null){ipcMain.emit(msg.channel,event,...msg.args);return}
        const fn=handlers.get(msg.channel)
        if(!fn)throw new Error('不支持的桌面操作')
        const value=await fn(event,...msg.args)
        output({type:'reply',window:win.id,id:msg.id,value})
      }catch(err){output({type:'reply',window:win.id,id:msg.id,error:err.message})}
      break
    }
  }
}
const input=createInterface({input:process.stdin})
input.on('line',l=>{try{receive(JSON.parse(l)).catch(e=>console.error(e.message))}catch(e){console.error(e.message)}})
input.on('close',()=>{app.emit('before-quit');process.exit(0)})
module.exports={compact:value=>output({type:"compact",...value}),completed:()=>output({type:"completed"}),app,screen,ipcMain,powerMonitor,shell,safeStorage,DesktopWindow,DesktopTray}
