// Service worker mínimo: só dá resiliência offline pro "shell" do app (os arquivos deste próprio
// repositório) -- nunca intercepta as bibliotecas de CDN (Chart.js, pdf.js, etc.), que continuam
// carregando direto da rede como sempre carregaram. Estratégia "rede primeiro, cache como reserva":
// sempre tenta buscar a versão mais nova primeiro (pra uma atualização publicada aparecer na hora,
// com o app online, do jeito que este projeto já é usado -- ver CLAUDE.md, sem build step, deploy
// direto), e só cai pro cache se a rede falhar (offline). Nunca cache-primeiro pro shell: isso
// serviria uma versão antiga em silêncio mesmo com internet, o oposto do que faz sentido aqui.
const CACHE = "spp-shell-v1";
const ARQUIVOS_SHELL = [
    "./",
    "index.html",
    "script.js",
    "style.css",
    "manifest.json",
    "favicon.svg",
    "icon-192.png",
    "icon-512.png",
    "icon-maskable-512.png",
    "chefao-selado.png"
];

self.addEventListener("install", event => {
    event.waitUntil(
        caches.open(CACHE).then(cache => cache.addAll(ARQUIVOS_SHELL)).then(() => self.skipWaiting())
    );
});

self.addEventListener("activate", event => {
    event.waitUntil(
        caches.keys()
            .then(chaves => Promise.all(chaves.filter(c => c !== CACHE).map(c => caches.delete(c))))
            .then(() => self.clients.claim())
    );
});

self.addEventListener("fetch", event => {
    const url = new URL(event.request.url);
    // Só intercepta pedidos do PRÓPRIO site (mesma origem) -- CDNs e a API do Telegram passam direto.
    if (url.origin !== self.location.origin || event.request.method !== "GET") return;

    event.respondWith(
        fetch(event.request)
            .then(resposta => {
                const copia = resposta.clone();
                caches.open(CACHE).then(cache => cache.put(event.request, copia));
                return resposta;
            })
            .catch(() => caches.match(event.request).then(cacheado => cacheado || caches.match("index.html")))
    );
});
