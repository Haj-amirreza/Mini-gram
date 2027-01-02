// SPDX-License-Identifier: GPL-3.0-only
"use strict";
const $=id=>document.getElementById(id), say=s=>$('status').textContent=s
const create=(tag,parent,text='')=>{
  const el=document.createElement(tag);el.textContent=text;parent.append(el);return el
}
const req=r=>new Promise((resolve,reject)=>{r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error)})
const stores=['messages','media','installed','meta','parts']
let db,all=[],catalog=[],installed=[],channel='',urls=[],aborter
const store=(name,mode='readonly')=>db.transaction(name,mode).objectStore(name)
const done=t=>new Promise((res,rej)=>{t.oncomplete=res;t.onabort=()=>rej(t.error)})
const norm=s=>s.toLowerCase().replaceAll('ي','ی').replaceAll('ك','ک').replaceAll('‌',' ')
const fmt=new Intl.DateTimeFormat('fa-IR-u-ca-gregory',{year:'numeric',month:'long',timeZone:'Asia/Tehran'})
const label=k=>fmt.format(new Date(k+'-15T12:00:00Z'))
const digits=n=>Number(n).toLocaleString('fa')
const coverage={partial:'ناقص',unknown:'نامشخص',complete:'کامل'}
const dateFmt=new Intl.DateTimeFormat('sv-SE',{year:'numeric',month:'2-digit',timeZone:'Asia/Tehran'})
function monthOf(date){
  if(!date)return ''
  if(/^\d{4}-\d\d-\d\d/.test(date)&&!/(Z|[+-]\d\d:\d\d)$/.test(date))return date.slice(0,7)
  return dateFmt.format(new Date(/^\d+$/.test(date)?Number(date)*1000:date))
}
function options(id,values,first){
  const select=$(id), old=select.value
  select.replaceChildren()
  if(first)select.add(new Option(first,''))
  values.forEach(v=>select.add(new Option(id==='category'?v:label(v),v)))
  if(values.includes(old))select.value=old
}
async function refresh(){
  all=await req(store('messages').getAll())
  installed=await req(store('installed').getAll())
  catalog=await req(store('meta').get('catalog'))||[]
  options('month',[...new Set(all.map(m=>m.month).filter(Boolean))].sort(),'همهٔ ماه‌ها')
  options('category',[...new Set(all.map(m=>m.category).filter(Boolean))],'همهٔ دسته‌ها')
  $('downloads').hidden=!catalog.length
  for(const id of ['start','end'])options(id,catalog.map(m=>m.month))
  summary();render()
}
const selected=()=>catalog.filter(m=>m.month>=$('start').value&&m.month<=$('end').value)
const local=m=>installed.some(x=>x.month===m.month&&x.sha256===m.sha256)
function summary(){
  $('summary').textContent=selected().map(m=>label(m.month)+' • '+coverage[m.status]+' • '+digits(m.messages_count)+' پیام • '+digits(m.size_bytes)+' بایت • نسخه '+String(m.revision).slice(0,8)+' '+(local(m)?'✓ ذخیره شده':installed.some(x=>x.month===m.month)?'تغییر کرده':'')).join(' | ')||'بازه معتبر انتخاب کنید'
}
function render(){
  const k=$('month').value,cat=$('category').value,q=norm($('q').value.trim()),feed=$('feed')
  const kind=$('kind').value
  const type=path=>/\.(png|jpe?g|webp)$/i.test(path)?'photo':/\.(ogg|oga|opus)$/i.test(path)?'voice':'file'
  const rows=all.filter(m=>(!kind||(m.path&&type(m.path)===kind))&&(!k||m.month===k)&&(!cat||m.category===cat)&&(!channel||m.channel===channel)&&(!q||m.index.includes(q)))
  rows.sort((a,b)=>b.date.localeCompare(a.date)||Number(b.id)-Number(a.id))
  $('remove').hidden=!k
  if(k){
    const month=installed.find(m=>m.month===k)
    say(label(k)+' • '+coverage[month?.status||'unknown']+' • '+digits(rows.length)+' پیام'+(month?' • '+digits(month.size_bytes)+' بایت':''))
  }
  $('home').hidden=!channel&&!kind
  $('title').textContent=channel?(rows[0]?.name||'پیام‌ها'):'آرشیو آفلاین'
  $('blank').hidden=!!all.length||!!catalog.length
  feed.replaceChildren();urls.forEach(URL.revokeObjectURL);urls=[]
  feed.className=channel||q||kind?'chat':''
  if(!rows.length&&all.length)create('output',feed,'موردی یافت نشد')
  if(!channel&&!q&&!kind){
    const groups=new Map()
    for(const m of rows){
      if(!groups.has(m.channel))groups.set(m.channel,[])
      groups.get(m.channel).push(m)
    }
    for(const list of groups.values()){
      const m=list[0],button=create('button',feed);button.className='row'
      // Adapted from Web K getPeerColorById.ts (GPLv3)
      const colors=['#CC5049','#D67722','#955CDB','#40A920','#309EBA','#368AD1','#C7508B']
      create('b',button,Array.from(m.name)[0]).style.background='linear-gradient(#ffffff36,transparent),'+colors[Math.abs(Number(m.channel)||m.name.charCodeAt(0))%7]
      const text=create('span',button,m.name)
      create('small',text,m.body.slice(0,65)||m.path)
      create('small',button,digits(list.length))
      button.onclick=()=>{channel=m.channel;render();scrollTo(0,0)}
    }
  }else{
    let i=0
    function more(){
      for(const m of rows.slice(i,i+60)){
        const a=create('article',feed)
        create('b',a,m.name);create('div',a,m.body).dir='auto'
        if(m.path)req(store('media').get(m.path)).then(blob=>{
          if(!a.isConnected)return
          if(!blob)return create('small',a,'فایل موجود نیست')
          const url=URL.createObjectURL(blob);urls.push(url)
          if(blob.type.startsWith('image/'))create('img',a).src=url
          if(blob.type.startsWith('audio/')){const v=create('audio',a);v.controls=true;v.src=url}
          const link=create('a',a,m.path.split('/').pop());link.download=link.textContent;link.href=url
        })
        create('small',a,m.date)
      }
      i+=60
      if(i<rows.length){const b=create('button',feed,'پیام‌های بیشتر');b.onclick=()=>{b.remove();more()}}
    }
    more()
  }
}
const types={jpg:'image/jpeg',jpeg:'image/jpeg',png:'image/png',webp:'image/webp',pdf:'application/pdf',ogg:'audio/ogg',oga:'audio/ogg',opus:'audio/ogg',doc:'application/msword',docx:'application/octet-stream',txt:'text/plain',xlsx:'application/octet-stream',pptx:'application/octet-stream'}
const digest=async bytes=>Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',bytes)),b=>b.toString(16).padStart(2,'0')).join('')
async function ingest(name,bytes,record){
  const monthly=/^Telegram-(\d{4}-\d{2})\.zip$/.exec(name)?.[1]||''
  if(name==='manifest.json'){
    const doc=JSON.parse(new TextDecoder().decode(bytes))
    if(doc.schema_version!==1||doc.timezone!=='Asia/Tehran'||!Array.isArray(doc.months))throw Error('فهرست نامعتبر')
    const keys=new Set()
    for(const m of doc.months){
      if(!/^\d{4}-(0[1-9]|1[012])$/.test(m.month)||keys.has(m.month)||m.file_name!=='Telegram-'+m.month+'.zip'||!Object.hasOwn(coverage,m.status)||!((Number.isSafeInteger(m.revision)&&m.revision>=0)||(typeof m.revision==='string'&&/^[0-9a-f]{64}$/.test(m.revision)))||!Number.isSafeInteger(m.size_bytes)||m.size_bytes<=0||!/^[a-f0-9]{64}$/.test(m.sha256))throw Error('مشخصات ماه نامعتبر')
      keys.add(m.month)
    }
    await req(store('meta','readwrite').put(doc.months.sort((a,b)=>a.month.localeCompare(b.month)),'catalog'))
    return
  }
  if(monthly){
    const hash=await digest(bytes)
    record=record||catalog.find(m=>m.month===monthly)||{month:monthly,sha256:hash,status:'unknown',size_bytes:bytes.length,revision:0}
    if(record.sha256!==hash||bytes.length!==record.size_bytes)throw Error('حجم یا هش نادرست')
    if(local(record)){await req(store('installed','readwrite').put(record,monthly));return}
  }
  const messages=[],media=[]
  let total=0
  const files=/\.zip$/i.test(name)?fflate.unzipSync(bytes,{filter:f=>{
    if(!/\.(jsonl?|jpg|jpeg|png|webp|pdf|ogg|oga|opus|docx?|xlsx|pptx|txt)$/i.test(f.name))return false
    total+=f.originalSize
    if(total>300e6)throw Error('حجم بازشده بیش از ۳۰۰ مگابایت')
    return true
  }}):{[name]:bytes}
  for(const [path,data] of Object.entries(files)){
    const ext=path.split('.').pop().toLowerCase(),prefix=monthly?monthly+'/':''
    if(Object.hasOwn(types,ext)){media.push([prefix+path,new Blob([data],{type:types[ext]})]);continue}
    if(!['json','jsonl'].includes(ext)||path==='manifest.json')continue
    const raw=new TextDecoder().decode(data)
    function parse(obj,h={}){
      if(Array.isArray(obj))return obj.forEach(v=>parse(v,h))
      if(obj.chats||obj.left_chats){if(obj.chats)parse(obj.chats);if(obj.left_chats)parse(obj.left_chats);return}
      if(obj.channels||obj.list)return parse(obj.channels||obj.list)
      if(obj.messages)return parse(obj.messages,obj)
      const handle=String(h.url||'').match(/^https?:\/\/(?:www\.)?t\.me\/(?:s\/)?([a-z0-9_]+)(?:[/?#].*)?$/i)
      const channel=String(h.channel_id??h.chat_id??h.id??h.username??h.channel??obj.channel_id??obj.chat_id??obj.channel??obj.username??(handle?'@'+handle[1].toLowerCase():''))
      const id=String(obj.message_id??obj.id??'')
      if(!channel||!/^\d+$/.test(id))throw Error('شناسه پیام یا کانال موجود نیست')
      const name=String(h.name||h.title||h.channel_name||h.channel||obj.channel_name||obj.channel||channel)
      const body=[obj.text||obj.message||obj.caption||''].flat().map(t=>typeof t==='string'?t:t?.text||'').join('')
      const month=monthOf(obj.date_unixtime||obj.date||obj.timestamp)
      if(monthly&&month!==monthly)throw Error('ماه پیام با بسته یکسان نیست')
      const file=obj.photo||obj.file||obj.voice||obj.media_path||obj.document
      messages.push({month,channel,id,name,body,index:norm(name+' '+body),date:String(obj.date||obj.timestamp||''),category:String(h.category||obj.category||h.folder||obj.folder||''),path:file?prefix+path.slice(0,path.lastIndexOf('/')+1)+file:''})
    }
    parse(ext==='jsonl'?raw.split(/\r?\n/).filter(s=>s.trim()).map(s=>JSON.parse(s)):JSON.parse(raw))
  }
  if((monthly&&!messages.length&&record.messages_count>0)||(!messages.length&&!media.length))throw Error('آرشیو خالی یا پشتیبانی‌نشده')
  const t=db.transaction(stores,'readwrite')
  for(const m of messages)t.objectStore('messages').put(m,[m.channel,m.id])
  for(const [key,data] of media)t.objectStore('media').put(data,key)
  if(monthly)t.objectStore('installed').put(record,monthly)
  await done(t)
}
async function authorization(){
  const client_id=prompt('شناسه عمومی OAuth برنامه برای Drive')
  if(!client_id)throw Error('مجوز صادر نشد')
  if(!window.google)await new Promise((resolve,reject)=>{
    const s=create('script',document.head);s.onload=resolve;s.onerror=reject;s.src='https://accounts.google.com/gsi/client'
  })
  return new Promise((resolve,reject)=>google.accounts.oauth2.initTokenClient({
    client_id,scope:'https://www.googleapis.com/auth/drive.file',include_granted_scopes:false,
    callback:r=>r.access_token?resolve(r.access_token):reject(Error('مجوز صادر نشد')),error_callback:reject
  }).requestAccessToken())
}
async function drive(m,token,signal){
  const root='https://www.googleapis.com/drive/v3/files'
  const headers=token?{Authorization:'Bearer '+token}:publicHeaders()
  let id=m.drive_file_id
  if(!token&&!id)throw Error('فایل را از انتخاب‌گر باز کنید')
  if(!id){
    const folder=prompt('شناسه پوشهٔ Drive')
    if(!/^[A-Za-z0-9_-]{10,160}$/.test(folder||''))throw Error('شناسهٔ پوشه معتبر نیست')
    const query="'"+folder+"' in parents and trashed=false and name='"+m.file_name+"'"
    const response=await fetch(root+'?'+new URLSearchParams({q:query,fields:'files(id),nextPageToken'}),{headers,signal})
    if(!response.ok)throw Error('Drive '+response.status)
    const data=await response.json()
    if(data.files.length!==1||data.nextPageToken)throw Error('نام تکراری یا فایل در دسترس نیست')
    id=data.files[0].id
  }
  if(!/^[\w-]+$/.test(id))throw Error('شناسه نامعتبر')
  if(m.file_name==='manifest.json'){
    const r=await fetch(root+'/'+id+'?alt=media',{headers,signal})
    if(!r.ok)throw Error('Drive '+r.status)
    return ingest(m.file_name,new Uint8Array(await r.arrayBuffer()))
  }
  const key=m.sha256
  let blob=await req(store('parts').get(key))||new Blob()
  while(blob.size<m.size_bytes){
    const end=Math.min(m.size_bytes,blob.size+4194304)-1
    const range=token||blob.size||m.size_bytes>4194304?{Range:'bytes='+blob.size+'-'+end}:{}
    const url=token?root+'/'+id+'?alt=media':downloadAddress(id)
    const r=await fetch(url,{headers:{...headers,...range},credentials:'omit',cache:'no-store',referrerPolicy:'no-referrer',signal})
    if(r.status===200)blob=new Blob()
    if(r.status!==206&&!(r.status===200&&!blob.size))throw Error('Drive '+r.status)
    const chunk=await r.blob()
    if(!chunk.size||chunk.size!==(r.status===206?end+1-blob.size:m.size_bytes))throw Error('انتقال ناقص')
    blob=new Blob([blob,chunk])
    await req(store('parts','readwrite').put(blob,key))
    say(label(m.month)+' • '+digits(blob.size)+' / '+digits(m.size_bytes))
  }
  const bytes=new Uint8Array(await blob.arrayBuffer())
  if(await digest(bytes)!==key){await req(store('parts','readwrite').delete(key));throw Error('هش نادرست')}
  await ingest(m.file_name,bytes,m)
  await req(store('parts','readwrite').delete(key))
}
function offerFiles(entries){
  const links=$('manual')
  links.replaceChildren()
  create('small',links,'دریافت مستقیم در دسترس نیست. فایل را از Drive بگیرید و از «افزودن» انتخاب کنید.')
  for(const m of entries){
    if(!/^[\w-]{10,160}$/.test(m.drive_file_id||''))continue
    const a=create('a',links,m.file_name)
    a.href='https://drive.google.com/file/d/'+m.drive_file_id+'/view'
    a.target='_blank';a.rel='noopener noreferrer'
  }
}
function downloadAddress(id){
  const url=publicURL(id)
  const key=$('apiKey').value.trim()
  return key?'https://www.googleapis.com/drive/v3/files/'+id+'?alt=media':url
}
function publicHeaders(){
  const key=$('apiKey').value.trim()
  return key?{'X-Goog-Api-Key':key}:{}
}
function publicURL(id){
  if(!/^[A-Za-z0-9_-]{10,160}$/.test(id))throw Error('شناسهٔ عمومی موجود نیست. از انتخاب فایل استفاده کنید')
  return 'https://drive.usercontent.google.com/download?id='+id+'&export=download&confirm=t'
}
const sourceKey='mini-gram-public-manifest'
$('source').value=localStorage.getItem(sourceKey)||$('source').value
$('public').onclick=()=>run(async signal=>{
  const match=$('source').value.trim().match(/^(?:https:\/\/drive\.google\.com\/file\/d\/)?([\w-]{10,160})(?:\/view(?:\?.*)?)?$/)
  if(!match)throw Error('پیوند عمومی manifest.json را وارد کنید')
  $('manual').replaceChildren()
  try{
  const r=await fetch(downloadAddress(match[1]),{headers:publicHeaders(),credentials:'omit',cache:'no-store',referrerPolicy:'no-referrer',signal})
  if(!r.ok||r.headers.get('content-type')?.includes('text/html'))throw Error('فهرست عمومی در دسترس نیست')
  const data=new Uint8Array(await r.arrayBuffer())
  if(data.length>2097152)throw Error('فهرست بیش از حد بزرگ است')
  await ingest('manifest.json',data)
  }catch(error){
    if(!signal.aborted)offerFiles([{file_name:'manifest.json',drive_file_id:match[1]}])
    throw error
  }
  localStorage.setItem(sourceKey,match[1])
  await refresh()
})
$('direct').onclick=()=>run(async signal=>{
  if(!selected().length)throw Error('بازهٔ معتبر انتخاب کنید')
  for(const m of selected()){
    signal.throwIfAborted()
    if(local(m))await req(store('installed','readwrite').put(m,m.month))
    else try{
      $('manual').replaceChildren()
      await drive(m,null,signal)
    }catch(error){
      if(!signal.aborted)offerFiles(selected().filter(x=>!local(x)))
      throw error
    }
    await refresh()
  }
})
async function run(task){
  if(aborter)return
  aborter=new AbortController()
  $('pause').hidden=false
  try{await task(aborter.signal);say('ذخیره شد • '+digits(all.length)+' پیام')}
  catch(err){say((aborter.signal.aborted?'متوقف شد':String(err))+' • برای تلاش مجدد دوباره انتخاب کنید')}
  finally{aborter=null;$('pause').hidden=true}
}
$('catalog').onclick=()=>run(async signal=>{
  await drive({file_name:'manifest.json'},await authorization(),signal)
  await refresh()
})
$('sync').onclick=()=>run(async signal=>{
  let token
  for(const m of selected()){
    signal.throwIfAborted()
    if(local(m)){await req(store('installed','readwrite').put(m,m.month));await refresh();continue}
    token=token||await authorization()
    await drive(m,token,signal);await refresh()
  }
})
$('pause').onclick=()=>aborter?.abort()
$('pick').onclick=$('add').onclick=()=>$('files').click()
$('files').onchange=e=>{
  const input=[...e.target.files].sort((a,b)=>Number(b.name==='manifest.json')-Number(a.name==='manifest.json'))
  e.target.value=''
  run(async signal=>{
    $('manual').replaceChildren()
    for(const f of input){
      signal.throwIfAborted()
      say('در حال ورود • '+f.name)
      await ingest(f.name,new Uint8Array(await f.arrayBuffer()))
      await refresh()
    }
  })
}
$('remove').onclick=async()=>{
  const key=$('month').value
  if(!key||aborter||!confirm('فقط '+label(key)+' حذف شود؟'))return
  const media=await req(store('media').getAllKeys())
  const t=db.transaction(stores,'readwrite')
  for(const m of all)if(m.month===key)t.objectStore('messages').delete([m.channel,m.id])
  for(const path of media)if(path.startsWith(key+'/'))t.objectStore('media').delete(path)
  t.objectStore('installed').delete(key)
  await done(t);channel='';say('ماه حذف شد');await refresh()
}
$('home').onclick=()=>{channel='';$('kind').value='';$('q').value='';render()}
$('kind').onchange=render
$('q').oninput=render
$('month').onchange=$('category').onchange=()=>{channel='';render()}
$('start').onchange=$('end').onchange=summary
const opening=indexedDB.open('MiniGramOffline',1)
opening.onupgradeneeded=()=>stores.forEach(name=>opening.result.createObjectStore(name))
opening.onsuccess=()=>{db=opening.result;refresh()}
opening.onerror=()=>say('ذخیره‌سازی مرورگر در دسترس نیست')
if(location.protocol!=='file:'&&navigator.serviceWorker)navigator.serviceWorker.register('./sw.js')
