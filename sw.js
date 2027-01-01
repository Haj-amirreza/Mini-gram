const cacheName='mini-gram-v3'
const assets=['./','index.html','app.js','fflate.js','pattern.svg','tgico.woff']
self.oninstall=e=>e.waitUntil((async()=>{
  const cache=await caches.open(cacheName)
  await cache.addAll(assets.map(path=>new Request(new URL(path,self.registration.scope),{cache:'reload'})))
  await self.skipWaiting()
})())
self.onactivate=e=>e.waitUntil((async()=>{
  await self.clients.claim()
  await caches.delete('mini-gram-v2')
})())
self.onfetch=e=>{
  if(e.request.method==='GET'&&e.request.url.startsWith(self.registration.scope))
    e.respondWith(caches.open(cacheName).then(async cache=>(await cache.match(e.request,{ignoreSearch:true}))||fetch(e.request)))
}
