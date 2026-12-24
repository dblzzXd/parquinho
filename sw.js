// Deixa o app abrir sem internet. Com internet, pega sempre a versão mais nova.
const C='parquinho';
self.addEventListener('install',e=>{self.skipWaiting();e.waitUntil(caches.open(C).then(c=>c.addAll(['./','icone.png','manifest.webmanifest'])))});
self.addEventListener('activate',e=>e.waitUntil(self.clients.claim()));
self.addEventListener('fetch',e=>{
  if(e.request.method!=='GET'||new URL(e.request.url).origin!==location.origin)return;
  const rede=fetch(e.request,{cache:'no-cache'}).then(r=>{if(r.ok){const k=r.clone();e.waitUntil(caches.open(C).then(c=>c.put(e.request,k)))}return r});
  const guardado=()=>caches.match(e.request,{ignoreSearch:true});
  // internet lenta: depois de 3 segundos usa a versão guardada
  const demora=new Promise(ok=>setTimeout(async()=>ok(await guardado()||rede),3000));
  e.respondWith(Promise.race([rede,demora]).catch(async()=>await guardado()||Response.error()));
});
