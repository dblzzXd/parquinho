// App desativado: apaga a cópia guardada no celular e se remove.
self.addEventListener('install',()=>self.skipWaiting());
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(l=>Promise.all(l.map(k=>caches.delete(k)))).then(()=>self.registration.unregister())));
