(() => {
  if (window !== window.top || location.hostname !== 'binggan.localhost') return
  const pending = new Map()
  const listeners = new Map()
  let nextId = 0
  function call(channel,id,args) {
    if(channel==='desktop-cat:create-capture' && args[1]?.bytes){
      const {name,type,bytes}=args[1]
      let raw=''
      for(let i=0;i<bytes.length;i+=8192)raw+=String.fromCharCode(...bytes.subarray(i,i+8192))
      args[1]={name,type,data64:btoa(raw)}
    }
    window.chrome.webview.postMessage(JSON.stringify({type:'ipc',channel,id,args}))
  }
  const bridge={
    send(channel,...args){call(channel,null,args)},
    invoke(channel,...args){return new Promise((resolve,reject)=>{
      const id=++nextId;pending.set(id,{resolve,reject})
      try{call(channel,id,args)}catch(e){pending.delete(id);reject(e)}
    })},
    on(channel,fn){if(!listeners.has(channel))listeners.set(channel,new Set());listeners.get(channel).add(fn)},
    removeListener(channel,fn){listeners.get(channel)?.delete(fn)}
  }
  window.__bingganMessage=msg=>{
    if(msg.type==='reply'){
      const p=pending.get(msg.id)
      if(p){pending.delete(msg.id);if(msg.error)p.reject(new Error(msg.error));else p.resolve(msg.value)}
    }else if(msg.type==='event'){
      for(const fn of listeners.get(msg.channel)||[])fn(null,msg.value)
    }
  }
  window.__bingganHit=(x,y)=>{
    const element=document.elementFromPoint(x,y)
    if(element?.closest('[data-interactive]'))bridge.send('desktop-cat:set-ignore-mouse-events',false)
  }
  window.addEventListener('load',()=>window.chrome.webview.postMessage('{"type":"ready"}'),{once:true})
  if(!location.search){
    window.addEventListener('load',()=>{
      const open=()=>{const button=document.querySelector('.cat-button');if(button){button.click()}else{setTimeout(open,50)}}
      setTimeout(open,0)
    },{once:true})
  }
  /* FRONTEND_API */
})()
