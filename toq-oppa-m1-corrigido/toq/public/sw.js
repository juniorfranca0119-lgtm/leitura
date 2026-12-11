/* Service worker do TOQ: recebe push e abre o atendimento ao clicar. */

self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()));

self.addEventListener('push', (event) => {
  let data = {};
  try {
    data = event.data ? event.data.json() : {};
  } catch {
    data = { title: 'Alguém está na sua porta', body: '' };
  }

  const title = data.title || 'Alguém está na sua porta';
  const options = {
    body: data.body || '',
    tag: data.tag || 'toq-ring', // mesmo toque reenviado substitui, não empilha
    renotify: true,
    requireInteraction: true,
    vibrate: [200, 100, 200, 100, 400],
    icon: '/icons/icon-192.png',
    badge: '/icons/badge-72.png',
    data: { url: data.url || '/dashboard' },
  };

  event.waitUntil(self.registration.showNotification(title, options));
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const url = (event.notification.data && event.notification.data.url) || '/dashboard';

  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clients) => {
      for (const client of clients) {
        if ('focus' in client) {
          client.navigate(url);
          return client.focus();
        }
      }
      return self.clients.openWindow(url);
    }),
  );
});
