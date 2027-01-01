const cacheName='mini-gram-v1'
self.oninstall=e=>e.waitUntil(caches.open(cacheName).then(c=>c.addAll(['./','index.html','app.js','fflate.js','pattern.svg','tgico.woff'])))
self.onfetch=e=>{
 if(e.request.url.startsWith(self.registration.scope))e.respondWith(caches.open(cacheName).then(async c=>(await c.match(e.request))||fetch(e.request)))
}
