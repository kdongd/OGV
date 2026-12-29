// No cached pages, reservation data, or API responses.
self.addEventListener('fetch', event => {
  const { request } = event
  if (request.mode !== 'navigate' || request.method !== 'GET') return
  const url = new URL(request.url)
  if (url.origin !== self.location.origin || url.pathname !== '/') return

  event.respondWith(fetch(request).catch(() => new Response(`<!doctype html>
    <html lang="ko">
      <meta charset="utf-8">
      <meta name="viewport" content="width=device-width,initial-scale=1">
      <title>OGV · 연결 확인</title>
      <style>
        body{background:#101011;color:white;font:16px system-ui;margin:12vh 8vw}
        p{color:#ccc;line-height:1.6}a{color:white;text-underline-offset:6px}
      </style>
      <h1>OGV</h1>
      <p>인터넷 연결을 확인한 뒤 다시 시도해 주세요.</p>
      <a href="/">다시 연결</a>
    </html>`, {
    status: 503,
    headers: { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' },
  })))
})
